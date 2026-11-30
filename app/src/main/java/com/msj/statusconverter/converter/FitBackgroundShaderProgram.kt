package com.msj.statusconverter.converter

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import java.io.IOException

/**
 * GL shader program behind [FitBackgroundEffect].
 *
 * Vertex shader is the standard media3 identity pass (fullscreen quad, texture
 * coordinates derived from NDC). The fragment shader composites, per pixel:
 *  1. Foreground — input scaled to FIT the output frame, sampled sharp.
 *  2. Background — input scaled to FILL the frame, box-blurred (5x5) and darkened,
 *     used only where the foreground does not cover the pixel.
 *  3. Solid black — when blur is disabled.
 */
internal class FitBackgroundShaderProgram(
    context: Context,
    useHdr: Boolean,
    private val outputWidth: Int,
    private val outputHeight: Int,
    blurEnabled: Boolean,
) : BaseGlShaderProgram(
    /* useHighPrecisionColorComponents= */ useHdr,
    /* texturePoolCapacity= */ 1,
) {

    private val glProgram: GlProgram

    init {
        try {
            glProgram = GlProgram(
                context,
                "vertex_shader_identity_es2.glsl",
                "fragment_shader_fit_background_es2.glsl",
            )
        } catch (e: IOException) {
            throw VideoFrameProcessingException(e)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
        glProgram.setFloatsUniform(
            "uOutputSize",
            floatArrayOf(outputWidth.toFloat(), outputHeight.toFloat()),
        )
        glProgram.setFloatsUniform("uBlurEnabled", floatArrayOf(if (blurEnabled) 1f else 0f))
        // Draw the frame on the entire normalized device coordinate space, from -1 to 1.
        glProgram.setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
        )
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        glProgram.setFloatsUniform(
            "uInputSize",
            floatArrayOf(inputWidth.toFloat(), inputHeight.toFloat()),
        )
        return Size(outputWidth, outputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex= */ 0)
            glProgram.bindAttributesAndUniforms()
            // The four-vertex triangle strip forms a quad.
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, /* first= */ 0, /* count= */ 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            glProgram.delete()
        } catch (_: GlUtil.GlException) {
            // Program already deleted or never initialized; nothing left to release.
        }
    }
}
