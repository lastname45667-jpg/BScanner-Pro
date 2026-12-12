package com.example.data.model

enum class EnhanceFilter(val label: String, val badge: String) {
    MAGIC_COLOR("Magic Color", "Auto"),
    MAGIC_PRO("Magic Pro", "Crisp"),
    NO_SHADOW("No Shadow", "Clean"),
    BW_SHARP("B&W Sharp", "Ink"),
    GRAYSCALE("Grayscale", "Mono"),
    ORIGINAL("Original", "Raw")
}

data class Point2D(
    val x: Float,
    val y: Float
)

data class ScannedPage(
    val id: String,
    val originalPath: String,
    val enhancedPath: String,
    val previewThumbPath: String,
    val quad: List<Point2D>,
    val filter: EnhanceFilter,
    val rotationDegrees: Int = 0,
    val autoStraightened: Boolean = true,
    val autoSharpened: Boolean = true
)

data class ScannerSettingsState(
    val autoCropStraighten: Boolean = true,
    val autoEnhanceClarity: Boolean = true,
    val autoSharpenText: Boolean = true,
    val defaultFilter: EnhanceFilter = EnhanceFilter.MAGIC_COLOR,
    val highQualityPdf: Boolean = true
)
