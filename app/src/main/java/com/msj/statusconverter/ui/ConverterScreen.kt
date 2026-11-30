package com.msj.statusconverter.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.msj.statusconverter.converter.CompressionPreset
import com.msj.statusconverter.converter.ConversionEngine
import com.msj.statusconverter.converter.FitMode
import com.msj.statusconverter.converter.QualityMode
import com.msj.statusconverter.converter.ResolutionPreset
import com.msj.statusconverter.ui.theme.MintAccent
import com.msj.statusconverter.ui.theme.TealDark
import com.msj.statusconverter.ui.theme.WhatsAppGreen
import com.msj.statusconverter.util.OutputStore
import com.msj.statusconverter.util.SaveResult
import com.msj.statusconverter.util.VideoMeta
import com.msj.statusconverter.util.VideoUtils
import java.io.File
import java.util.Locale

/** UI state of a single conversion job. */
sealed interface ConversionState {
    data object Idle : ConversionState
    data class Running(val progress: Int) : ConversionState
    data class Done(val saved: SaveResult, val sizeMb: Float, val durationMs: Long) : ConversionState
    data class Failed(val message: String) : ConversionState
}

private val ScreenGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFF070D18),
        Color(0xFF0B1220),
        Color(0xFF0A1B22),
        Color(0xFF070D18),
    ),
)

private val AccentGradient = Brush.horizontalGradient(
    colors = listOf(WhatsAppGreen, Color(0xFF128C7E)),
)

private val Hairline = Color.White.copy(alpha = 0.06f)

