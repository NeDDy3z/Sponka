package com.neddy.nnotes.gl

import java.nio.Buffer

/** The GL ES 3.0 values the renderer uses; desktop GL 3.3 has the same numbers. */
object GLES30 {
    const val GL_ALWAYS = 519
    const val GL_ARRAY_BUFFER = 34962
    const val GL_BLEND = 3042
    const val GL_CLAMP_TO_EDGE = 33071
    const val GL_COLOR_ATTACHMENT0 = 36064
    const val GL_COLOR_BUFFER_BIT = 16384
    const val GL_COMPILE_STATUS = 35713
    const val GL_CULL_FACE = 2884
    const val GL_DEPTH_BUFFER_BIT = 256
    const val GL_DEPTH_TEST = 2929
    const val GL_DITHER = 3024
    const val GL_DST_COLOR = 774
    const val GL_DYNAMIC_DRAW = 35048
    const val GL_ELEMENT_ARRAY_BUFFER = 34963
    const val GL_EQUAL = 514
    const val GL_FLOAT = 5126
    const val GL_FRAGMENT_SHADER = 35632
    const val GL_FRAMEBUFFER = 36160
    const val GL_FRAMEBUFFER_COMPLETE = 36053
    const val GL_INVERT = 5386
    const val GL_KEEP = 7680
    const val GL_LINEAR = 9729
    const val GL_LINK_STATUS = 35714
    const val GL_MAX_TEXTURE_SIZE = 3379
    const val GL_NEAREST = 9728
    const val GL_NO_ERROR = 0
    const val GL_NOTEQUAL = 517
    const val GL_ONE = 1
    const val GL_ONE_MINUS_DST_COLOR = 775
    const val GL_ONE_MINUS_SRC_ALPHA = 771
    const val GL_RENDERER = 7937
    const val GL_REPLACE = 7681
    const val GL_RGBA = 6408
    const val GL_SCISSOR_TEST = 3089
    const val GL_SHORT = 5122
    const val GL_SRC_ALPHA = 770
    const val GL_STENCIL_BITS = 3415
    const val GL_STENCIL_BUFFER_BIT = 1024
    const val GL_STENCIL_TEST = 2960
    const val GL_TEXTURE0 = 33984
    const val GL_TEXTURE_2D = 3553
    const val GL_TEXTURE_MAG_FILTER = 10240
    const val GL_TEXTURE_MIN_FILTER = 10241
    const val GL_TEXTURE_WRAP_S = 10242
    const val GL_TEXTURE_WRAP_T = 10243
    const val GL_TRIANGLES = 4
    const val GL_TRIANGLE_STRIP = 5
    const val GL_UNSIGNED_BYTE = 5121
    const val GL_UNSIGNED_INT = 5125
    const val GL_VERSION = 7938
    const val GL_VERTEX_SHADER = 35633
    const val GL_ZERO = 0
}

/** The GL calls the renderer makes, in Android's GLES30 shapes: GLES30 on Android, desktop GL 3.3 core elsewhere. */
expect object Gl {
    fun glActiveTexture(texture: Int)
    fun glAttachShader(program: Int, shader: Int)
    fun glBindBuffer(target: Int, buffer: Int)
    fun glBindFramebuffer(target: Int, framebuffer: Int)
    fun glBindTexture(target: Int, texture: Int)
    fun glBlendFunc(sfactor: Int, dfactor: Int)
    fun glBufferData(target: Int, size: Int, data: Buffer?, usage: Int)
    fun glBufferSubData(target: Int, offset: Int, size: Int, data: Buffer)
    fun glCheckFramebufferStatus(target: Int): Int
    fun glClear(mask: Int)
    fun glClearColor(red: Float, green: Float, blue: Float, alpha: Float)
    fun glClearStencil(s: Int)
    fun glColorMask(red: Boolean, green: Boolean, blue: Boolean, alpha: Boolean)
    fun glCompileShader(shader: Int)
    fun glCreateProgram(): Int
    fun glCreateShader(type: Int): Int
    fun glDeleteBuffers(n: Int, buffers: IntArray, offset: Int)
    fun glDeleteFramebuffers(n: Int, framebuffers: IntArray, offset: Int)
    fun glDeleteProgram(program: Int)
    fun glDeleteShader(shader: Int)
    fun glDeleteTextures(n: Int, textures: IntArray, offset: Int)
    fun glDepthMask(flag: Boolean)
    fun glDisable(cap: Int)
    fun glDisableVertexAttribArray(index: Int)
    fun glDrawArrays(mode: Int, first: Int, count: Int)
    fun glDrawElements(mode: Int, count: Int, type: Int, offset: Int)
    fun glEnable(cap: Int)
    fun glEnableVertexAttribArray(index: Int)
    fun glFramebufferTexture2D(target: Int, attachment: Int, textarget: Int, texture: Int, level: Int)
    fun glGenBuffers(n: Int, buffers: IntArray, offset: Int)
    fun glGenFramebuffers(n: Int, framebuffers: IntArray, offset: Int)
    fun glGenTextures(n: Int, textures: IntArray, offset: Int)
    fun glGetAttribLocation(program: Int, name: String): Int
    fun glGetError(): Int
    fun glGetIntegerv(pname: Int, params: IntArray, offset: Int)
    fun glGetProgramInfoLog(program: Int): String
    fun glGetProgramiv(program: Int, pname: Int, params: IntArray, offset: Int)
    fun glGetShaderInfoLog(shader: Int): String
    fun glGetShaderiv(shader: Int, pname: Int, params: IntArray, offset: Int)
    fun glGetString(name: Int): String?
    fun glGetUniformLocation(program: Int, name: String): Int
    fun glLinkProgram(program: Int)
    fun glReadPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, pixels: Buffer)
    fun glScissor(x: Int, y: Int, width: Int, height: Int)
    fun glShaderSource(shader: Int, string: String)
    fun glStencilFunc(func: Int, ref: Int, mask: Int)
    fun glStencilMask(mask: Int)
    fun glStencilOp(fail: Int, zfail: Int, zpass: Int)
    fun glTexImage2D(target: Int, level: Int, internalformat: Int, width: Int, height: Int, border: Int, format: Int, type: Int, pixels: Buffer?)
    fun glTexParameteri(target: Int, pname: Int, param: Int)
    fun glUniform1f(location: Int, x: Float)
    fun glUniform1i(location: Int, x: Int)
    fun glUniform2f(location: Int, x: Float, y: Float)
    fun glUniform4f(location: Int, x: Float, y: Float, z: Float, w: Float)
    fun glUniformMatrix2fv(location: Int, count: Int, transpose: Boolean, value: FloatArray, offset: Int)
    fun glUseProgram(program: Int)
    fun glVertexAttribPointer(indx: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int)
    fun glViewport(x: Int, y: Int, width: Int, height: Int)

    /** Uploads [bitmap] to the bound texture at [level], as GLUtils.texImage2D does. */
    fun texImage2D(target: Int, level: Int, bitmap: com.neddy.nnotes.platform.Bitmap)
}
