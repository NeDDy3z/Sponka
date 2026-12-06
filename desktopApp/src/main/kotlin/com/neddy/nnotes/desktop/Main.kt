package com.neddy.nnotes.desktop

fun main(args: Array<String>) {
    nameWindowClass()
    runDesktopApp(args)
}

// X11 docks match a window to its launcher by WM_CLASS; AWT would report the main class's name.
private fun nameWindowClass() = runCatching {
    val toolkit = java.awt.Toolkit.getDefaultToolkit()
    toolkit.javaClass.getDeclaredField("awtAppClassName").apply { isAccessible = true }.set(toolkit, "sponka-Sponka")
}
