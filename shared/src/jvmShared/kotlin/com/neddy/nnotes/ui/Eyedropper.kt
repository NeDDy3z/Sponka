package com.neddy.nnotes.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import com.neddy.nnotes.core.model.Rgba

/** The armed eyedropper; [finger] (window px) and [sampled] feed the overlay's loupe. */
object Eyedropper {
    /** Where a picked colour goes; null while the eyedropper is not armed. */
    var target by mutableStateOf<((Rgba) -> Unit)?>(null)
        private set

    /** Bumped whenever the eyedropper ends, so the menus it hid close rather than reopen. */
    var ended by mutableIntStateOf(0)
        private set
    internal var finger by mutableStateOf<Offset?>(null)
    internal var sampled by mutableStateOf<Rgba?>(null)

    fun arm(onPick: (Rgba) -> Unit) {
        finger = null
        sampled = null
        target = onPick
    }

    /** Disarms, handing [picked] to the target when there is one. */
    fun end(picked: Rgba? = null) {
        val t = target ?: return
        target = null
        finger = null
        ended++
        if (picked != null) t(picked)
    }
}

/** False where a picker sits in a window over the activity's (the New note screen), out of the overlay's reach. */
internal val LocalEyedropper = staticCompositionLocalOf { true }
