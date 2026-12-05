package com.xnotes.platform

/** Loads the bundled JNI library [name] (libname.so, name.dll); false when it cannot load. */
internal expect fun loadNativeLibrary(name: String): Boolean
