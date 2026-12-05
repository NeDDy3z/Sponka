package com.neddy.nnotes.gl

import com.neddy.nnotes.platform.Log

/** Thrown when a shader will not compile or link, so the caller can fall back rather than crash. */
class GlShaderException(message: String) : Exception(message)

/**
 * A compiled and linked GLES program plus its uniform locations. Every GL object dies with its EGL
 * context, so a program records the [contextGen] it was built under and [GlRenderer] rebuilds
 * anything stale rather than binding a dangling name.
 */
class GlProgram private constructor(val id: Int, val contextGen: Int) {

    private val uniforms = HashMap<String, Int>()
    private val attribs = HashMap<String, Int>()

    fun use() = Gl.glUseProgram(id)

    /** Cached `glGetUniformLocation`; -1 for a uniform the compiler optimized away. */
    fun uniform(name: String): Int = uniforms.getOrPut(name) { Gl.glGetUniformLocation(id, name) }

    fun attrib(name: String): Int = attribs.getOrPut(name) { Gl.glGetAttribLocation(id, name) }

    fun set(name: String, v: Float) = Gl.glUniform1f(uniform(name), v)
    fun set(name: String, v: Int) = Gl.glUniform1i(uniform(name), v)
    fun set(name: String, x: Float, y: Float) = Gl.glUniform2f(uniform(name), x, y)
    fun set(name: String, x: Float, y: Float, z: Float, w: Float) =
        Gl.glUniform4f(uniform(name), x, y, z, w)

    /** A 2x2 in column-major order: the columns are (a, b) and (c, d). */
    fun setMat2(name: String, a: Float, b: Float, c: Float, d: Float) =
        Gl.glUniformMatrix2fv(uniform(name), 1, false, floatArrayOf(a, b, c, d), 0)

    fun release() {
        if (id != 0) Gl.glDeleteProgram(id)
    }

    companion object {
        private const val TAG = "nnotes.gl"

        /** Compile and link, or throw [GlShaderException] with the driver's log attached. */
        fun build(vertexSrc: String, fragmentSrc: String, contextGen: Int): GlProgram {
            val vs = compile(GLES30.GL_VERTEX_SHADER, vertexSrc)
            val fs = try {
                compile(GLES30.GL_FRAGMENT_SHADER, fragmentSrc)
            } catch (e: GlShaderException) {
                Gl.glDeleteShader(vs)
                throw e
            }
            val program = Gl.glCreateProgram()
            if (program == 0) {
                Gl.glDeleteShader(vs)
                Gl.glDeleteShader(fs)
                throw GlShaderException("glCreateProgram failed")
            }
            Gl.glAttachShader(program, vs)
            Gl.glAttachShader(program, fs)
            Gl.glLinkProgram(program)
            // The shaders are reference-counted by the program, so they can go once attached.
            Gl.glDeleteShader(vs)
            Gl.glDeleteShader(fs)
            val status = IntArray(1)
            Gl.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
            if (status[0] == 0) {
                val log = Gl.glGetProgramInfoLog(program)
                Gl.glDeleteProgram(program)
                throw GlShaderException("link failed: $log")
            }
            return GlProgram(program, contextGen)
        }

        private fun compile(type: Int, src: String): Int {
            val shader = Gl.glCreateShader(type)
            if (shader == 0) throw GlShaderException("glCreateShader failed")
            Gl.glShaderSource(shader, src)
            Gl.glCompileShader(shader)
            val status = IntArray(1)
            Gl.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                val log = Gl.glGetShaderInfoLog(shader)
                Gl.glDeleteShader(shader)
                throw GlShaderException("compile failed: $log")
            }
            return shader
        }

        /** Log any pending GL error under [where]; cheap enough to leave on debug paths only. */
        fun checkError(where: String) {
            var err = Gl.glGetError()
            while (err != GLES30.GL_NO_ERROR) {
                Log.w(TAG, "GL error 0x${Integer.toHexString(err)} at $where")
                err = Gl.glGetError()
            }
        }
    }
}
