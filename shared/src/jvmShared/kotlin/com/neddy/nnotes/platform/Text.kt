package com.neddy.nnotes.platform

import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.BoxTextHost
import com.neddy.nnotes.core.pal.TextMeasurer

/** points -> page pixels at 150 DPI (1pt = 1/72 inch). */
const val POINTS_TO_PX = 150f / 72f

/** Measures text with the same layout pipeline the platform's renderer draws with. */
expect class SystemTextMeasurer() : TextMeasurer, BoxTextHost {
    /** The colour text following the theme takes in a box, installed by the editor. */
    var autoTextColor: () -> Rgba?
}