@Composable
fun ConverterScreen() {
    val context = LocalContext.current
    val engine = remember { ConversionEngine(context.applicationContext) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    DisposableEffect(Unit) {
        onDispose { engine.cancel() }
    }

    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var videoMeta by remember { mutableStateOf<VideoMeta?>(null) }
    var selectedPreset by remember { mutableStateOf(ResolutionPreset.FHD_1080) }
    var selectedQuality by remember { mutableStateOf(QualityMode.BEST) }
    var selectedFit by remember { mutableStateOf(FitMode.BLUR) }
    var conversionState by remember { mutableStateOf<ConversionState>(ConversionState.Idle) }
    var lastOutputFile by remember { mutableStateOf<File?>(null) }
    var lastDurationMs by remember { mutableStateOf(0L) }
    var runningTitle by remember { mutableStateOf("Converting") }
    var runningSpec by remember { mutableStateOf("") }
    var pendingConvert by remember { mutableStateOf(false) }

    fun saveOutput(file: File) {
        conversionState = ConversionState.Running(100)
        Thread {
            val sizeMb = file.length() / (1024f * 1024f)
            val saved = OutputStore.saveConvertedVideo(context.applicationContext, file)
            if (saved !is SaveResult.Failed) file.delete()
            mainHandler.post {
                conversionState = if (saved is SaveResult.Failed) {
                    ConversionState.Failed("Save failed: ${saved.reason}")
                } else {
                    ConversionState.Done(saved, sizeMb, lastDurationMs)
                }
            }
        }.start()
    }

    fun startConversion() {
        val uri = pickedUri ?: return
        lastDurationMs = videoMeta?.durationMs ?: 0L
        runningTitle = "Converting"
        runningSpec = "Output: ${selectedPreset.width} × ${selectedPreset.height} · " +
            "${selectedPreset.badge} · ${selectedQuality.label} · ${selectedFit.label}"
        conversionState = ConversionState.Running(0)
        engine.convert(
            inputUri = uri,
            preset = selectedPreset,
            qualityMode = selectedQuality,
            fitMode = selectedFit,
            onProgress = { progress -> conversionState = ConversionState.Running(progress) },
            onSuccess = { file ->
                lastOutputFile = file
                saveOutput(file)
            },
            onError = { message ->
                conversionState = ConversionState.Failed(message)
            },
        )
    }

    fun startCompression(compression: CompressionPreset, source: SaveResult) {
        val inputUri = when (source) {
            is SaveResult.Gallery -> source.uri
            is SaveResult.AppStorage -> Uri.fromFile(source.file)
            is SaveResult.Failed -> {
                conversionState = ConversionState.Failed("Nothing to compress — convert a video first")
                return
            }
        }
        val estMb = compression.bitrateFor(selectedPreset) * (lastDurationMs / 1000f) / 8f / 1_000_000f
        runningTitle = "Compressing"
        runningSpec = "${compression.label} · ≈ ${String.format(Locale.US, "%.1f", estMb)} MB"
        conversionState = ConversionState.Running(0)
        engine.compress(
            inputUri = inputUri,
            preset = selectedPreset,
            compression = compression,
            onProgress = { progress -> conversionState = ConversionState.Running(progress) },
            onSuccess = { file ->
                lastOutputFile = file
                saveOutput(file)
            },
            onError = { message ->
                conversionState = ConversionState.Failed(message)
            },
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        pendingConvert = false
        if (granted) startConversion()
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            pickedUri = uri
            videoMeta = VideoUtils.readVideoMeta(context, uri)
            lastOutputFile = null
            conversionState = ConversionState.Idle
        }
    }

    fun pickVideo() {
        pickVideoLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
        )
    }

    fun onConvertClicked() {
        if (
            Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pendingConvert = true
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            startConversion()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenGradient),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Header()

            Spacer(Modifier.height(28.dp))
            SectionHeader(step = "1", title = "VIDEO")
            VideoCard(
                picked = pickedUri != null,
                meta = videoMeta,
                onPick = ::pickVideo,
            )

            HairlineDivider()

            SectionHeader(step = "2", title = "RESOLUTION")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ResolutionPreset.entries.forEach { preset ->
                    PresetCard(
                        preset = preset,
                        selected = preset == selectedPreset,
                        onClick = { selectedPreset = preset },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            QualitySelector(
                selected = selectedQuality,
                preset = selectedPreset,
                videoMeta = videoMeta,
                onSelect = { selectedQuality = it },
            )

            HairlineDivider()

            SectionHeader(step = "3", title = "LAYOUT")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FitMode.entries.forEach { fitMode ->
                    FitModeCard(
                        fitMode = fitMode,
                        selected = fitMode == selectedFit,
                        onClick = { selectedFit = fitMode },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(30.dp))

            when (val state = conversionState) {
                is ConversionState.Running -> RunningPanel(
                    progress = state.progress,
                    title = runningTitle,
                    spec = runningSpec,
                    onCancel = {
                        engine.cancel()
                        conversionState = ConversionState.Idle
                    },
                )

                is ConversionState.Done -> DonePanel(
                    saved = state.saved,
                    sizeMb = state.sizeMb,
                    durationMs = state.durationMs,
                    preset = selectedPreset,
                    onCompress = { compression -> startCompression(compression, state.saved) },
                    onWhatsApp = { OutputStore.shareToWhatsApp(context, state.saved) },
                    onShare = { OutputStore.shareVideo(context, state.saved) },
                    onConvertAnother = {
                        lastOutputFile = null
                        conversionState = ConversionState.Idle
                    },
                )

                is ConversionState.Failed -> FailedPanel(
                    message = state.message,
                    onRetry = {
                        val file = lastOutputFile
                        if (file != null && file.exists()) {
                            saveOutput(file)
                        } else {
                            startConversion()
                        }
                    },
                )

                ConversionState.Idle -> {
                    ConvertButton(
                        label = "Convert ${selectedPreset.shortLabel} · ${selectedQuality.label}",
                        enabled = pickedUri != null,
                        onClick = ::onConvertClicked,
                    )
                    if (pickedUri == null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Pick a video first — it will be converted to 9:16 for WhatsApp status.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Spacer(Modifier.height(30.dp))
            Footer()
        }
    }
}

// ---------------------------------------------------------------- header

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "M.S.J",
                fontSize = 13.sp,
                letterSpacing = 6.sp,
                fontWeight = FontWeight.Bold,
                color = WhatsAppGreen,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Status Converter",
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFFEAF3EE),
                style = MaterialTheme.typography.headlineLarge.copy(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFFEAF3EE), MintAccent),
                    ),
                ),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("9:16")
                Pill("WhatsApp Status")
                Pill("Super HD")
            }
        }
        Spacer(Modifier.width(16.dp))
        StatusMark()
    }
}

