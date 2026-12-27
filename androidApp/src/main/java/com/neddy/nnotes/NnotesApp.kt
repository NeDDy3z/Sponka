package com.neddy.nnotes

import android.app.Application
import com.neddy.nnotes.app.BuildConfig

class NnotesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Flavor.ocr = BuildConfig.OCR
        Flavor.mathRuntimeBundled = BuildConfig.MATH_RUNTIME_BUNDLED
        installFlavor()
    }
}
