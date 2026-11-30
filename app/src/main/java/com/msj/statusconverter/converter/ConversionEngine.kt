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
 * Wraps the media3 [Transformer] for 9:16 WhatsApp status conversion and
 * post-conversion compression. All callbacks arrive on the main thread.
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
        val settingsBuilder = VideoEncoderSettings.Builder()
            .setBitrate(preset.bitrateFor(qualityMode))
        when (qualityMode) {
            // Upload-tuned: 1s keyframes, constant bitrate and no B-frames.
            // B-frame-heavy streams are the classic trigger for WhatsApp's
            // transcoder to re-encode aggressively and wash the video out;
            // a clean CBR stream survives with its sharpness intact.
            QualityMode.WHATSAPP_HD -> {
                settingsBuilder.setiFrameIntervalSeconds(1f)
                settingsBuilder.setBitrateMode(
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR,
                )
                settingsBuilder.setMaxBFrames(0)
            }
            // CBR + wider keyframe spacing + no B-frames: the file size is
            // deterministic and stays small, while the HD frame keeps looking
            // sharp through WhatsApp's re-encode.
            QualityMode.LOW_SIZE -> {
                settingsBuilder.setiFrameIntervalSeconds(2f)
                settingsBuilder.setBitrateMode(
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR,
                )
                settingsBuilder.setMaxBFrames(0)
            }
            QualityMode.BEST -> Unit
        }

        runExport(
            inputUri = inputUri,
            width = preset.width,
            height = preset.height,
            videoSettings = settingsBuilder.build(),
            audioBitrate = qualityMode.audioBitrate,
            fitMode = fitMode,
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
        val videoBitrate = if (preset.width >= 1080) compression.bitrate1080 else compression.bitrate720
        val settings = VideoEncoderSettings.Builder()
            .setBitrate(videoBitrate)
            .setiFrameIntervalSeconds(2f)
            .setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
            .setMaxBFrames(0)
            .build()

        runExport(
            inputUri = inputUri,
            width = preset.width,
            height = preset.height,
            videoSettings = settings,
            audioBitrate = 64_000,
            fitMode = FitMode.CROP,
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
                    onError(exportException.message ?: "Export failed")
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
