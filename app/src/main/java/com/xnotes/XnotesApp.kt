package com.xnotes

import android.app.Application
import com.xnotes.app.BuildConfig

class XnotesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Flavor.ocr = BuildConfig.OCR
        Flavor.mathRuntimeBundled = BuildConfig.MATH_RUNTIME_BUNDLED
        installFlavor()
    }
}
