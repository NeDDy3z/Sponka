package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Stroke
import kotlinx.coroutines.flow.StateFlow

/** Handwritten maths to LaTeX on device, with models downloaded from the Sponka-Math-Models releases. */
expect object MathOcr {
    sealed interface State {
        data object Missing : State
        class Downloading(done: Long, total: Long) : State {
            val done: Long
            val total: Long
        }
        data object Installed : State
        class Failed(message: String) : State {
            val message: String
        }
    }

    val DEFAULT_MODEL: String

    /** The one the picker marks as recommended. */
    val RECOMMENDED_MODEL: String

    /** The picker's last option: an LLM behind an API the user sets up, see [MathLlm]. */
    val CUSTOM_LLM: String

    /** False where no runtime build fits; Preferences then says so instead of offering it. */
    val supported: Boolean

    /** Per model id; a model missing from the map is [State.Missing]. */
    val states: StateFlow<Map<String, State>>

    /** Every model known here, newest version of each. */
    val catalog: StateFlow<List<MathModel>>

    fun installed(context: PlatformContext, id: String): MathModel?
    fun isInstalled(context: PlatformContext, id: String): Boolean
    fun refresh(context: PlatformContext)
    fun refreshCatalog(context: PlatformContext)
    fun startDownload(context: PlatformContext, model: MathModel)
    fun resume(context: PlatformContext)
    fun cancelDownload(context: PlatformContext)

    /** Remove model [id]; the runtime goes too once no model is left. Training data stays. */
    fun delete(context: PlatformContext, id: String)

    /** Reads [strokes] as LaTeX readings, best first, or none. Blocks, so call off the main thread. */
    fun recognize(context: PlatformContext, id: String, strokes: List<Stroke>, bounds: Rect): List<String>

    /** Average seconds per formula measured here, or null before the first one. */
    fun measuredSeconds(context: PlatformContext, id: String): Double?

    /** [strokes] black on white, glyphs about 160 px tall, with [margin] px of white around. */
    internal fun inkBitmap(strokes: List<Stroke>, bounds: Rect, margin: Int): Bitmap
}
