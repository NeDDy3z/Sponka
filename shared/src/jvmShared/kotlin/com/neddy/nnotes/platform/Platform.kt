package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import org.xmlpull.v1.XmlPullParser
import java.io.File

/** The app's handle on its platform: android.content.Context on Android. */
expect abstract class PlatformContext

/** Private app storage that is kept. */
expect val PlatformContext.filesDir: File

/** Private app storage the system may clear. */
expect val PlatformContext.cacheDir: File

expect val PlatformContext.applicationContext: PlatformContext

/** LocalContext on Android. */
expect val LocalPlatformContext: ProvidableCompositionLocal<PlatformContext>

/** android.util.Log on Android, stderr on desktop. */
expect object Log {
    fun i(tag: String, msg: String): Int
    fun w(tag: String, msg: String, tr: Throwable? = null): Int
    fun e(tag: String, msg: String, tr: Throwable? = null): Int
}

/** android.os.SystemClock on Android: milliseconds of a monotonic clock. */
expect object SystemClock {
    fun uptimeMillis(): Long
    fun elapsedRealtime(): Long
}

/** Runs [onBack] on the system back gesture (Android) or Escape (desktop) while [enabled]. */
@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

/** A non-validating pull parser as android.util.Xml makes it. */
expect fun newXmlPullParser(): XmlPullParser

/** Whether times show on a 24-hour clock by the system's setting. */
expect fun is24HourFormat(context: PlatformContext): Boolean

/** android.content.SharedPreferences on Android: small private key-value settings. */
expect interface SharedPreferences {
    fun getFloat(key: String, defValue: Float): Float
    fun getInt(key: String, defValue: Int): Int
    fun getBoolean(key: String, defValue: Boolean): Boolean
    fun getString(key: String, defValue: String?): String?
    fun edit(): SharedPreferencesEditor
}

expect interface SharedPreferencesEditor {
    fun putFloat(key: String, value: Float): SharedPreferencesEditor
    fun putInt(key: String, value: Int): SharedPreferencesEditor
    fun putBoolean(key: String, value: Boolean): SharedPreferencesEditor
    fun putString(key: String, value: String?): SharedPreferencesEditor
    fun remove(key: String): SharedPreferencesEditor
    fun apply()
}

/** The private preferences file [name]. */
expect fun PlatformContext.preferences(name: String): SharedPreferences
