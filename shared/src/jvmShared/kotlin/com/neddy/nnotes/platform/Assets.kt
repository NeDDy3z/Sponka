package com.neddy.nnotes.platform

/** Where the bundled files (shared/src/commonMain/composeResources/files) sit in the APK's assets; follows packageOfResClass. */
const val ASSETS = "composeResources/com.neddy.nnotes.res/files/"

/** The bundled file at [path] (under [ASSETS]), from the APK's assets on Android and the jar on desktop. */
expect fun PlatformContext.openAsset(path: String): java.io.InputStream

/** The names in the bundled folder [path], or null when there is none. */
expect fun PlatformContext.listAssets(path: String): List<String>?
