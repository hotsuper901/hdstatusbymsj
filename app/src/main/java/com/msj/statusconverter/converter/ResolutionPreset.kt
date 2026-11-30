package com.msj.statusconverter.converter

/**
 * Output resolution presets for WhatsApp status videos (9:16 portrait).
 * Bitrates are the encoder targets requested via [VideoEncoderSettings].
 */
enum class ResolutionPreset(
    val label: String,
    val badge: String,
    val width: Int,
    val height: Int,
    val videoBitrate: Int,
) {
    FHD_1080("1080 × 1920", "SUPER HD", 1080, 1920, 16_000_000),
    HD_720("720 × 1280", "HD", 720, 1280, 8_000_000);

    val description: String
        get() = when (this) {
            FHD_1080 -> "Full HD status · ~16 Mbps"
            HD_720 -> "HD status · ~8 Mbps"
        }
}

/** How the source video is mapped into the 9:16 output frame. */
enum class FitMode(val label: String, val caption: String) {
    CROP("Crop Fill", "Zooms in to fill the entire frame"),
    FIT("Fit + Bars", "Full video with black bars"),
    BLUR("Fit + Blur", "Full video, blurred background");
}
