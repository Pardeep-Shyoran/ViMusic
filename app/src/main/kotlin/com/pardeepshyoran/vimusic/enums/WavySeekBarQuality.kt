package com.pardeepshyoran.vimusic.enums

enum class WavySeekBarQuality(
    val quality: Float,
    val displayName: String
) {
    Poor(quality = 50f, displayName = "Poor"),
    Low(quality = 25f, displayName = "Low"),
    Medium(quality = 15f, displayName = "Medium"),
    High(quality = 5f, displayName = "High"),
    Great(quality = 1f, displayName = "Great"),
    Subpixel(quality = 0.5f, displayName = "Subpixel")
}
