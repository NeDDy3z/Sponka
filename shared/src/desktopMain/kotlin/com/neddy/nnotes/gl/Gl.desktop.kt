package com.neddy.nnotes.gl

import java.nio.Buffer
import java.nio.ByteBuffer
import org.lwjgl.opengl.GL11C
import org.lwjgl.opengl.GL12C
import org.lwjgl.opengl.GL13C
import org.lwjgl.opengl.GL15C
import org.lwjgl.opengl.GL20C
import org.lwjgl.opengl.GL30C
import org.lwjgl.system.MemoryUtil

/** Desktop GL 3.3 core; ES 3.0 shaders are taken as GLSL 330, where precision qualifiers are allowed and ignored. */
actual object Gl {
    actual fun glActiveTexture(texture: Int) { GL13C.glActiveTexture(texture) }
    actual fun glAttachShader(program: Int, shader: Int) { GL20C.glAttachShader(program, shader) }
    actual fun glBindBuffer(target: Int, buffer: Int) { GL15C.glBindBuffer(target, buffer) }
    /** What framebuffer 0 means on this GL thread: its canvas's offscreen target. */
    val screenFramebuffer: ThreadLocal<Int> = ThreadLocal.withInitial { 0 }

    actual fun glBindFramebuffer(target: Int, framebuffer: Int) { GL30C.glBindFramebuffer(target, if (framebuffer == 0) screenFramebuffer.get() else framebuffer) }
    actual fun glBindTexture(target: Int, texture: Int) { GL11C.glBindTexture(target, texture) }
    actual fun glBlendFunc(sfactor: Int, dfactor: Int) { GL11C.glBlendFunc(sfactor, dfactor) }
    actual fun glBufferData(target: Int, size: Int, data: Buffer?, usage: Int) { if (data == null) GL15C.glBufferData(target, size.toLong(), usage) else GL15C.nglBufferData(target, size.toLong(), MemoryUtil.memAddress(data as ByteBuffer), usage) }
    actual fun glBufferSubData(target: Int, offset: Int, size: Int, data: Buffer) { GL15C.nglBufferSubData(target, offset.toLong(), size.toLong(), MemoryUtil.memAddress(data as ByteBuffer)) }
    actual fun glCheckFramebufferStatus(target: Int): Int { return GL30C.glCheckFramebufferStatus(target) }
    actual fun glClear(mask: Int) { GL11C.glClear(mask) }
    actual fun glClearColor(red: Float, green: Float, blue: Float, alpha: Float) { GL11C.glClearColor(red, green, blue, alpha) }
    actual fun glClearStencil(s: Int) { GL11C.glClearStencil(s) }
    actual fun glColorMask(red: Boolean, green: Boolean, blue: Boolean, alpha: Boolean) { GL11C.glColorMask(red, green, blue, alpha) }
    actual fun glCompileShader(shader: Int) { GL20C.glCompileShader(shader) }
    actual fun glCreateProgram(): Int { return GL20C.glCreateProgram() }
    actual fun glCreateShader(type: Int): Int { return GL20C.glCreateShader(type) }
    actual fun glDeleteBuffers(n: Int, buffers: IntArray, offset: Int) { for (i in 0 until n) GL15C.glDeleteBuffers(buffers[offset + i]) }
    actual fun glDeleteFramebuffers(n: Int, framebuffers: IntArray, offset: Int) { for (i in 0 until n) GL30C.glDeleteFramebuffers(framebuffers[offset + i]) }
    actual fun glDeleteProgram(program: Int) { GL20C.glDeleteProgram(program) }
    actual fun glDeleteShader(shader: Int) { GL20C.glDeleteShader(shader) }
    actual fun glDeleteTextures(n: Int, textures: IntArray, offset: Int) { for (i in 0 until n) GL11C.glDeleteTextures(textures[offset + i]) }
    actual fun glDepthMask(flag: Boolean) { GL11C.glDepthMask(flag) }
    actual fun glDisable(cap: Int) { GL11C.glDisable(cap) }
    actual fun glDisableVertexAttribArray(index: Int) { GL20C.glDisableVertexAttribArray(index) }
    actual fun glDrawArrays(mode: Int, first: Int, count: Int) { GL11C.glDrawArrays(mode, first, count) }
    actual fun glDrawElements(mode: Int, count: Int, type: Int, offset: Int) { GL11C.glDrawElements(mode, count, type, offset.toLong()) }
    actual fun glEnable(cap: Int) { GL11C.glEnable(cap) }
    actual fun glEnableVertexAttribArray(index: Int) { GL20C.glEnableVertexAttribArray(index) }
    actual fun glFramebufferTexture2D(target: Int, attachment: Int, textarget: Int, texture: Int, level: Int) { GL30C.glFramebufferTexture2D(target, attachment, textarget, texture, level) }
    actual fun glGenBuffers(n: Int, buffers: IntArray, offset: Int) { for (i in 0 until n) buffers[offset + i] = GL15C.glGenBuffers() }
    actual fun glGenFramebuffers(n: Int, framebuffers: IntArray, offset: Int) { for (i in 0 until n) framebuffers[offset + i] = GL30C.glGenFramebuffers() }
    actual fun glGenTextures(n: Int, textures: IntArray, offset: Int) { for (i in 0 until n) textures[offset + i] = GL11C.glGenTextures() }
    actual fun glGetAttribLocation(program: Int, name: String): Int { return GL20C.glGetAttribLocation(program, name) }
    actual fun glGetError(): Int { return GL11C.glGetError() }
    // Core profile has no GL_STENCIL_BITS; the bound framebuffer's attachment says the same.
    actual fun glGetIntegerv(pname: Int, params: IntArray, offset: Int) {
        params[offset] = if (pname == GLES30.GL_STENCIL_BITS) {
            GL30C.glGetFramebufferAttachmentParameteri(GL30C.GL_DRAW_FRAMEBUFFER, GL30C.GL_STENCIL_ATTACHMENT, GL30C.GL_FRAMEBUFFER_ATTACHMENT_STENCIL_SIZE)
        } else {
            GL11C.glGetInteger(pname)
        }
    }
    actual fun glGetProgramInfoLog(program: Int): String { return GL20C.glGetProgramInfoLog(program) }
    actual fun glGetProgramiv(program: Int, pname: Int, params: IntArray, offset: Int) { params[offset] = GL20C.glGetProgrami(program, pname) }
    actual fun glGetShaderInfoLog(shader: Int): String { return GL20C.glGetShaderInfoLog(shader) }
    actual fun glGetShaderiv(shader: Int, pname: Int, params: IntArray, offset: Int) { params[offset] = GL20C.glGetShaderi(shader, pname) }
    actual fun glGetString(name: Int): String? { return GL11C.glGetString(name) }
    actual fun glGetUniformLocation(program: Int, name: String): Int { return GL20C.glGetUniformLocation(program, name) }
    actual fun glLinkProgram(program: Int) { GL20C.glLinkProgram(program) }
    actual fun glReadPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, pixels: Buffer) { GL11C.glReadPixels(x, y, width, height, format, type, pixels as ByteBuffer) }
    actual fun glScissor(x: Int, y: Int, width: Int, height: Int) { GL11C.glScissor(x, y, width, height) }
    actual fun glShaderSource(shader: Int, string: String) { GL20C.glShaderSource(shader, string.replace("#version 300 es", "#version 330 core")) }
    actual fun glStencilFunc(func: Int, ref: Int, mask: Int) { GL11C.glStencilFunc(func, ref, mask) }
    actual fun glStencilMask(mask: Int) { GL11C.glStencilMask(mask) }
    actual fun glStencilOp(fail: Int, zfail: Int, zpass: Int) { GL11C.glStencilOp(fail, zfail, zpass) }
    actual fun glTexImage2D(target: Int, level: Int, internalformat: Int, width: Int, height: Int, border: Int, format: Int, type: Int, pixels: Buffer?) { GL11C.glTexImage2D(target, level, internalformat, width, height, border, format, type, pixels as ByteBuffer?) }
    actual fun glTexParameteri(target: Int, pname: Int, param: Int) { GL11C.glTexParameteri(target, pname, param) }
    actual fun glUniform1f(location: Int, x: Float) { GL20C.glUniform1f(location, x) }
    actual fun glUniform1i(location: Int, x: Int) { GL20C.glUniform1i(location, x) }
    actual fun glUniform2f(location: Int, x: Float, y: Float) { GL20C.glUniform2f(location, x, y) }
    actual fun glUniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) { GL20C.glUniform4f(location, x, y, z, w) }
    actual fun glUniformMatrix2fv(location: Int, count: Int, transpose: Boolean, value: FloatArray, offset: Int) { GL20C.glUniformMatrix2fv(location, transpose, value.copyOfRange(offset, offset + 4 * count)) }
    actual fun glUseProgram(program: Int) { GL20C.glUseProgram(program) }
    actual fun glVertexAttribPointer(indx: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) { GL20C.glVertexAttribPointer(indx, size, type, normalized, stride, offset.toLong()) }
    actual fun glViewport(x: Int, y: Int, width: Int, height: Int) { GL11C.glViewport(x, y, width, height) }

    actual fun texImage2D(target: Int, level: Int, bitmap: com.neddy.nnotes.platform.Bitmap) {
        val skia = bitmap.skia
        val bgra = skia.colorInfo.colorType == org.jetbrains.skia.ColorType.BGRA_8888
        val bytes = skia.readPixels() ?: return
        val buffer = MemoryUtil.memAlloc(bytes.size)
        try {
            buffer.put(bytes).flip()
            GL11C.glPixelStorei(GL11C.GL_UNPACK_ROW_LENGTH, skia.rowBytes / 4)
            GL11C.glTexImage2D(target, level, GL11C.GL_RGBA, skia.width, skia.height, 0, if (bgra) GL12C.GL_BGRA else GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, buffer)
            GL11C.glPixelStorei(GL11C.GL_UNPACK_ROW_LENGTH, 0)
        } finally {
            MemoryUtil.memFree(buffer)
        }
    }
}
