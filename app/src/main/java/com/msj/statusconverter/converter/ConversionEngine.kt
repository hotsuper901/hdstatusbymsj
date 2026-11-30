package com.msj.statusconverter.converter

import android.content.Context
import android.media.MediaCodecInfo
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File

/**
 * Wraps the media3 [Transformer] for 9:16 WhatsApp status conversion.
 *
 * All callbacks are delivered on the main thread. The Transformer itself must be
 * accessed from a single thread — here, always the main thread.
 */
class ConversionEngine(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null
    private var progressRunnable: Runnable? = null

    @Volatile
    private var running = false

    fun isRunning(): Boolean = running

    /**
     * Converts [inputUri] to a 9:16 H.264/AAC MP4 at [preset] resolution and
     * [qualityMode], applying [fitMode]. The result is written to a file in
     * the app cache.
     */
    fun convert(
        inputUri: Uri,
        preset: ResolutionPreset,
        qualityMode: QualityMode,
        fitMode: FitMode,
        onProgress: (Int) -> Unit,
        onSuccess: (File) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (running) return
        running = true

        val outputFile = File(context.cacheDir, "msj_status_${System.currentTimeMillis()}.mp4")
        if (outputFile.exists()) outputFile.delete()

        // Single GL effect for every fit mode. FrameMapEffect never reports
        // itself as a no-op, so the pipeline always re-encodes and the
        // requested bitrate actually takes effect (media3 would otherwise
        // transmux already-9:16 inputs and skip all encoder settings).
        val videoEffects: List<Effect> = listOf(
            FrameMapEffect(preset.width, preset.height, fitMode),
        )

        val editedMediaItem = EditedMediaItem.Builder(MediaItem.fromUri(inputUri))
            .setFrameRate(30)
            .setEffects(Effects(/* audioProcessors= */ listOf(), videoEffects))
            .build()

        val videoSettingsBuilder = VideoEncoderSettings.Builder()
            .setBitrate(preset.bitrateFor(qualityMode))
        when (qualityMode) {
            // Upload-tuned: 1s keyframes, constant bitrate and no B-frames.
            // B-frame-heavy streams are the classic trigger for WhatsApp's
            // transcoder to re-encode aggressively and wash the video out;
            // a clean CBR stream survives with its sharpness intact.
            QualityMode.WHATSAPP_HD -> {
                videoSettingsBuilder.setiFrameIntervalSeconds(1f)
                videoSettingsBuilder.setBitrateMode(
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR,
                )
                videoSettingsBuilder.setMaxBFrames(0)
            }
            // CBR + wider keyframe spacing + no B-frames: the file size is
            // deterministic and stays small, while the HD frame keeps looking
            // sharp through WhatsApp's re-encode.
            QualityMode.LOW_SIZE -> {
                videoSettingsBuilder.setiFrameIntervalSeconds(2f)
                videoSettingsBuilder.setBitrateMode(
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR,
                )
                videoSettingsBuilder.setMaxBFrames(0)
            }
            QualityMode.BEST -> Unit
        }

        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(videoSettingsBuilder.build())
            .setRequestedAudioEncoderSettings(
                AudioEncoderSettings.Builder()
                    .setBitrate(qualityMode.audioBitrate)
                    .build(),
            )
            .build()

        val newTransformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    stopProgressPolling()
                    running = false
                    onSuccess(outputFile)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    stopProgressPolling()
                    running = false
                    onError(exportException.message ?: "Conversion failed")
                }
            })
            .build()

        transformer = newTransformer

        val progressHolder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                val current = transformer ?: return
                val state = try {
                    current.getProgress(progressHolder)
                } catch (_: Exception) {
                    return
                }
                if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                    onProgress(progressHolder.progress)
                    mainHandler.postDelayed(this, PROGRESS_POLL_INTERVAL_MS)
                }
            }
        }
        progressRunnable = runnable

        try {
            newTransformer.start(editedMediaItem, outputFile.absolutePath)
            onProgress(0)
            mainHandler.post(runnable)
        } catch (e: Exception) {
            running = false
            onError(e.message ?: "Failed to start conversion")
        }
    }

    /** Cancels the in-flight export. Safe to call from the main thread. */
    fun cancel() {
        if (!running) return
        stopProgressPolling()
        try {
            transformer?.cancel()
        } catch (_: Exception) {
            // Ignore — teardown is best-effort.
        }
        transformer = null
        running = false
    }

    private fun stopProgressPolling() {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
    }

    private companion object {
        const val PROGRESS_POLL_INTERVAL_MS = 300L
    }
}
