package com.xnotes.ui.theme

import com.xnotes.platform.PlatformContext

/** Snapshot the system Material You scheme as [MaterialColors], neutral surfaces in light; null where the system has none. */
expect fun dynamicMaterialColors(context: PlatformContext, dark: Boolean): MaterialColors?
