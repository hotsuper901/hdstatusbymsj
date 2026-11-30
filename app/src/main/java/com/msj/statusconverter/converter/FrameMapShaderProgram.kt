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
 * GL shader program behind [FrameMapEffect]. Renders the input into a fixed
 * output frame using `fragment_shader_fit_background_es2.glsl`, whose `uMode`
 * uniform selects crop-fill (0), fit with black bars (1) or fit with blurred
 * backdrop (2).
 */
internal class FrameMapShaderProgram(
    context: Context,
    useHdr: Boolean,
    private val outputWidth: Int,
    private val outputHeight: Int,
    fitMode: FitMode,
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
        val mode = when (fitMode) {
            FitMode.CROP -> 0f
            FitMode.FIT -> 1f
            FitMode.BLUR -> 2f
        }
        glProgram.setFloatsUniform("uMode", floatArrayOf(mode))
        // Mild unsharp mask on the foreground sample: keeps the video crisp
        // through our re-encode and WhatsApp's, without visible halos.
        glProgram.setFloatsUniform("uSharpen", floatArrayOf(0.30f))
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
