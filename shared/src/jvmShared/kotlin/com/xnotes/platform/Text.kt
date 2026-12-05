package com.xnotes.platform

import com.xnotes.core.model.Rgba
import com.xnotes.core.pal.BoxTextHost
import com.xnotes.core.pal.TextMeasurer

/** points -> page pixels at 150 DPI (1pt = 1/72 inch). */
const val POINTS_TO_PX = 150f / 72f

/** Measures text with the same layout pipeline the platform's renderer draws with. */
expect class SystemTextMeasurer() : TextMeasurer, BoxTextHost {
    /** The colour text following the theme takes in a box, installed by the editor. */
    var autoTextColor: () -> Rgba?
}
