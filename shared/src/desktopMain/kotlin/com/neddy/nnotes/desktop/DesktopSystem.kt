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
    private const val IN_BACKGROUND = "inBackground"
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

    fun inBackground(context: PlatformContext) = trayAvailable && prefs(context).getBoolean(IN_BACKGROUND, false)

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
            if (on) reg("add", RUN_KEY, "/v", "Sponka", "/t", "REG_SZ", "/d", "\\\"$exe\\\"", "/f") else reg("delete", RUN_KEY, "/v", "Sponka", "/f")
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
        if (launcher != null) {
            var atLogin by remember { mutableStateOf(launchesAtLogin()) }
            CheckRow(stringResource(Res.string.pref_launch_at_startup), atLogin) { if (setLaunchAtLogin(it)) atLogin = it }
        }
        if (trayAvailable) {
            var toTray by remember { mutableStateOf(closeToTray(context)) }
            CheckRow(stringResource(Res.string.pref_close_to_tray), toTray) { set(context, CLOSE_TO_TRAY, it); toTray = it }
            var background by remember { mutableStateOf(inBackground(context)) }
            CheckRow(stringResource(Res.string.pref_keep_in_background), background) { set(context, IN_BACKGROUND, it); background = it }
            Text(stringResource(Res.string.pref_keep_in_background_help), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        }
    }
}

/** An XDG autostart entry that runs [exe]; the Exec value is quoted as the spec asks. */
internal fun autostartEntry(exe: String): String {
    val quoted = "\"" + exe.replace("%", "%%").replace("\\", "\\\\\\\\").replace("\"", "\\\\\"").replace("`", "\\\\`").replace("$", "\\\\$") + "\""
    return "[Desktop Entry]\nType=Application\nName=Sponka\nExec=$quoted\nIcon=sponka\nTerminal=false\nX-GNOME-Autostart-enabled=true\n"
}
