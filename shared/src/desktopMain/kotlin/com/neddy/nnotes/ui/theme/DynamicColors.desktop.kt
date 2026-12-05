package com.neddy.nnotes.ui.theme

import com.neddy.nnotes.platform.PlatformContext

// shortcut: no desktop accent color source, read GTK/Windows accent if users ask for it.
actual fun dynamicMaterialColors(context: PlatformContext, dark: Boolean): MaterialColors? = null
