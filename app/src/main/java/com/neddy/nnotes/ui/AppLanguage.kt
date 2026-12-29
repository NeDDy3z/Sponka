package com.neddy.nnotes.ui

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/** The language picked for the app, "" for the system's. Android 13+ keeps it; before that it is kept here and put on by the activity. */
object AppLanguage {
    private const val KEY = "tag"

    private fun store(context: Context) = context.getSharedPreferences("app_language", Context.MODE_PRIVATE)

    fun current(context: Context): String =
        if (Build.VERSION.SDK_INT >= 33) context.getSystemService(LocaleManager::class.java).applicationLocales.get(0)?.toLanguageTag() ?: ""
        else store(context).getString(KEY, "").orEmpty()

    fun set(context: Context, tag: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
            return
        }
        if (tag == current(context)) return
        store(context).edit().putString(KEY, tag).apply()
        applyToApp(context, if (tag.isEmpty()) Resources.getSystem().configuration.locales else LocaleList.forLanguageTags(tag))
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()?.recreate()
    }

    /** Call once [activity] has its base context, before its resources are read. */
    fun applyTo(activity: Activity) {
        val tag = pickedBefore13(activity) ?: return
        // A zero font scale leaves the system's in place; only the locale is overridden.
        activity.applyOverrideConfiguration(Configuration().apply { fontScale = 0f; setLocale(Locale.forLanguageTag(tag)) })
        reapplyToApp(activity)
    }

    /** Messages built from the application context follow the language too; a system configuration change puts them back. */
    fun reapplyToApp(context: Context) {
        pickedBefore13(context)?.let { applyToApp(context, LocaleList.forLanguageTags(it)) }
    }

    private fun pickedBefore13(context: Context): String? =
        if (Build.VERSION.SDK_INT >= 33) null else current(context).ifEmpty { null }

    @Suppress("DEPRECATION")
    private fun applyToApp(context: Context, locales: LocaleList) {
        LocaleList.setDefault(locales)
        val resources = context.applicationContext.resources
        resources.updateConfiguration(Configuration(resources.configuration).apply { setLocales(locales) }, resources.displayMetrics)
    }
}
