package com.neddy.nnotes.desktop

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.platform.DesktopPlatform
import com.neddy.nnotes.platform.LocalPlatformContext
import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.platform.preferences
import com.neddy.nnotes.res.*
import com.neddy.nnotes.ui.CheckRow
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import java.io.File
import org.jetbrains.compose.resources.stringResource

/** How the app sits in the desktop session: the tray, closing to it and starting at login. */
internal object DesktopSystem {
    private const val CLOSE_TO_TRAY = "closeToTray"
    private const val QUIT_ON_ALT_F4 = "quitOnAltF4"
    private const val RUN_KEY = """HKCU\Software\Microsoft\Windows\CurrentVersion\Run"""

    /** Whether a tray shows the icon: on Linux a StatusNotifier host must run (GNOME needs the AppIndicator extension). */
    val trayAvailable: Boolean by lazy {
        DesktopPlatform.os != "linux" || runCatching {
            val p = ProcessBuilder(
                "dbus-send", "--session", "--print-reply", "--dest=org.freedesktop.DBus", "/org/freedesktop/DBus",
                "org.freedesktop.DBus.NameHasOwner", "string:org.kde.StatusNotifierWatcher",
            ).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            "boolean true" in out
        }.getOrDefault(true) // unknown: assume one; a second launch still brings the window back
    }

    private fun prefs(context: PlatformContext) = context.preferences("desktop")

    fun closeToTray(context: PlatformContext) = trayAvailable && prefs(context).getBoolean(CLOSE_TO_TRAY, false)

    fun quitOnAltF4(context: PlatformContext) = prefs(context).getBoolean(QUIT_ON_ALT_F4, true)

    /** Alt is held now; a close request with it down is Alt+F4, since the window manager sends both the same way. */
    @Volatile
    var altDown = false
        private set

    /** Mouse moves count too, so an Alt released in another window does not stay held here. */
    fun trackAlt() {
        val mask = java.awt.AWTEvent.KEY_EVENT_MASK or java.awt.AWTEvent.MOUSE_EVENT_MASK or java.awt.AWTEvent.MOUSE_MOTION_EVENT_MASK
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener({ e ->
            altDown = if (e is java.awt.event.KeyEvent && e.keyCode == java.awt.event.KeyEvent.VK_ALT) e.id == java.awt.event.KeyEvent.KEY_PRESSED
            else (e as java.awt.event.InputEvent).isAltDown
        }, mask)
    }

    private fun set(context: PlatformContext, key: String, on: Boolean) = prefs(context).edit().putBoolean(key, on).apply()

    /** The installed launcher; null when run from Gradle, where there is nothing to start at login. */
    // shortcut: no macOS login item yet; add one through SMAppService when macOS ships.
    private val launcher: String? by lazy {
        (System.getenv("APPIMAGE") ?: System.getProperty("jpackage.app-path"))?.takeIf { File(it).isFile && DesktopPlatform.os != "macos" }
    }

    private val autostartFile: File
        get() = File(System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.config"), "autostart/sponka.desktop")

    fun launchesAtLogin(): Boolean = when {
        launcher == null -> false
        DesktopPlatform.os == "windows" -> runCatching { reg("query", RUN_KEY, "/v", "Sponka") }.getOrDefault(false)
        else -> autostartFile.isFile
    }

    fun setLaunchAtLogin(on: Boolean): Boolean = runCatching {
        val exe = launcher ?: return false
        if (DesktopPlatform.os == "windows") {
            if (on) reg("add", RUN_KEY, "/v", "Sponka", "/t", "REG_SZ", "/d", "\\\"$exe\\\" $BACKGROUND_ARG", "/f") else reg("delete", RUN_KEY, "/v", "Sponka", "/f")
        } else if (on) {
            autostartFile.parentFile.mkdirs()
            autostartFile.writeText(autostartEntry(exe))
            true
        } else {
            autostartFile.delete() || !autostartFile.exists()
        }
    }.getOrDefault(false)

    private fun reg(vararg args: String): Boolean =
        ProcessBuilder(listOf("reg") + args).redirectErrorStream(true).start().run {
            inputStream.readBytes()
            waitFor() == 0
        }

    @Composable
    fun Section() {
        val context = LocalPlatformContext.current
        val palette = LocalPalette.current
        if (!trayAvailable) Text(stringResource(Res.string.pref_no_tray), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        var atLogin by remember { mutableStateOf(launchesAtLogin()) }
        CheckRow(stringResource(Res.string.pref_launch_at_startup), atLogin) { if (setLaunchAtLogin(it)) atLogin = it }
        if (launcher == null) Text(stringResource(Res.string.pref_launch_at_startup_installed), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        if (trayAvailable) {
            var toTray by remember { mutableStateOf(closeToTray(context)) }
            CheckRow(stringResource(Res.string.pref_close_to_tray), toTray) { set(context, CLOSE_TO_TRAY, it); toTray = it }
        }
        var altF4 by remember { mutableStateOf(quitOnAltF4(context)) }
        CheckRow(stringResource(Res.string.pref_quit_on_alt_f4), altF4) { set(context, QUIT_ON_ALT_F4, it); altF4 = it }
    }
}

/** Passed by the login launch: with close to tray on, the app then starts in the tray without a window. */
internal const val BACKGROUND_ARG = "--background"

/** An XDG autostart entry that runs [exe]; the Exec value is quoted as the spec asks. */
internal fun autostartEntry(exe: String): String {
    val quoted = "\"" + exe.replace("%", "%%").replace("\\", "\\\\\\\\").replace("\"", "\\\\\"").replace("`", "\\\\`").replace("$", "\\\\$") + "\""
    return "[Desktop Entry]\nType=Application\nName=Sponka\nExec=$quoted $BACKGROUND_ARG\nIcon=sponka\nTerminal=false\nX-GNOME-Autostart-enabled=true\n"
}
