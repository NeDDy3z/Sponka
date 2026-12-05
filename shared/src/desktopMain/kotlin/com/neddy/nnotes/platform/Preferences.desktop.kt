package com.neddy.nnotes.platform

import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Properties

actual fun is24HourFormat(context: PlatformContext): Boolean =
    (DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()) as? SimpleDateFormat)?.toPattern()?.contains('H') ?: true

actual interface SharedPreferences {
    actual fun getFloat(key: String, defValue: Float): Float
    actual fun getInt(key: String, defValue: Int): Int
    actual fun getBoolean(key: String, defValue: Boolean): Boolean
    actual fun getString(key: String, defValue: String?): String?
    actual fun edit(): SharedPreferencesEditor
}

actual interface SharedPreferencesEditor {
    actual fun putFloat(key: String, value: Float): SharedPreferencesEditor
    actual fun putInt(key: String, value: Int): SharedPreferencesEditor
    actual fun putBoolean(key: String, value: Boolean): SharedPreferencesEditor
    actual fun putString(key: String, value: String?): SharedPreferencesEditor
    actual fun remove(key: String): SharedPreferencesEditor
    actual fun apply()
}

private val opened = HashMap<String, PropertiesPreferences>()

actual fun PlatformContext.preferences(name: String): SharedPreferences = synchronized(opened) {
    opened.getOrPut(name) { PropertiesPreferences(File(File(filesDir, "config/prefs"), "$name.properties")) }
}

/** SharedPreferences kept in a properties file; edits write the whole file. */
private class PropertiesPreferences(private val file: File) : SharedPreferences {
    private val props = Properties().apply { if (file.isFile) file.inputStream().use { load(it) } }

    private fun get(key: String): String? = synchronized(props) { props.getProperty(key) }

    override fun getFloat(key: String, defValue: Float) = get(key)?.toFloatOrNull() ?: defValue
    override fun getInt(key: String, defValue: Int) = get(key)?.toIntOrNull() ?: defValue
    override fun getBoolean(key: String, defValue: Boolean) = get(key)?.toBooleanStrictOrNull() ?: defValue
    override fun getString(key: String, defValue: String?) = get(key) ?: defValue

    override fun edit(): SharedPreferencesEditor = object : SharedPreferencesEditor {
        val changes = LinkedHashMap<String, String?>()
        override fun putFloat(key: String, value: Float) = apply { changes[key] = value.toString() }
        override fun putInt(key: String, value: Int) = apply { changes[key] = value.toString() }
        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value.toString() }
        override fun putString(key: String, value: String?) = apply { changes[key] = value }
        override fun remove(key: String) = apply { changes[key] = null }
        override fun apply() {
            synchronized(props) {
                changes.forEach { (k, v) -> if (v == null) props.remove(k) else props.setProperty(k, v) }
                file.parentFile.mkdirs()
                val tmp = File(file.path + ".tmp")
                tmp.outputStream().use { props.store(it, null) }
                tmp.renameTo(file) || run { file.delete(); tmp.renameTo(file) }
            }
        }
    }
}
