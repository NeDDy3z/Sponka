package com.neddy.nnotes.platform

/** The thin JNI surface over the vendored tree-sitter (see cpp/ts_jni.c). Stateless calls only. */
object TreeSitterNative {
    val loaded: Boolean = loadNativeLibrary("nnotests")

    @JvmStatic external fun nativeHighlight(lang: String, textUtf8: ByteArray, scm: ByteArray): IntArray?

    @JvmStatic external fun nativeCaptureNames(lang: String, scm: ByteArray): Array<String>?
}
