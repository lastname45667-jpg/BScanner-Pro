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
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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

        val warped = if (hasCv && (autoCropStraighten || customQuad != null)) {
            warpPerspectiveOpenCv(rawBitmap, quad, rotationDegrees)
        } else {
            rotateBitmap(rawBitmap, rotationDegrees)
        }

        val activeFilter = if (autoEnhanceClarity || filter != EnhanceFilter.MAGIC_COLOR) {
            filter
        } else {
            EnhanceFilter.ORIGINAL
        }

        val enhanced = if (hasCv) {
            enhanceDocumentOpenCv(warped, activeFilter, autoSharpenText)
        } else {
            enhanceDocumentFallback(warped, activeFilter)
        }

        saveJpeg(enhanced, File(enhancedOutPath), quality = 94)
        val thumb = createThumbnail(enhanced, maxDim = 420)
        saveJpeg(thumb, File(thumbOutPath), quality = 86)

        if (thumb !== enhanced) thumb.recycle()
        if (enhanced !== warped) enhanced.recycle()
        if (warped !== rawBitmap) warped.recycle()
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

    fun detectDocumentQuadOpenCv(bitmap: Bitmap): List<Point2D> {
        if (!ensureOpenCv()) return defaultFullQuad()

        val srcRgba = Mat()
        val working = Mat()
        val gray = Mat()
        val blurred = Mat()
        val closed = Mat()
        val edges = Mat()
        val dilated = Mat()

        return try {
            Utils.bitmapToMat(bitmap, srcRgba)
            val maxWorkDim = 720.0
            val scale = min(1.0, maxWorkDim / max(srcRgba.cols(), srcRgba.rows()))
            val workSize = Size(
                max(64.0, (srcRgba.cols() * scale).roundToInt().toDouble()),
                max(64.0, (srcRgba.rows() * scale).roundToInt().toDouble())
            )
            Imgproc.resize(srcRgba, working, workSize, 0.0, 0.0, Imgproc.INTER_AREA)
            val w = working.cols().toDouble()
            val h = working.rows().toDouble()
            val frameArea = w * h

            Imgproc.cvtColor(working, gray, Imgproc.COLOR_RGBA2GRAY)

            // Strategy 1: Suppress internal text lines via morphological close, then run adaptive Canny
            val closeKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(11.0, 11.0))
            Imgproc.morphologyEx(gray, closed, Imgproc.MORPH_CLOSE, closeKernel)
            closeKernel.release()
            Imgproc.GaussianBlur(closed, blurred, Size(5.0, 5.0), 0.0)

            val otsuMat = Mat()
            val highThresh = Imgproc.threshold(blurred, otsuMat, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
            otsuMat.release()
            val lowThresh = max(18.0, highThresh * 0.42)
            Imgproc.Canny(blurred, edges, lowThresh, max(60.0, highThresh * 1.15))

            val dilateKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
            Imgproc.dilate(edges, dilated, dilateKernel)
            dilateKernel.release()

            val contourQuad = findBestQuadFromEdgeMap(dilated, w, h, frameArea)
            if (contourQuad != null) {
                return orderNormalizedQuad(contourQuad)
            }

            // Strategy 2: Bright-paper foreground segmentation + rotated rectangle for angled book/desk pages
            val brightQuad = findPaperBlobQuad(working, gray, w, h, frameArea)
            if (brightQuad != null) {
                return orderNormalizedQuad(brightQuad)
            }

            // Strategy 3: Skew angle estimation from text lines so tilted full-frame pages still straighten
            val skewQuad = estimateTextDeskewQuad(edges, w, h)
            if (skewQuad != null) {
                return orderNormalizedQuad(skewQuad)
            }

            defaultFullQuad()
        } catch (_: Throwable) {
            defaultFullQuad()
        } finally {
            srcRgba.release()
            working.release()
            gray.release()
            blurred.release()
            closed.release()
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

        val topCount = min(14, contours.size)
        for (i in 0 until topCount) {
            val contour = contours[i]
            val area = Imgproc.contourArea(contour)
            val areaRatio = area / frameArea
            if (areaRatio < 0.14 || areaRatio > 0.97) continue

            val contour2f = MatOfPoint2f(*contour.toArray())
            val peri = Imgproc.arcLength(contour2f, true)
            val approx2f = MatOfPoint2f()
            Imgproc.approxPolyDP(contour2f, approx2f, 0.025 * peri, true)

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
                        val score = areaRatio * 1.4 + orthoScore * 0.6
                        if (score > bestScore) {
                            bestScore = score
                            bestQuad = normPts
                        }
                    }
                }
            }
            contour2f.release()
            approx2f.release()
        }

        contours.forEach { it.release() }
        return bestQuad
    }

    private fun findPaperBlobQuad(
        workingRgba: Mat,
        gray: Mat,
        w: Double,
        h: Double,
        frameArea: Double
    ): List<Point2D>? {
        val hsv = Mat()
        val channels = ArrayList<Mat>()
        val mask = Mat()
        val morph = Mat()
        return try {
            Imgproc.cvtColor(workingRgba, hsv, Imgproc.COLOR_RGBA2RGB)
            val rgb = hsv.clone()
            Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
            rgb.release()
            Core.split(hsv, channels)
            // Paper tends to be higher value and lower saturation than dark/colored surroundings
            val sat = channels[1]
            val value = channels[2]
            val paperScore = Mat()
            Core.subtract(value, sat, paperScore)
            Imgproc.GaussianBlur(paperScore, paperScore, Size(9.0, 9.0), 0.0)
            Imgproc.threshold(paperScore, mask, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
            paperScore.release()

            val k = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(15.0, 15.0))
            Imgproc.morphologyEx(mask, morph, Imgproc.MORPH_CLOSE, k)
            Imgproc.morphologyEx(morph, morph, Imgproc.MORPH_OPEN, k)
            k.release()

            val contours = ArrayList<MatOfPoint>()
            val hierarchy = Mat()
            Imgproc.findContours(morph, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            hierarchy.release()

            val largest = contours.maxByOrNull { Imgproc.contourArea(it) }
            if (largest != null) {
                val areaRatio = Imgproc.contourArea(largest) / frameArea
                if (areaRatio in 0.16..0.93) {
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
                            (it.x / w).toFloat().coerceIn(0.01f, 0.99f),
                            (it.y / h).toFloat().coerceIn(0.01f, 0.99f)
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
            hsv.release()
            channels.forEach { it.release() }
            mask.release()
            morph.release()
        }
    }

    private fun estimateTextDeskewQuad(edges: Mat, w: Double, h: Double): List<Point2D>? {
        // Connect horizontal text strokes to measure dominant page angle
        val horizKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(19.0, 3.0))
        val textBlocks = Mat()
        return try {
            Imgproc.dilate(edges, textBlocks, horizKernel)
            val contours = ArrayList<MatOfPoint>()
            val hierarchy = Mat()
            Imgproc.findContours(textBlocks, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            hierarchy.release()

            val angles = mutableListOf<Double>()
            for (c in contours) {
                val area = Imgproc.contourArea(c)
                if (area < (w * h * 0.002)) continue
                val c2f = MatOfPoint2f(*c.toArray())
                val rr = Imgproc.minAreaRect(c2f)
                c2f.release()
                var angle = rr.angle
                if (rr.size.width < rr.size.height) {
                    angle += 90.0
                }
                if (angle > 45.0) angle -= 90.0
                if (angle < -45.0) angle += 90.0
                if (abs(angle) in 1.8..24.0) {
                    angles.add(angle)
                }
            }
            contours.forEach { it.release() }

            if (angles.size < 3) return null
            angles.sort()
            val medianAngleDeg = angles[angles.size / 2]
            val rad = Math.toRadians(medianAngleDeg)
            val cx = 0.5f
            val cy = 0.5f
            val hw = 0.46f
            val hh = 0.46f
            val cosA = kotlin.math.cos(rad).toFloat()
            val sinA = kotlin.math.sin(rad).toFloat()

            fun rot(dx: Float, dy: Float): Point2D {
                val rx = (cx + dx * cosA - dy * sinA).coerceIn(0.01f, 0.99f)
                val ry = (cy + dx * sinA + dy * cosA).coerceIn(0.01f, 0.99f)
                return Point2D(rx, ry)
            }

            listOf(
                rot(-hw, -hh),
                rot(hw, -hh),
                rot(hw, hh),
                rot(-hw, hh)
            )
        } finally {
            horizKernel.release()
            textBlocks.release()
        }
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
                EnhanceFilter.NO_SHADOW -> applyShadowRemoval(bgr, contrastGain = 1.15, sharpen = autoSharpen)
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

    private fun applyShadowRemoval(bgr: Mat, contrastGain: Double, sharpen: Boolean): Mat {
        val channels = ArrayList<Mat>()
        Core.split(bgr, channels)
        val normChannels = ArrayList<Mat>(3)

        for (ch in channels) {
            val bg = estimateLocalBackground(ch)
            val divided = Mat()
            Core.divide(ch, bg, divided, 255.0)
            bg.release()

            val contrasted = Mat()
            // Gentle contrast around bright white paper
            divided.convertTo(contrasted, -1, contrastGain, -255.0 * (contrastGain - 1.0) * 0.88)
            divided.release()
            normChannels.add(contrasted)
        }
        channels.forEach { it.release() }

        val merged = Mat()
        Core.merge(normChannels, merged)
        normChannels.forEach { it.release() }

        return if (sharpen) {
            val sharpened = applyUnsharpMask(merged, amount = 0.55)
            merged.release()
            sharpened
        } else {
            merged
        }
    }

    private fun applyMagicScan(bgr: Mat, proMode: Boolean, sharpen: Boolean): Mat {
        // 1. Remove uneven paper shadows and warm yellow cast per channel
        val clean = applyShadowRemoval(
            bgr = bgr,
            contrastGain = if (proMode) 1.38 else 1.24,
            sharpen = false
        )

        // 2. Boost text clarity & ink contrast in Lab luminance channel using CLAHE + white-paper pull
        val lab = Mat()
        val labChannels = ArrayList<Mat>()
        Imgproc.cvtColor(clean, lab, Imgproc.COLOR_BGR2Lab)
        clean.release()
        Core.split(lab, labChannels)

        val lChan = labChannels[0]
        val clahe = Imgproc.createCLAHE(if (proMode) 2.4 else 1.8, Size(8.0, 8.0))
        val lClahe = Mat()
        clahe.apply(lChan, lClahe)
        lChan.release()

        // Pull background whites cleanly towards 255 while keeping dark text deep black
        val lStretched = Mat()
        val alpha = if (proMode) 1.28 else 1.18
        val beta = if (proMode) -28.0 else -18.0
        lClahe.convertTo(lStretched, -1, alpha, beta)
        lClahe.release()

        labChannels[0] = lStretched
        Core.merge(labChannels, lab)
        labChannels.forEach { it.release() }

        val enhancedBgr = Mat()
        Imgproc.cvtColor(lab, enhancedBgr, Imgproc.COLOR_Lab2BGR)
        lab.release()

        if (!sharpen) return enhancedBgr

        val sharpened = applyUnsharpMask(
            enhancedBgr,
            amount = if (proMode) 0.78 else 0.62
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

        val sharpened = applyUnsharpMask(norm, amount = 0.6)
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
            12.0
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
        norm.convertTo(contrasted, -1, 1.25, -24.0)
        norm.release()

        val finalGray = if (sharpen) {
            val s = applyUnsharpMask(contrasted, amount = 0.6)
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

    private fun applyUnsharpMask(src: Mat, amount: Double): Mat {
        val blurred = Mat()
        val sharpened = Mat()
        Imgproc.GaussianBlur(src, blurred, Size(0.0, 0.0), 1.35)
        Core.addWeighted(src, 1.0 + amount, blurred, -amount, 0.0, sharpened)
        blurred.release()
        return sharpened
    }

    private fun enhanceDocumentFallback(bitmap: Bitmap, filter: EnhanceFilter): Bitmap {
        if (filter == EnhanceFilter.ORIGINAL) return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cm = when (filter) {
            EnhanceFilter.GRAYSCALE, EnhanceFilter.BW_SHARP -> ColorMatrix().apply {
                setSaturation(0f)
                postConcat(contrastColorMatrix(1.45f, -35f))
            }
            else -> contrastColorMatrix(1.28f, -20f)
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
        Point2D(0.03f, 0.03f),
        Point2D(0.97f, 0.03f),
        Point2D(0.97f, 0.97f),
        Point2D(0.03f, 0.97f)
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

    private fun isValidDocumentQuad(pts: List<Point2D>): Boolean {
        val ordered = orderNormalizedQuad(pts)
        val topW = hypot(ordered[1].x - ordered[0].x, ordered[1].y - ordered[0].y)
        val bottomW = hypot(ordered[2].x - ordered[3].x, ordered[2].y - ordered[3].y)
        val leftH = hypot(ordered[3].x - ordered[0].x, ordered[3].y - ordered[0].y)
        val rightH = hypot(ordered[2].x - ordered[1].x, ordered[2].y - ordered[1].y)
        if (min(topW, bottomW) < 0.22f || min(leftH, rightH) < 0.22f) return false
        val widthRatio = max(topW, bottomW) / max(0.01f, min(topW, bottomW))
        val heightRatio = max(leftH, rightH) / max(0.01f, min(leftH, rightH))
        return widthRatio < 2.4f && heightRatio < 2.4f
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
