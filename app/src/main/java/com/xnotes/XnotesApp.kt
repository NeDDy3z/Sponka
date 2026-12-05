package com.xnotes

import android.app.Application

class XnotesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Flavor.selfUpdate = BuildConfig.SELF_UPDATE
        Flavor.ocr = BuildConfig.OCR
        Flavor.mathRuntimeBundled = BuildConfig.MATH_RUNTIME_BUNDLED
        installFlavor()
    }
}
