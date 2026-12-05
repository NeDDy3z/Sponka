package com.xnotes.ui.theme

import com.xnotes.platform.PlatformContext

// shortcut: no desktop accent color source, read GTK/Windows accent if users ask for it.
actual fun dynamicMaterialColors(context: PlatformContext, dark: Boolean): MaterialColors? = null
