package com.msj.statusconverter.util

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Result of saving a converted video.
 *
 * [Gallery] — saved to public Downloads (gallery-visible).
 * [AppStorage] — saved to the app's Movies folder (always succeeds, no
 * permissions needed, scanned into the gallery).
 * [Failed] — nothing could be saved; [reason] carries the underlying cause.
 */
sealed interface SaveResult {
    data class Gallery(val uri: Uri) : SaveResult
    data class AppStorage(val file: File) : SaveResult
    data class Failed(val reason: String) : SaveResult

    val label: String
        get() = when (this) {
            is Gallery -> "Downloads · MSJ Status Converter"
            is AppStorage -> "App folder · MSJ Status Converter"
            is Failed -> "Not saved"
        }
}

/** Saves converted videos into shared storage and exposes share intents. */
object OutputStore {

    private const val OUTPUT_DIR_NAME = "MSJ Status Converter"

    /**
     * Saves [sourceFile] with a fallback ladder:
     *  1. MediaStore → Downloads/MSJ Status Converter (gallery-visible).
     *  2. App-specific external Movies folder — always writable, no permissions,
     *     and media-scanned so it still shows in the gallery.
     *
     * Call from a background thread. On API 26-28 the gallery insert needs
     * WRITE_EXTERNAL_STORAGE; the fallback works without it.
     */
    fun saveConvertedVideo(context: Context, sourceFile: File): SaveResult {
        val galleryUri = try {
            insertIntoGallery(context, sourceFile)
        } catch (_: Exception) {
            null
        }
        if (galleryUri != null) return SaveResult.Gallery(galleryUri)

        val appDir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
            OUTPUT_DIR_NAME,
        )
        if (!appDir.exists()) appDir.mkdirs()
        val target = File(appDir, buildDisplayName())
        return try {
            sourceFile.copyTo(target, overwrite = true)
            MediaScannerConnection.scanFile(
                context,
                arrayOf(target.absolutePath),
                arrayOf("video/mp4"),
                null,
            )
            SaveResult.AppStorage(target)
        } catch (e: Exception) {
            SaveResult.Failed(e.message ?: "Could not save output")
        }
    }

    private fun insertIntoGallery(context: Context, sourceFile: File): Uri? {
        val displayName = buildDisplayName()
        val resolver = context.contentResolver
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pending = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/" + OUTPUT_DIR_NAME,
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = insertIntoVideoCollection(resolver, pending) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { output ->
                    sourceFile.inputStream().use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("Output stream unavailable")
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            val downloadsDir =
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val target = File(downloadsDir, displayName)
            sourceFile.copyTo(target, overwrite = true)
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.DATA, target.absolutePath)
            }
            resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        }
    }

    /**
     * Tries the primary-volume collection first, then the generic external
     * collection — some OEM builds reject inserts on one but not the other.
     */
    private fun insertIntoVideoCollection(
        resolver: ContentResolver,
        values: ContentValues,
    ): Uri? {
        val primaryUri = try {
            resolver.insert(
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                values,
            )
        } catch (_: Exception) {
            null
        }
        if (primaryUri != null) return primaryUri
        return try {
            resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        } catch (_: Exception) {
            null
        }
    }

    private fun buildDisplayName(): String {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "MSJ_Status_$timestamp.mp4"
    }

    // ---- Sharing ----

    /** Opens a share sheet (WhatsApp, Telegram, Drive, ...) for [result]. */
    fun shareVideo(context: Context, result: SaveResult) {
        when (result) {
            is SaveResult.Gallery -> shareUri(context, result.uri, targetPackage = null)
            is SaveResult.AppStorage -> shareUri(context, uriForFile(context, result.file), targetPackage = null)
            is SaveResult.Failed -> Unit
        }
    }

    /** Shares directly into WhatsApp; falls back to the general share sheet. */
    fun shareToWhatsApp(context: Context, result: SaveResult) {
        when (result) {
            is SaveResult.Gallery -> shareUri(context, result.uri, targetPackage = "com.whatsapp")
            is SaveResult.AppStorage -> shareUri(
                context,
                uriForFile(context, result.file),
                targetPackage = "com.whatsapp",
            )
            is SaveResult.Failed -> Unit
        }
    }

    private fun uriForFile(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

    private fun shareUri(context: Context, uri: Uri, targetPackage: String?) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (targetPackage != null) `package` = targetPackage
        }
        runCatching {
            context.startActivity(
                if (targetPackage == null) {
                    Intent.createChooser(intent, "Share video")
                } else {
                    intent
                },
            )
        }.onFailure {
            if (targetPackage != null) shareUri(context, uri, targetPackage = null)
        }
    }
}
