package com.neddy.nnotes

import android.app.Application
import com.neddy.nnotes.app.BuildConfig

class NnotesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Flavor.selfUpdate = BuildConfig.SELF_UPDATE
        Flavor.ocr = BuildConfig.OCR
        Flavor.mathRuntimeBundled = BuildConfig.MATH_RUNTIME_BUNDLED
        installFlavor()
    }
}
