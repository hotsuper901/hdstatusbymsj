package com.msj.statusconverter.converter

/**
 * Output resolution presets for WhatsApp status videos (9:16 portrait).
 * Each preset carries two bitrate tiers: max quality and low-size
 * (same HD resolution, much smaller file — the PureStatus approach).
 */
enum class ResolutionPreset(
    val label: String,
    val badge: String,
    val shortLabel: String,
    val width: Int,
    val height: Int,
    val bestBitrate: Int,
    val lowSizeBitrate: Int,
) {
    FHD_1080(
        label = "1080 × 1920",
        badge = "SUPER HD",
        shortLabel = "1080p",
        width = 1080,
        height = 1920,
        bestBitrate = 16_000_000,
        lowSizeBitrate = 2_800_000,
    ),
    HD_720(
        label = "720 × 1280",
        badge = "HD",
        shortLabel = "720p",
        width = 720,
        height = 1280,
        bestBitrate = 8_000_000,
        lowSizeBitrate = 1_400_000,
    );

    val description: String
        get() = when (this) {
            FHD_1080 -> "16 Mbps best · 2.8 Mbps low"
            HD_720 -> "8 Mbps best · 1.4 Mbps low"
        }

    fun bitrateFor(quality: QualityMode): Int =
        if (quality == QualityMode.LOW_SIZE) lowSizeBitrate else bestBitrate
}

/**
 * Quality tier applied to the selected resolution.
 *
 * [BEST] pushes maximum bitrate for archival-grade output.
 * [LOW_SIZE] keeps the exact same HD resolution but encodes at a fraction of
 * the bitrate with wider keyframe spacing — files end up super small while
 * still looking sharp on a phone screen, ideal for WhatsApp status.
 */
enum class QualityMode(val label: String, val caption: String) {
    BEST("Best Quality", "Max bitrate"),
    LOW_SIZE("Low Size", "Tiny file · HD look");

    val audioBitrate: Int
        get() = if (this == LOW_SIZE) 96_000 else 192_000
}

/** How the source video is mapped into the 9:16 output frame. */
enum class FitMode(val label: String, val caption: String) {
    CROP("Crop Fill", "Zooms in to fill the entire frame"),
    FIT("Fit + Bars", "Full video with black bars"),
    BLUR("Fit + Blur", "Full video, blurred background");
}
