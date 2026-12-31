package com.neddy.nnotes.gl

import android.opengl.GLES30
import com.neddy.nnotes.core.model.Layer
import com.neddy.nnotes.core.model.Rgba

/**
 * Fades or multiplies one layer of the canvas as a whole, whatever it is drawn with. [begin] copies
 * the picture so far; the layer is then drawn over it as usual, or over white when it multiplies;
 * and [end] puts the copy back: over it by the part the layer does not cover, or multiplied in.
 */
class LayerBlend(contextGen: Int) {

    private val program = GlProgram.build(VERTEX_SRC, FRAGMENT_SRC, contextGen)
    private val texture = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]

    fun begin(look: Layer, cover: CoverShader?, width: Int, height: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glCopyTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGB, 0, 0, width, height, 0)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        if (look.multiply) cover?.draw(-1f, -1f, 1f, 1f, WHITE, 1.0)
    }

    fun end(look: Layer, cover: CoverShader?) {
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        if (look.multiply) {
            if (look.opacity < 100) cover?.draw(-1f, -1f, 1f, 1f, WHITE, 1.0 - look.alpha)
            GLES30.glBlendFunc(GLES30.GL_DST_COLOR, GLES30.GL_ZERO)
        }
        program.use()
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        program.set("uTexture", 0)
        program.set("uAlpha", if (look.multiply) 1f else (1.0 - look.alpha).toFloat())
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
    }

    private companion object {
        val WHITE = Rgba(255, 255, 255, 255)

        val VERTEX_SRC = """#version 300 es
            void main() {
                gl_Position = vec4(float((gl_VertexID & 1) << 2) - 1.0, float((gl_VertexID & 2) << 1) - 1.0, 0.0, 1.0);
            }
        """.trimIndent()

        // Fetched by pixel, not sampled: the copy has to go back exactly where it was.
        val FRAGMENT_SRC = """#version 300 es
            precision highp float;
            uniform sampler2D uTexture;
            uniform float uAlpha;
            out vec4 fragColor;
            void main() { fragColor = vec4(texelFetch(uTexture, ivec2(gl_FragCoord.xy), 0).rgb, uAlpha); }
        """.trimIndent()
    }
}
