package com.msj.statusconverter.converter

import android.content.Context
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/**
 * Maps the input video into a fixed 9:16 output frame.
 *
 * The input is scaled to FIT inside the frame (full video visible). The remaining
 * space is filled either with solid black or with a blurred, darkened copy of the
 * input scaled to FILL the frame — the classic status/vertical video background.
 */
class FitBackgroundEffect(
    private val outputWidth: Int,
    private val outputHeight: Int,
    private val blurEnabled: Boolean,
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        FitBackgroundShaderProgram(context, useHdr, outputWidth, outputHeight, blurEnabled)

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean =
        !blurEnabled && inputWidth == outputWidth && inputHeight == outputHeight
}
