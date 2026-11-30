package com.msj.statusconverter.converter

/**
 * Output resolution presets for WhatsApp status videos (9:16 portrait).
 *
 * Every mode renders a true full-resolution frame (smaller inputs are
 * upscaled), so WhatsApp always sees an HD-resolution file.
 */
enum class ResolutionPreset(
    val label: String,
    val badge: String,
    val shortLabel: String,
    val width: Int,
    val height: Int,
    val bestBitrate: Int,
    val whatsappHdBitrate: Int,
    val lowSizeBitrate: Int,
) {
    FHD_1080(
        label = "1080 × 1920",
        badge = "SUPER HD",
        shortLabel = "1080p",
        width = 1080,
        height = 1920,
        bestBitrate = 16_000_000,
        whatsappHdBitrate = 5_000_000,
        lowSizeBitrate = 2_800_000,
    ),
    HD_720(
        label = "720 × 1280",
        badge = "HD",
        shortLabel = "720p",
        width = 720,
        height = 1280,
        bestBitrate = 8_000_000,
        whatsappHdBitrate = 3_000_000,
        lowSizeBitrate = 1_400_000,
    );

    val description: String
        get() = when (this) {
            FHD_1080 -> "16 · 5 · 2.8 Mbps"
            HD_720 -> "8 · 3 · 1.4 Mbps"
        }

    fun bitrateFor(quality: QualityMode): Int = when (quality) {
        QualityMode.BEST -> bestBitrate
        QualityMode.WHATSAPP_HD -> whatsappHdBitrate
        QualityMode.LOW_SIZE -> lowSizeBitrate
    }
}

/**
 * Quality tier applied to the selected resolution.
 *
 * [BEST] — maximum bitrate, archival grade.
 * [WHATSAPP_HD] — bitrate tuned into the band where WhatsApp's transcoder
 * keeps the full HD resolution instead of downscaling: 1080p stays 1080p,
 * 720p stays 720p, with 1s keyframes. This is the "upload in HD" mode.
 * [LOW_SIZE] — same HD resolution at a fraction of the bitrate with wider
 * keyframe spacing: super small file, still sharp on a phone screen.
 */
enum class QualityMode(
    val label: String,
    val caption: String,
    val audioBitrate: Int,
) {
    BEST("Best Quality", "Maximum bitrate", 192_000),
    WHATSAPP_HD("WhatsApp HD", "Keeps HD on upload", 128_000),
    LOW_SIZE("Low Size", "Tiny file · HD look", 96_000);
}

/** How the source video is mapped into the 9:16 output frame. */
enum class FitMode(val label: String, val caption: String) {
    CROP("Crop Fill", "Zooms in to fill the entire frame"),
    FIT("Fit + Bars", "Full video with black bars"),
    BLUR("Fit + Blur", "Full video, blurred background");
}
