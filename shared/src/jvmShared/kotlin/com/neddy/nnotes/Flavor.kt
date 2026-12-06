package com.neddy.nnotes

import androidx.compose.runtime.Composable
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.sync.CloudService
import com.neddy.nnotes.ui.Editor

/** Features that differ per build flavor. The app module fills these in before anything reads them. */
object Flavor {
    /** The desktop app: hides what only a phone or tablet has (back button, volume keys, permissions). */
    var desktop = false
    var ocr = false
    var mathRuntimeBundled = false
    var handwriting: HandwritingRecognizer? = null
    var cloudServices: List<CloudService> = emptyList()
    var signIn: @Composable (service: CloudService, onBack: () -> Unit, onSignedIn: () -> Unit) -> Unit = { _, _, _ -> }
    var updatePrompt: @Composable (ed: Editor, ready: Boolean, rebuilt: Boolean) -> Unit = { _, _, _ -> }
    /** The desktop's own preferences (startup, tray); null on Android. */
    var systemSection: (@Composable () -> Unit)? = null
    /** Null where the build has no updater (F-Droid, desktop). */
    var updateSection: (@Composable (checkOnStartup: Boolean, onCheckOnStartup: (Boolean) -> Unit) -> Unit)? = null
}

/** Handwriting to text. Every call blocks, so run it off the main thread. */
interface HandwritingRecognizer {
    val LANGUAGES: List<String>
    fun downloadedLanguages(): Set<String>
    fun deleteModel(tag: String)
    fun ensureModelDownloaded(tag: String)
    fun recognize(strokes: List<Stroke>, tag: String): String
}
