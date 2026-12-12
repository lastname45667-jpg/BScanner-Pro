package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.data.model.EnhanceFilter
import com.example.data.model.Point2D
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object DocumentProcessor {

    @Volatile
    private var openCvInitialized = false

    fun ensureOpenCv(): Boolean {
        if (openCvInitialized) return true
        openCvInitialized = runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)
        return openCvInitialized
    }

    suspend fun importUriToWorkFile(context: Context, uri: Uri, destFile: File): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val decoded = decodeSampledBitmapFromUri(context, uri, maxDim = 2200)
                    ?: return@withContext false
                val oriented = applyExifOrientation(context, uri, decoded)
                destFile.parentFile?.mkdirs()
                FileOutputStream(destFile).use { out ->
                    oriented.compress(Bitmap.CompressFormat.JPEG, 95, out)
                }
                if (oriented !== decoded) decoded.recycle()
                oriented.recycle()
                true
            }.getOrDefault(false)
        }

    suspend fun processDocumentFull(
        originalPath: String,
        enhancedOutPath: String,
        thumbOutPath: String,
        autoCropStraighten: Boolean,
        autoEnhanceClarity: Boolean,
        autoSharpenText: Boolean,
        filter: EnhanceFilter,
        customQuad: List<Point2D>? = null,
        rotationDegrees: Int = 0
    ): List<Point2D> = withContext(Dispatchers.Default) {
        val rawBitmap = decodeSampledBitmapFromFile(originalPath, maxDim = 2200)
            ?: return@withContext defaultFullQuad()

        val hasCv = ensureOpenCv()
        val quad = when {
            customQuad != null && customQuad.size == 4 -> orderNormalizedQuad(customQuad)
            autoCropStraighten && hasCv -> detectDocumentQuadOpenCv(rawBitmap)
            else -> defaultFullQuad()
        }

        // Step 1: Perspective warp (or rotate if disabled)
        var straightened = if (hasCv && (autoCropStraighten || customQuad != null)) {
            warpPerspectiveOpenCv(rawBitmap, quad, rotationDegrees)
        } else {
            rotateBitmap(rawBitmap, rotationDegrees)
        }

        // Step 2: If auto-crop is active and no manual quad was forced, refine tilt deskew & trim dark outer borders
        if (hasCv && autoCropStraighten && customQuad == null) {
            val refined = refineSkewAndTrimBordersOpenCv(straightened)
            if (refined !== straightened) {
                straightened.recycle()
                straightened = refined
            }
        }

        val activeFilter = if (autoEnhanceClarity || filter != EnhanceFilter.MAGIC_COLOR) {
            filter
        } else {
            EnhanceFilter.ORIGINAL
        }

        // Step 3: Auto text clarity enhancement + document sharpening
        val enhanced = if (hasCv) {
            enhanceDocumentOpenCv(straightened, activeFilter, autoSharpenText)
        } else {
            enhanceDocumentFallback(straightened, activeFilter)
        }

        saveJpeg(enhanced, File(enhancedOutPath), quality = 95)
        val thumb = createThumbnail(enhanced, maxDim = 420)
        saveJpeg(thumb, File(thumbOutPath), quality = 86)

        if (thumb !== enhanced) thumb.recycle()
        if (enhanced !== straightened) enhanced.recycle()
        if (straightened !== rawBitmap) straightened.recycle()
        rawBitmap.recycle()

        quad
    }

    suspend fun generateFilterThumbnail(
        originalPath: String,
        quad: List<Point2D>,
        rotationDegrees: Int,
        filter: EnhanceFilter,
        autoSharpenText: Boolean
    ): Bitmap? = withContext(Dispatchers.Default) {
        val raw = decodeSampledBitmapFromFile(originalPath, maxDim = 560) ?: return@withContext null
        val hasCv = ensureOpenCv()
        val warped = if (hasCv) {
            warpPerspectiveOpenCv(raw, quad, rotationDegrees)
        } else {
            rotateBitmap(raw, rotationDegrees)
        }
        val result = if (hasCv) {
            enhanceDocumentOpenCv(warped, filter, autoSharpenText)
        } else {
            enhanceDocumentFallback(warped, filter)
        }
        if (warped !== raw && warped !== result) warped.recycle()
        if (raw !== result) raw.recycle()
        result
    }

    /**
     * Multi-stage OpenCV document boundary detector:
     * 1. Multi-channel edge + median-filtered Canny convex quad
     * 2. HoughLinesP 4-border intersection quad (handles occluded corners / fingers / book spines)
     * 3. Lab neutral-paper foreground segmentation + convex hull / minAreaRect
     * 4. Text-line skew estimation + content box fallback
     */
    fun detectDocumentQuadOpenCv(bitmap: Bitmap): List<Point2D> {
        if (!ensureOpenCv()) return defaultFullQuad()

        val srcRgba = Mat()
        val working = Mat()
        val bgr = Mat()
        val lab = Mat()
        val labChannels = ArrayList<Mat>()
        val medianL = Mat()
        val edges = Mat()
        val dilated = Mat()

        return try {
            Utils.bitmapToMat(bitmap, srcRgba)
            val maxWorkDim = 680.0
            val scale = min(1.0, maxWorkDim / max(srcRgba.cols(), srcRgba.rows()))
            val workSize = Size(
                max(64.0, (srcRgba.cols() * scale).roundToInt().toDouble()),
                max(64.0, (srcRgba.rows() * scale).roundToInt().toDouble())
            )
            Imgproc.resize(srcRgba, working, workSize, 0.0, 0.0, Imgproc.INTER_AREA)
            val w = working.cols().toDouble()
            val h = working.rows().toDouble()
            val frameArea = w * h

            Imgproc.cvtColor(working, bgr, Imgproc.COLOR_RGBA2BGR)
            Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
            Core.split(lab, labChannels)
            val lChan = labChannels[0]

            // Median blur (kernel 11) wipes out text strokes while keeping crisp page borders
            Imgproc.medianBlur(lChan, medianL, 11)

            // Also compute multi-channel max gradient so color transitions (white paper on wood desk) stand out
            val edgesLow = Mat()
            val edgesHigh = Mat()
            val otsuMat = Mat()
            val highT = Imgproc.threshold(medianL, otsuMat, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
            otsuMat.release()
            Imgproc.Canny(medianL, edgesLow, max(15.0, highT * 0.30), max(50.0, highT * 0.85))
            Imgproc.Canny(medianL, edgesHigh, 35.0, 115.0)
            Core.bitwise_or(edgesLow, edgesHigh, edges)
            edgesLow.release()
            edgesHigh.release()

            val dilateKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
            Imgproc.dilate(edges, dilated, dilateKernel)
            dilateKernel.release()

            // Stage 1: Exact convex 4-corner contour from median-smoothed edge map
            val contourQuad = findBestQuadFromEdgeMap(dilated, w, h, frameArea)
            if (contourQuad != null) {
                return orderNormalizedQuad(contourQuad)
            }

            // Stage 2: Hough line border intersection (handles fingers at bottom / curved book spine)
            val houghQuad = findQuadFromHoughLines(dilated, w, h, frameArea)
            if (houghQuad != null) {
                return orderNormalizedQuad(houghQuad)
            }

            // Stage 3: Paper-vs-background Lab segmentation + hull / rotated rect
            val paperQuad = findPaperBlobQuad(labChannels, w, h, frameArea)
            if (paperQuad != null) {
                return orderNormalizedQuad(paperQuad)
            }

            // Stage 4: Text-line skew + content bounding quad
            val textQuad = estimateTextRegionAndSkewQuad(lChan, w, h)
            if (textQuad != null) {
                return orderNormalizedQuad(textQuad)
            }

            defaultFullQuad()
        } catch (_: Throwable) {
            defaultFullQuad()
        } finally {
            srcRgba.release()
            working.release()
            bgr.release()
            lab.release()
            labChannels.forEach { it.release() }
            medianL.release()
            edges.release()
            dilated.release()
        }
    }

    private fun findBestQuadFromEdgeMap(
        edgeMap: Mat,
        w: Double,
        h: Double,
        frameArea: Double
    ): List<Point2D>? {
        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(edgeMap, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        hierarchy.release()

        contours.sortByDescending { Imgproc.contourArea(it) }

        var bestScore = Double.NEGATIVE_INFINITY
        var bestQuad: List<Point2D>? = null

        val topCount = min(16, contours.size)
        for (i in 0 until topCount) {
            val contour = contours[i]
            val area = Imgproc.contourArea(contour)
            val areaRatio = area / frameArea
            if (areaRatio < 0.14 || areaRatio > 0.96) continue

            val contour2f = MatOfPoint2f(*contour.toArray())
            val peri = Imgproc.arcLength(contour2f, true)
            for (epsFactor in doubleArrayOf(0.02, 0.035, 0.05)) {
                val approx2f = MatOfPoint2f()
                Imgproc.approxPolyDP(contour2f, approx2f, epsFactor * peri, true)
                val pts = approx2f.toArray()
                if (pts.size == 4) {
                    val approxPoly = MatOfPoint(*pts)
                    val convex = Imgproc.isContourConvex(approxPoly)
                    approxPoly.release()
                    if (convex) {
                        val normPts = pts.map {
                            Point2D(
                                (it.x / w).toFloat().coerceIn(0f, 1f),
                                (it.y / h).toFloat().coerceIn(0f, 1f)
                            )
                        }
                        if (isValidDocumentQuad(normPts)) {
                            val orthoScore = computeOrthogonalityScore(normPts)
                            val score = areaRatio * 1.35 + orthoScore * 0.75
                            if (score > bestScore) {
                                bestScore = score
                                bestQuad = normPts
                            }
                        }
                    }
                    approx2f.release()
                    break
                }
                approx2f.release()
            }
            contour2f.release()
        }

        contours.forEach { it.release() }
        return bestQuad
    }

    private data class Segment2D(
        val x1: Double,
        val y1: Double,
        val x2: Double,
        val y2: Double
    ) {
        val length: Double get() = hypot(x2 - x1, y2 - y1)
        val midX: Double get() = (x1 + x2) * 0.5
        val midY: Double get() = (y1 + y2) * 0.5
        val angleDeg: Double get() = Math.toDegrees(atan2(y2 - y1, x2 - x1))
    }

    private fun findQuadFromHoughLines(
        edgeMap: Mat,
        w: Double,
        h: Double,
        frameArea: Double
    ): List<Point2D>? {
        val linesMat = Mat()
        return try {
            val minLen = min(w, h) * 0.22
            val maxGap = min(w, h) * 0.08
            Imgproc.HoughLinesP(edgeMap, linesMat, 1.0, Math.PI / 180.0, 55, minLen, maxGap)
            if (linesMat.rows() < 4) return null

            val horiz = mutableListOf<Segment2D>()
            val vert = mutableListOf<Segment2D>()

            for (r in 0 until linesMat.rows()) {
                val v = linesMat.get(r, 0) ?: continue
                val seg = Segment2D(v[0], v[1], v[2], v[3])
                var deg = abs(seg.angleDeg)
                if (deg > 90.0) deg = 180.0 - deg
                if (deg <= 32.0) {
                    horiz.add(seg)
                } else if (deg >= 58.0) {
                    vert.add(seg)
                }
            }

            // Pick best top, bottom, left, right border segments
            val topSeg = horiz.filter { it.midY < h * 0.42 }
                .maxByOrNull { it.length * (1.2 - it.midY / h) } ?: return null
            val bottomSeg = horiz.filter { it.midY > h * 0.58 }
                .maxByOrNull { it.length * (0.2 + it.midY / h) } ?: return null
            val leftSeg = vert.filter { it.midX < w * 0.42 }
                .maxByOrNull { it.length * (1.2 - it.midX / w) } ?: return null
            val rightSeg = vert.filter { it.midX > w * 0.58 }
                .maxByOrNull { it.length * (0.2 + it.midX / w) } ?: return null

            val tl = intersectSegments(topSeg, leftSeg) ?: return null
            val tr = intersectSegments(topSeg, rightSeg) ?: return null
            val br = intersectSegments(bottomSeg, rightSeg) ?: return null
            val bl = intersectSegments(bottomSeg, leftSeg) ?: return null

            val rawPts = listOf(tl, tr, br, bl)
            // Ensure intersections don't shoot far outside frame
            if (rawPts.any { it.x < -w * 0.12 || it.x > w * 1.12 || it.y < -h * 0.12 || it.y > h * 1.12 }) {
                return null
            }

            val normPts = rawPts.map {
                Point2D(
                    (it.x / w).toFloat().coerceIn(0f, 1f),
                    (it.y / h).toFloat().coerceIn(0f, 1f)
                )
            }
            val quadArea = computeQuadArea(normPts)
            if (quadArea < 0.18 || quadArea > 0.96) return null
            if (!isValidDocumentQuad(normPts)) return null
            normPts
        } finally {
            linesMat.release()
        }
    }

    private fun intersectSegments(a: Segment2D, b: Segment2D): Point? {
        val a1 = a.y2 - a.y1
        val b1 = a.x1 - a.x2
        val c1 = a1 * a.x1 + b1 * a.y1

        val a2 = b.y2 - b.y1
        val b2 = b.x1 - b.x2
        val c2 = a2 * b.x1 + b2 * b.y1

        val det = a1 * b2 - a2 * b1
        if (abs(det) < 1e-5) return null
        val x = (b2 * c1 - b1 * c2) / det
        val y = (a1 * c2 - a2 * c1) / det
        return Point(x, y)
    }

    private fun findPaperBlobQuad(
        labChannels: List<Mat>,
        w: Double,
        h: Double,
        frameArea: Double
    ): List<Point2D>? {
        val lChan = labChannels[0]
        val aChan = labChannels[1]
        val bChan = labChannels[2]

        val neutralA = Mat()
        val neutralB = Mat()
        val chroma = Mat()
        val paperScore = Mat()
        val mask = Mat()
        val morph = Mat()
        return try {
            // Distance from neutral gray/white in Lab (128 is neutral)
            Core.absdiff(aChan, Scalar(128.0), neutralA)
            Core.absdiff(bChan, Scalar(128.0), neutralB)
            Core.add(neutralA, neutralB, chroma)
            Core.subtract(lChan, chroma, paperScore)
            Imgproc.GaussianBlur(paperScore, paperScore, Size(11.0, 11.0), 0.0)
            Imgproc.threshold(paperScore, mask, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)

            val kClose = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(19.0, 19.0))
            val kOpen = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(11.0, 11.0))
            Imgproc.morphologyEx(mask, morph, Imgproc.MORPH_CLOSE, kClose)
            Imgproc.morphologyEx(morph, morph, Imgproc.MORPH_OPEN, kOpen)
            kClose.release()
            kOpen.release()

            val contours = ArrayList<MatOfPoint>()
            val hierarchy = Mat()
            Imgproc.findContours(morph, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            hierarchy.release()

            val largest = contours.maxByOrNull { Imgproc.contourArea(it) }
            if (largest != null) {
                val areaRatio = Imgproc.contourArea(largest) / frameArea
                if (areaRatio in 0.16..0.94) {
                    val hullIdx = MatOfInt()
                    Imgproc.convexHull(largest, hullIdx)
                    val contourPts = largest.toArray()
                    val hullPts = hullIdx.toArray().map { contourPts[it] }.toTypedArray()
                    hullIdx.release()

                    val hull2f = MatOfPoint2f(*hullPts)
                    val peri = Imgproc.arcLength(hull2f, true)
                    val approx2f = MatOfPoint2f()
                    Imgproc.approxPolyDP(hull2f, approx2f, 0.03 * peri, true)

                    val pts = if (approx2f.toArray().size == 4) {
                        approx2f.toArray()
                    } else {
                        val rect = Imgproc.minAreaRect(hull2f)
                        val box = Array(4) { Point() }
                        rect.points(box)
                        box
                    }
                    hull2f.release()
                    approx2f.release()

                    val norm = pts.map {
                        Point2D(
                            (it.x / w).toFloat().coerceIn(0f, 1f),
                            (it.y / h).toFloat().coerceIn(0f, 1f)
                        )
                    }
                    contours.forEach { it.release() }
                    if (isValidDocumentQuad(norm)) return norm
                } else {
                    contours.forEach { it.release() }
                }
            }
            null
        } catch (_: Throwable) {
            null
        } finally {
            neutralA.release()
            neutralB.release()
            chroma.release()
            paperScore.release()
            mask.release()
            morph.release()
        }
    }

    /**
     * Fallback for open-book / close-up angled text photos where paper edges lie off-frame or
     * are obscured: estimates text-line tilt angle via HoughLinesP on Sobel/gradient text blobs
     * and builds a valid oriented quad centered on the text/paper area.
     */
    private fun estimateTextRegionAndSkewQuad(lChan: Mat, w: Double, h: Double): List<Point2D>? {
        val normBg = estimateLocalBackground(lChan)
        val divided = Mat()
        val textMask = Mat()
        val textLines = Mat()
        val linesMat = Mat()
        return try {
            Core.divide(lChan, normBg, divided, 255.0)
            Imgproc.adaptiveThreshold(
                divided,
                textMask,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY_INV,
                21,
                14.0
            )
            val horizKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(17.0, 3.0))
            Imgproc.dilate(textMask, textLines, horizKernel)
            horizKernel.release()

            Imgproc.HoughLinesP(textLines, linesMat, 1.0, Math.PI / 180.0, 45, w * 0.14, 14.0)
            val weightedAngles = mutableListOf<Pair<Double, Double>>()
            for (r in 0 until linesMat.rows()) {
                val v = linesMat.get(r, 0) ?: continue
                val seg = Segment2D(v[0], v[1], v[2], v[3])
                var deg = seg.angleDeg
                if (deg > 90.0) deg -= 180.0
                if (deg < -90.0) deg += 180.0
                if (abs(deg) in 1.2..26.0) {
                    weightedAngles.add(deg to seg.length)
                }
            }
            if (weightedAngles.size < 3) return null
            weightedAngles.sortBy { it.first }
            val medianDeg = weightedAngles[weightedAngles.size / 2].first

            // Construct an inscribed rotated rectangle centered on the page so no edge clips out of bounds
            val rad = Math.toRadians(medianDeg)
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val hw = 0.44f
            val hh = 0.44f

            fun rot(dx: Float, dy: Float): Point2D = Point2D(
                (0.5f + dx * cosA - dy * sinA).coerceIn(0.01f, 0.99f),
                (0.5f + dx * sinA + dy * cosA).coerceIn(0.01f, 0.99f)
            )
            listOf(rot(-hw, -hh), rot(hw, -hh), rot(hw, hh), rot(-hw, hh))
        } catch (_: Throwable) {
            null
        } finally {
            normBg.release()
            divided.release()
            textMask.release()
            textLines.release()
            linesMat.release()
        }
    }

    /**
     * Post-warp refinement:
     * 1. Measures residual fine skew angle (1 deg .. 16 deg) of horizontal text lines and straightens it.
     * 2. Trims dark outer margins/desk slivers around the page while protecting all text pixels.
     */
    private fun refineSkewAndTrimBordersOpenCv(bitmap: Bitmap): Bitmap {
        val rgba = Mat()
        val gray = Mat()
        val working = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            val scale = min(1.0, 720.0 / max(rgba.cols(), rgba.rows()))
            Imgproc.resize(
                rgba,
                working,
                Size(max(64.0, rgba.cols() * scale), max(64.0, rgba.rows() * scale)),
                0.0,
                0.0,
                Imgproc.INTER_AREA
            )
            Imgproc.cvtColor(working, gray, Imgproc.COLOR_RGBA2GRAY)

            // 1. Fine text-line deskew if residual tilt > 1.2 degrees
            val skewDeg = measureFineTextSkew(gray)
            var currentRgba = rgba
            var shouldReleaseCurrent = false
            if (abs(skewDeg) in 1.2..16.0) {
                val center = Point(currentRgba.cols() / 2.0, currentRgba.rows() / 2.0)
                val rotMat = Imgproc.getRotationMatrix2D(center, skewDeg, 1.0)
                val deskewed = Mat()
                Imgproc.warpAffine(
                    currentRgba,
                    deskewed,
                    rotMat,
                    currentRgba.size(),
                    Imgproc.INTER_CUBIC,
                    Core.BORDER_REPLICATE,
                    Scalar(255.0, 255.0, 255.0, 255.0)
                )
                rotMat.release()
                currentRgba = deskewed
                shouldReleaseCurrent = true
            }

            // 2. Smart dark-border trim (removes thin dark desk/spine margins up to 12% per side)
            val grayForTrim = Mat()
            Imgproc.cvtColor(currentRgba, grayForTrim, Imgproc.COLOR_RGBA2GRAY)
            val cropRect = computeSafeDarkBorderTrim(grayForTrim)
            grayForTrim.release()

            val finalMat = if (cropRect != null) {
                val sub = Mat(currentRgba, cropRect)
                val out = sub.clone()
                sub.release()
                if (shouldReleaseCurrent) currentRgba.release()
                out
            } else {
                currentRgba
            }

            val outBmp = Bitmap.createBitmap(finalMat.cols(), finalMat.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(finalMat, outBmp)
            if (finalMat !== rgba) finalMat.release()
            outBmp
        } catch (_: Throwable) {
            bitmap
        } finally {
            rgba.release()
            gray.release()
            working.release()
        }
    }

    private fun measureFineTextSkew(gray: Mat): Double {
        val bg = estimateLocalBackground(gray)
        val divided = Mat()
        val bin = Mat()
        val dilated = Mat()
        val lines = Mat()
        return try {
            Core.divide(gray, bg, divided, 255.0)
            Imgproc.adaptiveThreshold(
                divided,
                bin,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY_INV,
                19,
                13.0
            )
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(15.0, 3.0))
            Imgproc.dilate(bin, dilated, kernel)
            kernel.release()

            Imgproc.HoughLinesP(dilated, lines, 1.0, Math.PI / 360.0, 40, gray.cols() * 0.16, 12.0)
            val angles = mutableListOf<Double>()
            for (r in 0 until lines.rows()) {
                val v = lines.get(r, 0) ?: continue
                val seg = Segment2D(v[0], v[1], v[2], v[3])
                var deg = seg.angleDeg
                if (deg > 90.0) deg -= 180.0
                if (deg < -90.0) deg += 180.0
                if (abs(deg) <= 16.0) {
                    angles.add(deg)
                }
            }
            if (angles.size < 4) return 0.0
            angles.sort()
            angles[angles.size / 2]
        } catch (_: Throwable) {
            0.0
        } finally {
            bg.release()
            divided.release()
            bin.release()
            dilated.release()
            lines.release()
        }
    }

    private fun computeSafeDarkBorderTrim(gray: Mat): org.opencv.core.Rect? {
        val w = gray.cols()
        val h = gray.rows()
        if (w < 200 || h < 200) return null

        // Sample central paper brightness
        val centerPatch = Mat(
            gray,
            org.opencv.core.Rect(w / 4, h / 4, w / 2, h / 2)
        )
        val centerMean = Core.mean(centerPatch).`val`[0]
        centerPatch.release()
        val darkThreshold = centerMean * 0.62

        val rowMeans = Mat()
        val colMeans = Mat()
        Core.reduce(gray, rowMeans, 1, Core.REDUCE_AVG, CvType.CV_64F)
        Core.reduce(gray, colMeans, 0, Core.REDUCE_AVG, CvType.CV_64F)

        val maxTrimY = (h * 0.11).toInt()
        val maxTrimX = (w * 0.11).toInt()

        var top = 0
        while (top < maxTrimY && rowMeans.get(top, 0)[0] < darkThreshold) top++
        var bottom = h - 1
        while (bottom > h - 1 - maxTrimY && rowMeans.get(bottom, 0)[0] < darkThreshold) bottom--
        var left = 0
        while (left < maxTrimX && colMeans.get(0, left)[0] < darkThreshold) left++
        var right = w - 1
        while (right > w - 1 - maxTrimX && colMeans.get(0, right)[0] < darkThreshold) right--

        rowMeans.release()
        colMeans.release()

        val newW = right - left + 1
        val newH = bottom - top + 1
        if (newW < w * 0.72 || newH < h * 0.72) return null
        if (left == 0 && top == 0 && right == w - 1 && bottom == h - 1) return null
        return org.opencv.core.Rect(left, top, newW, newH)
    }

    fun warpPerspectiveOpenCv(
        bitmap: Bitmap,
        quad: List<Point2D>,
        rotationDegrees: Int
    ): Bitmap {
        if (!ensureOpenCv() || quad.size != 4) {
            return rotateBitmap(bitmap, rotationDegrees)
        }

        val ordered = orderNormalizedQuad(quad)
        val w = bitmap.width.toDouble()
        val h = bitmap.height.toDouble()

        val tl = Point(ordered[0].x * w, ordered[0].y * h)
        val tr = Point(ordered[1].x * w, ordered[1].y * h)
        val br = Point(ordered[2].x * w, ordered[2].y * h)
        val bl = Point(ordered[3].x * w, ordered[3].y * h)

        val widthTop = hypot(tr.x - tl.x, tr.y - tl.y)
        val widthBottom = hypot(br.x - bl.x, br.y - bl.y)
        val heightLeft = hypot(bl.x - tl.x, bl.y - tl.y)
        val heightRight = hypot(br.x - tr.x, br.y - tr.y)

        var targetW = max(widthTop, widthBottom).roundToInt().coerceAtLeast(320)
        var targetH = max(heightLeft, heightRight).roundToInt().coerceAtLeast(320)

        val maxOut = 2200
        if (targetW > maxOut || targetH > maxOut) {
            val scale = maxOut.toDouble() / max(targetW, targetH)
            targetW = (targetW * scale).roundToInt()
            targetH = (targetH * scale).roundToInt()
        }

        val srcMat = Mat()
        val dstMat = Mat()
        val srcPts = MatOfPoint2f(tl, tr, br, bl)
        val dstPts = MatOfPoint2f(
            Point(0.0, 0.0),
            Point((targetW - 1).toDouble(), 0.0),
            Point((targetW - 1).toDouble(), (targetH - 1).toDouble()),
            Point(0.0, (targetH - 1).toDouble())
        )
        val transform = Imgproc.getPerspectiveTransform(srcPts, dstPts)

        return try {
            Utils.bitmapToMat(bitmap, srcMat)
            Imgproc.warpPerspective(
                srcMat,
                dstMat,
                transform,
                Size(targetW.toDouble(), targetH.toDouble()),
                Imgproc.INTER_CUBIC,
                Core.BORDER_REPLICATE,
                Scalar(255.0, 255.0, 255.0, 255.0)
            )
            val warped = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(dstMat, warped)
            if (rotationDegrees % 360 != 0) {
                val rotated = rotateBitmap(warped, rotationDegrees)
                warped.recycle()
                rotated
            } else {
                warped
            }
        } finally {
            srcMat.release()
            dstMat.release()
            srcPts.release()
            dstPts.release()
            transform.release()
        }
    }

    fun enhanceDocumentOpenCv(
        bitmap: Bitmap,
        filter: EnhanceFilter,
        autoSharpen: Boolean
    ): Bitmap {
        if (filter == EnhanceFilter.ORIGINAL) {
            return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        if (!ensureOpenCv()) {
            return enhanceDocumentFallback(bitmap, filter)
        }

        val rgba = Mat()
        val bgr = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)

            val processedBgr = when (filter) {
                EnhanceFilter.MAGIC_COLOR -> applyMagicScan(bgr, proMode = false, sharpen = autoSharpen)
                EnhanceFilter.MAGIC_PRO -> applyMagicScan(bgr, proMode = true, sharpen = autoSharpen)
                EnhanceFilter.NO_SHADOW -> applyShadowRemoval(bgr, contrastGain = 1.24, whiteLift = 1.08, sharpen = autoSharpen)
                EnhanceFilter.BW_SHARP -> applyBlackWhiteSharp(bgr)
                EnhanceFilter.GRAYSCALE -> applyGrayscaleEnhance(bgr, sharpen = autoSharpen)
                EnhanceFilter.ORIGINAL -> bgr.clone()
            }

            val outRgba = Mat()
            Imgproc.cvtColor(processedBgr, outRgba, Imgproc.COLOR_BGR2RGBA)
            val result = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(outRgba, result)
            processedBgr.release()
            outRgba.release()
            result
        } finally {
            rgba.release()
            bgr.release()
        }
    }

    /**
     * Float32 ratio illumination normalization so uneven yellow/gray paper shadows become crisp pure white
     * without banding, while keeping ink dark and color highlights preserved.
     */
    private fun applyShadowRemoval(
        bgr: Mat,
        contrastGain: Double,
        whiteLift: Double,
        sharpen: Boolean
    ): Mat {
        val channels = ArrayList<Mat>()
        Core.split(bgr, channels)
        val normChannels = ArrayList<Mat>(3)

        for (ch in channels) {
            val bg = estimateLocalBackground(ch)
            val chF = Mat()
            val bgF = Mat()
            val ratio = Mat()

            ch.convertTo(chF, CvType.CV_32F)
            bg.convertTo(bgF, CvType.CV_32F)
            bg.release()
            Core.max(bgF, Scalar(18.0), bgF)
            Core.divide(chF, bgF, ratio, 255.0 * whiteLift)
            chF.release()
            bgF.release()

            val contrasted = Mat()
            // Stretch dark ink down and lift white paper cleanly to 255
            val beta = -255.0 * (contrastGain - 1.0) * 0.82
            ratio.convertTo(contrasted, CvType.CV_8U, contrastGain, beta)
            ratio.release()
            normChannels.add(contrasted)
        }
        channels.forEach { it.release() }

        val merged = Mat()
        Core.merge(normChannels, merged)
        normChannels.forEach { it.release() }

        return if (sharpen) {
            val sharpened = applyDocumentSharpen(merged, amount = 0.72)
            merged.release()
            sharpened
        } else {
            merged
        }
    }

    private fun applyMagicScan(bgr: Mat, proMode: Boolean, sharpen: Boolean): Mat {
        // 1. Float32 shadow removal + pure-white paper normalization
        val clean = applyShadowRemoval(
            bgr = bgr,
            contrastGain = if (proMode) 1.48 else 1.32,
            whiteLift = if (proMode) 1.14 else 1.10,
            sharpen = false
        )

        // 2. Lab luminance CLAHE + crisp black-ink / pure-white-paper stretch
        val lab = Mat()
        val labChannels = ArrayList<Mat>()
        Imgproc.cvtColor(clean, lab, Imgproc.COLOR_BGR2Lab)
        clean.release()
        Core.split(lab, labChannels)

        val lChan = labChannels[0]
        val clahe = Imgproc.createCLAHE(if (proMode) 2.5 else 1.9, Size(8.0, 8.0))
        val lClahe = Mat()
        clahe.apply(lChan, lClahe)
        lChan.release()

        // Lift bright paper >= 210 smoothly to 255 while deepening dark text
        val lStretched = Mat()
        val alpha = if (proMode) 1.36 else 1.24
        val beta = if (proMode) -42.0 else -26.0
        lClahe.convertTo(lStretched, -1, alpha, beta)
        lClahe.release()

        labChannels[0] = lStretched
        Core.merge(labChannels, lab)
        labChannels.forEach { it.release() }

        val enhancedBgr = Mat()
        Imgproc.cvtColor(lab, enhancedBgr, Imgproc.COLOR_Lab2BGR)
        lab.release()

        if (!sharpen) return enhancedBgr

        val sharpened = applyDocumentSharpen(
            enhancedBgr,
            amount = if (proMode) 1.05 else 0.85
        )
        enhancedBgr.release()
        return sharpened
    }

    private fun applyBlackWhiteSharp(bgr: Mat): Mat {
        val gray = Mat()
        Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
        val bg = estimateLocalBackground(gray)
        val norm = Mat()
        Core.divide(gray, bg, norm, 255.0)
        gray.release()
        bg.release()

        val sharpened = applyDocumentSharpen(norm, amount = 0.75)
        norm.release()

        val bw = Mat()
        val blockSize = (min(bgr.cols(), bgr.rows()) / 28).let { size ->
            val odd = if (size % 2 == 0) size + 1 else size
            odd.coerceIn(19, 45)
        }
        Imgproc.adaptiveThreshold(
            sharpened,
            bw,
            255.0,
            Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
            Imgproc.THRESH_BINARY,
            blockSize,
            13.0
        )
        sharpened.release()

        val outBgr = Mat()
        Imgproc.cvtColor(bw, outBgr, Imgproc.COLOR_GRAY2BGR)
        bw.release()
        return outBgr
    }

    private fun applyGrayscaleEnhance(bgr: Mat, sharpen: Boolean): Mat {
        val gray = Mat()
        Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
        val bg = estimateLocalBackground(gray)
        val norm = Mat()
        Core.divide(gray, bg, norm, 255.0)
        gray.release()
        bg.release()

        val contrasted = Mat()
        norm.convertTo(contrasted, -1, 1.32, -32.0)
        norm.release()

        val finalGray = if (sharpen) {
            val s = applyDocumentSharpen(contrasted, amount = 0.80)
            contrasted.release()
            s
        } else {
            contrasted
        }

        val outBgr = Mat()
        Imgproc.cvtColor(finalGray, outBgr, Imgproc.COLOR_GRAY2BGR)
        finalGray.release()
        return outBgr
    }

    private fun estimateLocalBackground(channel: Mat): Mat {
        val small = Mat()
        val dilated = Mat()
        val blurred = Mat()
        val upscaled = Mat()

        val scale = 0.25
        val sw = max(16.0, (channel.cols() * scale).roundToInt().toDouble())
        val sh = max(16.0, (channel.rows() * scale).roundToInt().toDouble())
        Imgproc.resize(channel, small, Size(sw, sh), 0.0, 0.0, Imgproc.INTER_AREA)

        val kSize = max(9, (min(sw, sh) / 10.0).roundToInt()).let { if (it % 2 == 0) it + 1 else it }
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(kSize.toDouble(), kSize.toDouble()))
        Imgproc.dilate(small, dilated, kernel)
        kernel.release()
        small.release()

        Imgproc.GaussianBlur(dilated, blurred, Size(0.0, 0.0), max(4.0, kSize / 2.2))
        dilated.release()

        Imgproc.resize(blurred, upscaled, channel.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        blurred.release()
        return upscaled
    }

    private fun applyDocumentSharpen(src: Mat, amount: Double): Mat {
        val blurred = Mat()
        val unsharp = Mat()
        Imgproc.GaussianBlur(src, blurred, Size(0.0, 0.0), 1.2)
        Core.addWeighted(src, 1.0 + amount, blurred, -amount, 0.0, unsharp)
        blurred.release()
        return unsharp
    }

    private fun enhanceDocumentFallback(bitmap: Bitmap, filter: EnhanceFilter): Bitmap {
        if (filter == EnhanceFilter.ORIGINAL) return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cm = when (filter) {
            EnhanceFilter.GRAYSCALE, EnhanceFilter.BW_SHARP -> ColorMatrix().apply {
                setSaturation(0f)
                postConcat(contrastColorMatrix(1.5f, -38f))
            }
            else -> contrastColorMatrix(1.35f, -24f)
        }
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        return out
    }

    private fun contrastColorMatrix(contrast: Float, brightness: Float): ColorMatrix {
        return ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    fun defaultFullQuad(): List<Point2D> = listOf(
        Point2D(0.02f, 0.02f),
        Point2D(0.98f, 0.02f),
        Point2D(0.98f, 0.98f),
        Point2D(0.02f, 0.98f)
    )

    fun orderNormalizedQuad(points: List<Point2D>): List<Point2D> {
        if (points.size != 4) return defaultFullQuad()
        val tl = points.minBy { it.x + it.y }
        val br = points.maxBy { it.x + it.y }
        val remaining = points.filter { it !== tl && it !== br }
        if (remaining.size != 2) return defaultFullQuad()
        val tr = if (remaining[0].x >= remaining[1].x) remaining[0] else remaining[1]
        val bl = if (tr === remaining[0]) remaining[1] else remaining[0]
        return listOf(tl, tr, br, bl)
    }

    private fun computeQuadArea(pts: List<Point2D>): Double {
        if (pts.size != 4) return 0.0
        var sum = 0.0
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            sum += pts[i].x * pts[j].y - pts[j].x * pts[i].y
        }
        return abs(sum) * 0.5
    }

    private fun isValidDocumentQuad(pts: List<Point2D>): Boolean {
        val ordered = orderNormalizedQuad(pts)
        val topW = hypot(ordered[1].x - ordered[0].x, ordered[1].y - ordered[0].y)
        val bottomW = hypot(ordered[2].x - ordered[3].x, ordered[2].y - ordered[3].y)
        val leftH = hypot(ordered[3].x - ordered[0].x, ordered[3].y - ordered[0].y)
        val rightH = hypot(ordered[2].x - ordered[1].x, ordered[2].y - ordered[1].y)
        if (min(topW, bottomW) < 0.22f || min(leftH, rightH) < 0.22f) return false
        val widthRatio = max(topW, bottomW) / max(0.01f, min(topW, bottomW))
        val heightRatio = max(leftH, rightH) / max(0.01f, min(leftH, rightH))
        return widthRatio < 2.5f && heightRatio < 2.5f
    }

    private fun computeOrthogonalityScore(pts: List<Point2D>): Double {
        val ordered = orderNormalizedQuad(pts)
        var totalCosError = 0.0
        for (i in 0 until 4) {
            val prev = ordered[(i + 3) % 4]
            val curr = ordered[i]
            val next = ordered[(i + 1) % 4]
            val vx1 = (prev.x - curr.x).toDouble()
            val vy1 = (prev.y - curr.y).toDouble()
            val vx2 = (next.x - curr.x).toDouble()
            val vy2 = (next.y - curr.y).toDouble()
            val denom = hypot(vx1, vy1) * hypot(vx2, vy2)
            if (denom > 1e-6) {
                val cosVal = abs((vx1 * vx2 + vy1 * vy2) / denom)
                totalCosError += cosVal
            }
        }
        return (1.0 - (totalCosError / 4.0)).coerceIn(0.0, 1.0)
    }

    private fun rotateBitmap(bitmap: Bitmap, degrees: Int): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val matrix = Matrix().apply { postRotate(norm.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun createThumbnail(bitmap: Bitmap, maxDim: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxDim) return bitmap
        val scale = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).roundToInt().coerceAtLeast(1),
            (bitmap.height * scale).roundToInt().coerceAtLeast(1),
            true
        )
    }

    private fun saveJpeg(bitmap: Bitmap, dest: File, quality: Int) {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
    }

    fun decodeSampledBitmapFromFile(path: String, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        opts.inSampleSize = computeInSampleSize(opts.outWidth, opts.outHeight, maxDim)
        opts.inJustDecodeBounds = false
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun decodeSampledBitmapFromUri(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun applyExifOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val longest = max(width, height)
        while ((longest / inSampleSize) > maxDim * 1.5) {
            inSampleSize *= 2
        }
        return inSampleSize
    }
}
