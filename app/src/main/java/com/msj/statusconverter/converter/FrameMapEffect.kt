package com.msj.statusconverter.converter

import android.content.Context
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/**
 * Maps the input video into a fixed 9:16 output frame, fully in GL:
 *  - [FitMode.CROP]: input scaled to fill the frame, overflow cropped.
 *  - [FitMode.FIT]: whole input visible, centered, black bars.
 *  - [FitMode.BLUR]: whole input visible, blurred darkened backdrop bars.
 *
 * The foreground video is always sampled sharp — the blur mode only softens
 * the backdrop, never the video itself.
 *
 * This effect intentionally never reports itself as a no-op (the default
 * [GlEffect.isNoOp] stays `false`). That guarantees the GL pipeline always
 * runs, so the transformer is forced to re-encode with the requested
 * bitrate instead of transmuxing the original stream when the input already
 * matches the output size — which would silently skip all bitrate settings.
 */
class FrameMapEffect(
    private val outputWidth: Int,
    private val outputHeight: Int,
    private val fitMode: FitMode,
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        FrameMapShaderProgram(context, useHdr, outputWidth, outputHeight, fitMode)
}