@Composable
private fun Pill(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Hairline,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatusMark() {
    Box(
        modifier = Modifier
            .size(width = 54.dp, height = 76.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    listOf(WhatsAppGreen, TealDark),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun SectionHeader(step: String, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = CircleShape,
            color = WhatsAppGreen.copy(alpha = 0.14f),
        ) {
            Text(
                text = step,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = WhatsAppGreen,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            fontSize = 12.sp,
            letterSpacing = 2.5.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun HairlineDivider() {
    Spacer(Modifier.height(24.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Hairline),
    )
    Spacer(Modifier.height(24.dp))
}

// ---------------------------------------------------------------- video

@Composable
private fun VideoCard(
    picked: Boolean,
    meta: VideoMeta?,
    onPick: () -> Unit,
) {
    if (!picked) {
        OutlinedCard(
            onClick = onPick,
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.outlinedCardColors(
                containerColor = Color.White.copy(alpha = 0.03f),
            ),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(WhatsAppGreen.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        tint = WhatsAppGreen,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Choose a video",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Any format · converted to 9:16 MP4",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White.copy(alpha = 0.03f),
        ),
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth()) {
                val thumbnail = meta?.thumbnail
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .background(Color(0xFF101828)),
                    )
                }
                // Bottom scrim
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.72f),
                                ),
                            ),
                        ),
                )
                // Orientation chip
                Surface(
                    modifier = Modifier
                        .padding(10.dp)
                        .align(Alignment.TopStart),
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.45f),
                ) {
                    Text(
                        text = if (meta?.isPortrait == true) "PORTRAIT" else "LANDSCAPE",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        fontSize = 10.sp,
                        letterSpacing = 1.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
                // Change button
                Surface(
                    modifier = Modifier
                        .padding(8.dp)
                        .align(Alignment.TopEnd),
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                ) {
                    IconButton(onClick = onPick) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Change video",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                // Duration chip
                Surface(
                    modifier = Modifier
                        .padding(12.dp)
                        .align(Alignment.BottomStart),
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.55f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = WhatsAppGreen,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = meta?.durationLabel() ?: "0:00",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = meta?.displayName ?: "video",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (meta != null) {
                            "${meta.durationLabel()} · ${meta.resolutionLabel}"
                        } else {
                            ""
                        },
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "Tap to change",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = WhatsAppGreen,
                )
            }
        }
    }
}

// ------------------------------------------------------------- presets

@Composable
private fun PresetCard(
    preset: ResolutionPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) WhatsAppGreen else MaterialTheme.colorScheme.outline,
        label = "presetBorder",
    )
    val container by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
        } else {
            Color.White.copy(alpha = 0.03f)
        },
        label = "presetContainer",
    )
    Card(
        onClick = onClick,
        modifier = modifier.border(
            width = if (selected) 2.dp else 1.dp,
            color = borderColor,
            shape = RoundedCornerShape(18.dp),
        ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = WhatsAppGreen.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = preset.badge,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        fontSize = 10.sp,
                        letterSpacing = 1.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = WhatsAppGreen,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = WhatsAppGreen,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = preset.label,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = preset.description,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ------------------------------------------------------------- quality

@Composable
private fun QualitySelector(
    selected: QualityMode,
    preset: ResolutionPreset,
    videoMeta: VideoMeta?,
    onSelect: (QualityMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .padding(4.dp),
    ) {
        QualityMode.entries.forEach { quality ->
            val isSelected = quality == selected
            val background by animateColorAsState(
                targetValue = if (isSelected) WhatsAppGreen.copy(alpha = 0.16f) else Color.Transparent,
                label = "qualityBg",
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(13.dp))
                    .background(background)
                    .clickable { onSelect(quality) }
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = quality.label,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (isSelected) WhatsAppGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = quality.caption,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                )
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    EstimateLine(videoMeta = videoMeta, preset = preset, quality = selected)
}

@Composable
private fun EstimateLine(
    videoMeta: VideoMeta?,
    preset: ResolutionPreset,
    quality: QualityMode,
) {
    val meta = videoMeta
    if (meta == null || meta.durationMs <= 0L) {
        Text(
            text = "Pick a video to see the estimated output size",
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val bitrate = preset.bitrateFor(quality)
    val estMb = bitrate * (meta.durationMs / 1000f) / 8f / 1_000_000f
    val statusReady = estMb <= 16f
    val (note, noteColor) = when (quality) {
        QualityMode.BEST ->
            if (statusReady) "· status-ready ✓" to WhatsAppGreen
            else "· heavy — WhatsApp may re-compress" to Color(0xFFFFB74D)
        QualityMode.WHATSAPP_HD -> "· WhatsApp keeps full ${preset.shortLabel} ✓" to WhatsAppGreen
        QualityMode.LOW_SIZE -> "· smallest file · HD frame ✓" to WhatsAppGreen
    }
    Column {
        Text(
            text = "Input ${meta.resolutionLabel} ${if (meta.isPortrait) "portrait" else "landscape"} → " +
                "Output ${preset.width} × ${preset.height}",
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Estimated size ≈ ${String.format(Locale.US, "%.1f", estMb)} MB",
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = note,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = noteColor,
            )
        }
    }
}

@Composable
private fun FitModeCard(
    fitMode: FitMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) WhatsAppGreen else MaterialTheme.colorScheme.outline,
        label = "fitBorder",
    )
    val container by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
        } else {
            Color.White.copy(alpha = 0.03f)
        },
        label = "fitContainer",
    )
    Card(
        onClick = onClick,
        modifier = modifier.border(
            width = if (selected) 2.dp else 1.dp,
            color = borderColor,
            shape = RoundedCornerShape(18.dp),
        ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FitModePreview(fitMode)
            Spacer(Modifier.height(10.dp))
            Text(
                text = fitMode.label,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = fitMode.caption,
                fontSize = 9.5.sp,
                lineHeight = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Tiny 9:16 glyph showing how each fit mode treats the source video. */
@Composable
private fun FitModePreview(mode: FitMode) {
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 70.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF060B14))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(8.dp)),
    ) {
        val contentBrush = Brush.linearGradient(
            listOf(WhatsAppGreen.copy(alpha = 0.9f), Color(0xFF0F766E)),
        )
        when (mode) {
            FitMode.CROP -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(contentBrush),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            FitMode.FIT -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(2.2f)
                            .background(contentBrush),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    Box(modifier = Modifier.fillMaxWidth().weight(1f))
                }
            }

            FitMode.BLUR -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF0E3A2E), Color(0xFF11443A)),
                                ),
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(2.2f)
                            .background(contentBrush),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF11443A), Color(0xFF0E3A2E)),
                                ),
                            ),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------ actions

