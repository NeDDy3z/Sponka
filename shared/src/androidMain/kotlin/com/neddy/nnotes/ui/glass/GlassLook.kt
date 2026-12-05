package com.neddy.nnotes.ui.glass

import com.neddy.nnotes.platform.sdkInt
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import com.neddy.nnotes.settings.Preferences

/** Whether the chrome is glass and how tinted, from 0 (more clear) to 100 (more tinted). */
@Immutable
data class GlassLook(val on: Boolean = false, val intensity: Int = Preferences.GLASS_DEFAULT) {
    /** Glass is drawn only where Android can blur behind the chrome. */
    val shown: Boolean get() = on && sdkInt >= 31

    /** Where the slider sits, 0..1. */
    val level: Float get() = intensity.coerceIn(0, 100) / 100f

    companion object {
        fun of(p: Preferences) = GlassLook(p.liquidGlass, p.glassIntensity)
    }
}

/** The glass look from Preferences, provided once above both panes; a surface that must stay solid provides [GlassLook] off. */
val LocalGlassLook = compositionLocalOf { GlassLook() }
