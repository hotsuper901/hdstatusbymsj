package com.msj.statusconverter.converter

import android.content.Context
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
 * Wraps the media3 [Transformer] for 9:16 WhatsApp status conversion and
 * post-conversion compression. All callbacks arrive on the main thread.
 *
 * Encoder settings are deliberately conservative: bitrate target, 1s
 * keyframes, default (VBR) bitrate mode, default B-frame behavior. Forcing
 * CBR or max-B-frames is a well-known trigger for MediaCodec configuration
 * exceptions on picky device encoders. If an export still fails, it is
 * retried once with fully stripped settings (bitrate only).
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
     * [qualityMode], applying [fitMode]. Output lands in a cache file.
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
        val settings = VideoEncoderSettings.Builder()
            .setBitrate(preset.bitrateFor(qualityMode))
            .setiFrameIntervalSeconds(1f)
            .build()

        runExport(
            inputUri = inputUri,
            width = preset.width,
            height = preset.height,
            videoSettings = settings,
            audioBitrate = qualityMode.audioBitrate,
            fitMode = fitMode,
            allowFallbackRetry = true,
            onProgress = onProgress,
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    /**
     * Re-encodes an already-converted 9:16 file at an aggressive compression
     * bitrate — the post-conversion "make it smaller" pass. Resolution and
     * framing are preserved; only the bitrate is squeezed.
     */
    fun compress(
        inputUri: Uri,
        preset: ResolutionPreset,
        compression: CompressionPreset,
        onProgress: (Int) -> Unit,
        onSuccess: (File) -> Unit,
        onError: (String) -> Unit,
    ) {
        val settings = VideoEncoderSettings.Builder()
            .setBitrate(compression.bitrateFor(preset))
            .setiFrameIntervalSeconds(1f)
            .build()

        runExport(
            inputUri = inputUri,
            width = preset.width,
            height = preset.height,
            videoSettings = settings,
            audioBitrate = 96_000,
            fitMode = FitMode.CROP,
            allowFallbackRetry = true,
            onProgress = onProgress,
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    private fun runExport(
        inputUri: Uri,
        width: Int,
        height: Int,
        videoSettings: VideoEncoderSettings,
        audioBitrate: Int,
        fitMode: FitMode,
        allowFallbackRetry: Boolean,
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
            FrameMapEffect(width, height, fitMode),
        )

        val editedMediaItem = EditedMediaItem.Builder(MediaItem.fromUri(inputUri))
            .setFrameRate(30)
            .setEffects(Effects(/* audioProcessors= */ listOf(), videoEffects))
            .build()

        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setEnableFallback(true)
            .setRequestedVideoEncoderSettings(videoSettings)
            .setRequestedAudioEncoderSettings(
                AudioEncoderSettings.Builder()
                    .setBitrate(audioBitrate)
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
                    val message = exportException.message ?: "Export failed"
                    val isCodecIssue = message.contains(
                        "codec", ignoreCase = true,
                    ) || message.contains("encoder", ignoreCase = true)
                    if (allowFallbackRetry && isCodecIssue) {
                        // Retry once with the most conservative encoder settings
                        // any device accepts: plain VBR, default keyframes,
                        // default B-frames, same bitrate.
                        val strippedSettings = VideoEncoderSettings.Builder()
                            .setBitrate(videoSettings.bitrate)
                            .build()
                        onProgress(0)
                        runExport(
                            inputUri = inputUri,
                            width = width,
                            height = height,
                            videoSettings = strippedSettings,
                            audioBitrate = audioBitrate,
                            fitMode = fitMode,
                            allowFallbackRetry = false,
                            onProgress = onProgress,
                            onSuccess = onSuccess,
                            onError = onError,
                        )
                    } else {
                        onError(message)
                    }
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
            onError(e.message ?: "Failed to start export")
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