@Composable
private fun ConvertButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(AccentGradient)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun RunningPanel(
    progress: Int,
    title: String,
    spec: String,
    onCancel: () -> Unit,
) {
    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 8 }),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color.White.copy(alpha = 0.04f),
            ),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                        color = WhatsAppGreen,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "$progress%",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        color = WhatsAppGreen,
                    )
                }
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp)),
                    color = WhatsAppGreen,
                    trackColor = Color.White.copy(alpha = 0.06f),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = spec,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun DonePanel(
    saved: SaveResult,
    sizeMb: Float,
    durationMs: Long,
    preset: ResolutionPreset,
    onCompress: (CompressionPreset) -> Unit,
    onWhatsApp: () -> Unit,
    onShare: () -> Unit,
    onConvertAnother: () -> Unit,
) {
    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 8 }),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = WhatsAppGreen.copy(alpha = 0.10f),
            ),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(WhatsAppGreen.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = WhatsAppGreen,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Conversion complete",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = saved.label,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoChip("9:16")
                    InfoChip("H.264 · AAC")
                    InfoChip(String.format(Locale.US, "%.1f MB", sizeMb))
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Tip: sending in a chat? Tap the HD button in WhatsApp " +
                        "to keep the full resolution.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "MAKE IT SMALLER",
                    fontSize = 11.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompressionPreset.entries.forEach { compression ->
                        val estMb = compression.bitrateFor(preset) *
                            (durationMs / 1000f) / 8f / 1_000_000f
                        OutlinedButton(
                            onClick = { onCompress(compression) },
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = compression.label,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                )
                                Text(
                                    text = "≈ ${String.format(Locale.US, "%.1f", estMb)} MB",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(AccentGradient)
                            .clickable(onClick = onWhatsApp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Send,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "WhatsApp",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(15.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Share", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Convert another video",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onConvertAnother)
                        .padding(vertical = 8.dp),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = WhatsAppGreen,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun FailedPanel(
    message: String,
    onRetry: () -> Unit,
) {
    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 8 }),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
            ),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = message,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(AccentGradient)
                        .clickable(onClick = onRetry),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Try again",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoChip(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.07f),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// -------------------------------------------------------------- footer

@Composable
private fun Footer() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "M.S.J Status Converter",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = "9:16 Super HD for WhatsApp · v1.6.2",
            fontSize = 10.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
        )
    }
}
