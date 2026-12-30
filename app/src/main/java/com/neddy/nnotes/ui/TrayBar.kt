package com.neddy.nnotes.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.R
import com.neddy.nnotes.cast.Cast
import com.neddy.nnotes.core.tray.Countdown
import com.neddy.nnotes.core.tray.MINUTE_MS
import com.neddy.nnotes.core.tray.Phase
import com.neddy.nnotes.core.tray.Pomodoro
import com.neddy.nnotes.core.tray.Run
import com.neddy.nnotes.core.tray.TrayItem
import com.neddy.nnotes.core.tray.TrayTime
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlinx.coroutines.delay

/** A cell fills the strip down to its hairline, as a tab does. */
private val CELL_H = STRIP_HEIGHT - 1.dp

/** A cell holding only its icon. */
private val ICON_CELL = 36.dp

private val DIGITS = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")

private val READOUT = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum")

/** The toolbar is put away: asked for in the tray, and only while the bar is up to bring it back. */
internal fun toolbarAway(editor: Editor): Boolean {
    val tray = editor.tray
    return tray.toolbarHidden && tray.has(TrayItem.HIDE_TOOLBAR) && stripShown(editor)
}

/** The tray left of the tabs menu: the items ticked in its Tools submenu. */
@Composable
internal fun TrayCells(tray: Tray) {
    // Each second while something on show counts or blinks, else on the minute for the clock.
    val busy = tray.busy
    LaunchedEffect(tray, busy) {
        while (true) {
            tray.tick()
            val now = tray.now
            delay(if (busy) 1000L - now % 1000L else 60_000L - now % 60_000L)
        }
    }
    var open by remember { mutableStateOf<TrayItem?>(null) }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (item in tray.items) {
            key(item) {
                when (item) {
                    TrayItem.TIMER -> TimerCell(tray, open == item, { open = item }, { open = null })
                    TrayItem.POMODORO -> PomodoroCell(tray, open == item, { open = item }, { open = null })
                    TrayItem.STOPWATCH -> StopwatchCell(tray, open == item, { open = item }, { open = null })
                    TrayItem.CAST -> {
                        val name = stringResource(R.string.tray_cast)
                        val on = tray.cast.url != null
                        Cell(name, lit = on, held = open == item, onClick = { open = item }, popup = { Popover(open == item, name, { open = null }) { CastPopover(tray.cast) } }) {
                            CellIcon(NnotesIcons.cast, lit = on)
                        }
                    }
                    TrayItem.CLOCK -> ClockCell(tray, open == item, { open = item }, { open = null })
                    TrayItem.HIDE_TOOLBAR -> Cell(stringResource(R.string.tray_hide_toolbar), lit = tray.toolbarHidden, onClick = tray::toggleToolbar) {
                        CellIcon(NnotesIcons.toolbarHide, lit = tray.toolbarHidden)
                    }
                }
            }
        }
    }
}

/** The timers that are not idle on a bar floating over the app, when asked for in their menus. */
@Composable
internal fun BoxScope.TimersBar(tray: Tray) {
    if (!tray.floating) return
    val shown = buildList {
        if (tray.timer.run != Run.IDLE) add(TrayItem.TIMER)
        if (tray.pomodoro.run != Run.IDLE) add(TrayItem.POMODORO)
        if (tray.stopwatch.run != Run.IDLE) add(TrayItem.STOPWATCH)
    }
    if (shown.isEmpty()) return
    // The strip's ticker may be hidden, so the bar keeps the clock going itself.
    LaunchedEffect(tray) {
        while (true) {
            tray.tick()
            delay(1000L - tray.now % 1000L)
        }
    }
    var open by remember { mutableStateOf<TrayItem?>(null) }
    FloatingBar("timersbar", start = Offset(0f, 0.15f)) {
        for (item in shown) key(item) {
            val onOpen = { open = item }
            val onDismiss = { open = null }
            when (item) {
                TrayItem.TIMER -> TimerCell(tray, open == item, onOpen, onDismiss)
                TrayItem.POMODORO -> PomodoroCell(tray, open == item, onOpen, onDismiss)
                else -> StopwatchCell(tray, open == item, onOpen, onDismiss)
            }
        }
    }
}

@Composable
private fun FloatingBarSwitch(tray: Tray) =
    MenuCard(listOf { MenuSwitch(stringResource(R.string.tray_floating_bar), tray.floating) { tray.toggleFloating() } })

/** A toolbar button for a tray tool: lit while it counts or casts, opening the same menu as its cell. */
@Composable
internal fun TrayToolButton(tray: Tray, item: com.neddy.nnotes.core.tools.ToolbarItem) {
    var open by remember { mutableStateOf(false) }
    val run = when (item) {
        com.neddy.nnotes.core.tools.ToolbarItem.TIMER -> tray.timer.run
        com.neddy.nnotes.core.tools.ToolbarItem.POMODORO -> tray.pomodoro.run
        com.neddy.nnotes.core.tools.ToolbarItem.CAST -> Run.IDLE // nothing to tick
        else -> tray.stopwatch.run
    }
    // The strip's ticker may be hidden, so the button keeps the clock going while it counts or is open.
    val ticking = open || run == Run.RUNNING
    LaunchedEffect(tray, ticking) {
        while (ticking) {
            tray.tick()
            delay(1000L - tray.now % 1000L)
        }
    }
    val close = { open = false }
    Box {
        when (item) {
            com.neddy.nnotes.core.tools.ToolbarItem.TIMER -> {
                val name = stringResource(R.string.tray_timer)
                ToolbarIcon(NnotesIcons.hourglass, name, active = open || run != Run.IDLE) { if (run == Run.DONE) tray.resetTimer() else open = true }
                Popover(open, name, close) { TimerPopover(tray, close) }
            }
            com.neddy.nnotes.core.tools.ToolbarItem.POMODORO -> {
                val name = stringResource(R.string.tray_pomodoro)
                ToolbarIcon(NnotesIcons.pomodoro, name, active = open || run != Run.IDLE) { if (run == Run.DONE) tray.acknowledgePomodoro() else open = true }
                Popover(open, name, close) { PomodoroPopover(tray) }
            }
            com.neddy.nnotes.core.tools.ToolbarItem.CAST -> {
                val name = stringResource(R.string.tray_cast)
                ToolbarIcon(NnotesIcons.cast, name, active = open || tray.cast.url != null) { open = true }
                Popover(open, name, close) { CastPopover(tray.cast) }
            }
            else -> {
                val name = stringResource(R.string.tray_stopwatch)
                ToolbarIcon(NnotesIcons.stopwatch, name, active = open || run != Run.IDLE) { open = true }
                Popover(open, name, close) { StopwatchPopover(tray, close) }
            }
        }
    }
}

/** One cell: an icon alone, or an icon and what it reads; [lit] fills it as the current tab is. */
@Composable
private fun Cell(
    label: String,
    lit: Boolean = false,
    held: Boolean = false,
    onClick: () -> Unit,
    popup: @Composable () -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val bg = when {
        lit -> palette.selectionBackground.toComposeColor()
        held -> selDim()
        else -> Color.Transparent
    }
    Box {
        Row(
            Modifier
                .height(CELL_H)
                .widthIn(min = ICON_CELL)
                .background(bg)
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label }
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            content = content,
        )
        popup()
    }
}

/** The strip's paler selection, as on a pair that is on screen. */
@Composable
private fun selDim(): Color {
    val palette = LocalPalette.current
    return if (palette.isDark) palette.selectionBackground.toComposeColor().copy(alpha = 0.55f) else palette.accent.toComposeColor().copy(alpha = 0.16f)
}

@Composable
private fun CellIcon(icon: ImageVector, lit: Boolean = false, small: Boolean = false, dim: Boolean = false) {
    val palette = LocalPalette.current
    val tint = when {
        lit -> palette.selectionForeground
        dim -> palette.textDim
        else -> palette.accent
    }.toComposeColor()
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(if (small) 15.dp else 18.dp))
}

/** What a counting cell reads: bright while it runs, dim while paused, accent and blinking once it has run out. */
@Composable
private fun CellTime(text: String, run: Run, blinking: Boolean) {
    val palette = LocalPalette.current
    val color = when (run) {
        Run.RUNNING -> palette.text
        Run.DONE -> palette.accent
        else -> palette.textDim
    }.toComposeColor()
    Text(text, style = DIGITS, color = color, maxLines = 1, softWrap = false, modifier = Modifier.alpha(blink(blinking)))
}

@Composable
private fun blink(on: Boolean): Float {
    if (!on) return 1f
    val t = rememberInfiniteTransition(label = "blink")
    val a by t.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 1000
                1f at 0
                1f at 499
                0.2f at 500
                0.2f at 1000
            },
        ),
        label = "blinkAlpha",
    )
    return a
}

@Composable
private fun TimerCell(tray: Tray, open: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val c = tray.timer
    val now = tray.now
    val name = stringResource(R.string.tray_timer)
    val time = TrayTime.countdown(c.span.left(now))
    val label = when (c.run) {
        Run.IDLE -> name
        Run.DONE -> stringResource(R.string.tray_went_off, name)
        else -> stringResource(R.string.tray_cell, name, time)
    }
    Cell(
        label,
        held = open,
        onClick = { if (c.run == Run.DONE) tray.resetTimer() else onOpen() },
        popup = { Popover(open, name, onDismiss) { TimerPopover(tray, onDismiss) } },
    ) {
        when (c.run) {
            Run.IDLE -> CellIcon(NnotesIcons.hourglass)
            Run.PAUSED -> CellIcon(NnotesIcons.pause, small = true, dim = true)
            else -> CellIcon(NnotesIcons.hourglass, small = true)
        }
        if (c.run != Run.IDLE) CellTime(time, c.run, c.span.blinking(now))
    }
}

@Composable
private fun PomodoroCell(tray: Tray, open: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val p = tray.pomodoro
    val now = tray.now
    val name = stringResource(R.string.tray_pomodoro)
    val left = TrayTime.countdown(p.span.left(now))
    val time = if (p.phase == Phase.FOCUS) left else stringResource(R.string.tray_break_time, left)
    val label = when (p.run) {
        Run.IDLE -> name
        Run.DONE -> stringResource(R.string.tray_went_off, name)
        else -> stringResource(R.string.tray_cell, name, time)
    }
    Cell(
        label,
        held = open,
        onClick = { if (p.run == Run.DONE) tray.acknowledgePomodoro() else onOpen() },
        popup = { Popover(open, name, onDismiss) { PomodoroPopover(tray) } },
    ) {
        when (p.run) {
            Run.IDLE -> CellIcon(NnotesIcons.pomodoro)
            Run.PAUSED -> CellIcon(NnotesIcons.pause, small = true, dim = true)
            else -> CellIcon(NnotesIcons.pomodoro, small = true)
        }
        if (p.run != Run.IDLE) CellTime(time, p.run, p.span.blinking(now))
    }
}

@Composable
private fun StopwatchCell(tray: Tray, open: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val w = tray.stopwatch
    val name = stringResource(R.string.tray_stopwatch)
    val time = TrayTime.elapsed(w.elapsed(tray.now))
    Cell(
        if (w.run == Run.IDLE) name else stringResource(R.string.tray_cell, name, time),
        held = open,
        onClick = onOpen,
        popup = { Popover(open, name, onDismiss) { StopwatchPopover(tray, onDismiss) } },
    ) {
        when (w.run) {
            Run.IDLE -> CellIcon(NnotesIcons.stopwatch)
            Run.PAUSED -> CellIcon(NnotesIcons.pause, small = true, dim = true)
            else -> CellIcon(NnotesIcons.stopwatch, small = true)
        }
        if (w.run != Run.IDLE) CellTime(time, w.run, blinking = false)
    }
}

@Composable
private fun ClockCell(tray: Tray, open: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val format = remember(is24) { java.time.format.DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm") }
    val time = java.time.Instant.ofEpochMilli(tray.now).atZone(java.time.ZoneId.systemDefault()).format(format)
    val battery = if (tray.showBattery) batteryState() else null
    val level = battery?.level
    val dim = palette.textDim.toComposeColor()
    val label = if (level != null) stringResource(R.string.tray_cell, time, stringResource(R.string.tray_battery, level)) else time
    Cell(label, held = open, onClick = onOpen, popup = {
        Popover(open, stringResource(R.string.tray_clock), onDismiss) {
            MenuCard(listOf { MenuSwitch(stringResource(R.string.tray_show_battery), tray.showBattery) { tray.toggleBattery() } })
        }
    }) {
        Text(time, style = DIGITS, color = dim, maxLines = 1, softWrap = false)
        if (level != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                BatteryGlyph(level, battery.charging, dim)
                Text("$level%", style = DIGITS, color = dim, maxLines = 1, softWrap = false)
            }
        }
    }
}

private class BatteryState(val level: Int, val charging: Boolean)

/** The battery's charge and whether a charger is plugged in, updated the moment either changes. */
@Composable
private fun batteryState(): BatteryState? {
    val context = LocalContext.current
    val state by produceState<BatteryState?>(null) {
        // Plugged rather than charging: the system reports charging only seconds after the cable goes in.
        fun read(i: Intent?) {
            val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            value = if (level < 0 || scale <= 0) null else BatteryState(level * 100 / scale, i!!.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = read(i)
        }
        // The broadcast is sticky, so registering hands back the current state at once.
        read(ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED))
        awaitDispose { context.unregisterReceiver(receiver) }
    }
    return state
}

@Composable
private fun BatteryGlyph(level: Int, charging: Boolean, color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val u = size.width / 24f
        drawRoundRect(color, Offset(2.5f * u, 7.5f * u), Size(16.5f * u, 9f * u), CornerRadius(2f * u), style = Stroke(1.6f * u))
        // Charging dims the charge so the bolt over it still reads.
        drawRoundRect(color.copy(alpha = if (charging) 0.35f else 1f), Offset(4.3f * u, 9.3f * u), Size(12.9f * u * level / 100f, 5.4f * u), CornerRadius(0.8f * u))
        drawLine(color, Offset(21f * u, 10.5f * u), Offset(21f * u, 13.5f * u), strokeWidth = 1.8f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        if (charging) {
            val bolt = androidx.compose.ui.graphics.Path().apply {
                moveTo(12.4f * u, 8.4f * u)
                lineTo(7.6f * u, 12.6f * u)
                lineTo(10.6f * u, 12.6f * u)
                lineTo(9.4f * u, 15.6f * u)
                lineTo(14.2f * u, 11.4f * u)
                lineTo(11.2f * u, 11.4f * u)
                close()
            }
            drawPath(bolt, color)
        }
    }
}

@Composable
internal fun trayLabel(item: TrayItem): String = stringResource(
    when (item) {
        TrayItem.TIMER -> R.string.tray_timer
        TrayItem.POMODORO -> R.string.tray_pomodoro
        TrayItem.STOPWATCH -> R.string.tray_stopwatch
        TrayItem.CAST -> R.string.tray_cast
        TrayItem.CLOCK -> R.string.tray_clock
        TrayItem.HIDE_TOOLBAR -> R.string.tray_hide_toolbar
    },
)

internal fun trayIcon(item: TrayItem): ImageVector = when (item) {
    TrayItem.TIMER -> NnotesIcons.hourglass
    TrayItem.POMODORO -> NnotesIcons.pomodoro
    TrayItem.STOPWATCH -> NnotesIcons.stopwatch
    TrayItem.CAST -> NnotesIcons.cast
    TrayItem.CLOCK -> NnotesIcons.clock
    TrayItem.HIDE_TOOLBAR -> NnotesIcons.toolbarHide
}

// --- the popovers under the cells: tool menus, as the toolbar's are ---

/** A cell's menu: the tool menus' sheet, its [title] at the top left, and their cards. */
@Composable
private fun Popover(open: Boolean, title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (open) ToolMenu(title, onDismiss, content = content)
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text, color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.sp, maxLines = 1, modifier = modifier)
}

@Composable
private fun Readout(text: String, modifier: Modifier = Modifier) {
    Text(text, style = READOUT, color = LocalPalette.current.text.toComposeColor(), textAlign = TextAlign.Center, maxLines = 1, modifier = modifier.fillMaxWidth())
}

/** The big time; tapped while [onSet] is given, a field to type it into, its keyboard up. */
@Composable
private fun EditableReadout(text: String, modifier: Modifier = Modifier, onSet: ((Long) -> Unit)?) {
    var editing by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(text) }
    // Set another way while typing, such as from the presets: that value wins and the field goes.
    LaunchedEffect(text) { if (editing && text != started) editing = false }
    if (!editing || onSet == null) {
        Readout(text, if (onSet == null) modifier else modifier.clickable(role = Role.Button) { started = text; editing = true })
        return
    }
    var raw by remember { mutableStateOf(text) }
    val commit = {
        if (editing) TrayTime.parse(raw)?.let(onSet)
        editing = false
    }
    FieldFrame(modifier.padding(horizontal = 10.dp).fillMaxWidth()) {
        NativeField(raw, { raw = it }, Modifier.weight(1f), time = true, centered = true, autoFocus = true, textSp = 28f, maxLen = 8, onDone = commit, onBlur = commit)
    }
}

/** The big time on its card, with an optional caption over it. */
@Composable
private fun ReadoutCard(time: String, caption: String? = null, end: (@Composable RowScope.() -> Unit)? = null) {
    MenuCard(listOf {
        Column(Modifier.padding(start = 10.dp, top = 10.dp, end = 10.dp, bottom = 12.dp)) {
            if (caption != null) PanelCaption(caption, end = end)
            Readout(time)
        }
    })
}

@Composable
private fun TimerPopover(tray: Tray, onDismiss: () -> Unit) {
    val c = tray.timer
    if (c.run == Run.IDLE) {
        MenuCard(listOf(
            {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(NnotesIcons.minus, stringResource(R.string.tray_minute_less)) { tray.setTimer(c.setMs - MINUTE_MS) }
                    EditableReadout(TrayTime.countdown(c.setMs), Modifier.weight(1f)) { tray.setTimer(it) }
                    RoundButton(NnotesIcons.plus, stringResource(R.string.tray_minute_more)) { tray.setTimer(c.setMs + MINUTE_MS) }
                }
            },
            {
                Column(Modifier.padding(10.dp)) {
                    PanelCaption(stringResource(R.string.tray_min))
                    val presets = Countdown.PRESETS
                    PanelSegmented(presets.map { "$it" }, presets.indexOfFirst { c.setMs == it * MINUTE_MS }, { tray.setTimer(presets[it] * MINUTE_MS) })
                }
            },
        ))
        MenuAction(stringResource(R.string.tray_start), NnotesIcons.play, Modifier.fillMaxWidth()) {
            tray.startTimer()
            onDismiss()
        }
    } else {
        ReadoutCard(TrayTime.countdown(c.span.left(tray.now)), stringResource(R.string.tray_timer_caption, (c.span.lengthMs / MINUTE_MS).toInt()))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (c.run != Run.DONE) {
                val running = c.run == Run.RUNNING
                MenuAction(stringResource(if (running) R.string.tray_pause else R.string.tray_resume), if (running) NnotesIcons.pause else NnotesIcons.play, Modifier.weight(1f)) { tray.toggleTimer() }
                MenuAction(stringResource(R.string.tray_add_minute), NnotesIcons.plus, Modifier.weight(1f)) { tray.addMinute() }
            }
            MenuAction(stringResource(R.string.reset), NnotesIcons.restore, Modifier.weight(1f)) { tray.resetTimer() }
        }
    }
    FloatingBarSwitch(tray)
}

@Composable
private fun PomodoroPopover(tray: Tray) {
    val p = tray.pomodoro
    val palette = LocalPalette.current
    val phase = stringResource(
        when {
            p.run == Run.IDLE -> R.string.tray_ready
            p.phase == Phase.FOCUS -> R.string.tray_focus
            p.phase == Phase.BREAK -> R.string.tray_break
            else -> R.string.tray_long_break
        },
    )
    // Idle, the time shown is the focus length, so typing one sets it.
    ReadoutCard(TrayTime.countdown(p.span.left(tray.now)), stringResource(R.string.tray_round, phase, p.round, Pomodoro.ROUNDS)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val accent = palette.accent.toComposeColor()
            repeat(Pomodoro.ROUNDS) { i ->
                val filled = p.run != Run.IDLE && i < p.round
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (filled) accent else Color.Transparent).border(1.5.dp, accent, CircleShape))
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val (main, icon) = when (p.run) {
            Run.IDLE -> R.string.tray_start to NnotesIcons.play
            Run.RUNNING -> R.string.tray_pause to NnotesIcons.pause
            Run.PAUSED -> R.string.tray_resume to NnotesIcons.play
            Run.DONE -> R.string.tray_skip to NnotesIcons.skipForward
        }
        MenuAction(stringResource(main), icon, Modifier.weight(1f)) { tray.togglePomodoro() }
        if (p.run != Run.IDLE) MenuAction(stringResource(R.string.tray_skip), NnotesIcons.skipForward, Modifier.weight(1f)) { tray.skipPomodoro() }
        if (p.run != Run.IDLE) MenuAction(stringResource(R.string.reset), NnotesIcons.restore, Modifier.weight(1f)) { tray.resetPomodoro() }
    }
    MenuCard(listOf(
        { MinutesRow(stringResource(R.string.tray_focus), p.focusMin, 5) { tray.setPomodoro(focus = it) } },
        { MinutesRow(stringResource(R.string.tray_break), p.breakMin, 1) { tray.setPomodoro(brk = it) } },
        { MinutesRow(stringResource(R.string.tray_long_break), p.longMin, 5) { tray.setPomodoro(long = it) } },
    ))
    Caption(stringResource(R.string.tray_long_after, Pomodoro.ROUNDS), Modifier.padding(start = 14.dp, end = 14.dp, bottom = 6.dp))
    FloatingBarSwitch(tray)
}

@Composable
private fun MinutesRow(label: String, minutes: Int, step: Int, onChange: (Int) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    MenuRow(label) {
        if (editing) {
            var raw by remember { mutableStateOf(minutes.toString()) }
            val commit = {
                if (editing) raw.trim().toIntOrNull()?.let(onChange)
                editing = false
            }
            FieldFrame(Modifier.width(132.dp).height(36.dp)) {
                NativeField(raw, { raw = it }, Modifier.weight(1f), numeric = true, centered = true, autoFocus = true, textSp = 14f, maxLen = 3, onDone = commit, onBlur = commit)
            }
        } else {
            MenuStepper(
                stringResource(R.string.tray_minutes, minutes),
                stringResource(R.string.tray_shorter, label),
                stringResource(R.string.tray_longer, label),
                Modifier.width(132.dp),
                onLess = { onChange(minutes - step) },
                onMore = { onChange(minutes + step) },
                onValue = { editing = true },
            )
        }
    }
}

@Composable
private fun CastPopover(cast: Cast) {
    val url = cast.url
    MenuCard(buildList {
        if (url != null) add {
            Column(Modifier.padding(10.dp)) {
                PanelCaption(stringResource(R.string.cast_watching, cast.viewers))
                SelectionContainer {
                    Text(url.removePrefix("http://"), color = LocalPalette.current.text.toComposeColor(), fontSize = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        add {
            Box(Modifier.padding(10.dp)) {
                PanelSegmented(listOf(stringResource(R.string.caption_page), stringResource(R.string.cast_screen)), if (cast.wholePage) 0 else 1, { cast.wholePage = it == 0 })
            }
        }
    })
    if (url == null) {
        MenuAction(stringResource(R.string.tray_start), NnotesIcons.play, Modifier.fillMaxWidth()) { cast.start() }
    } else {
        MenuAction(stringResource(R.string.recording_stop), NnotesIcons.close, Modifier.fillMaxWidth()) { cast.stop() }
    }
    Text(
        stringResource(if (cast.failed) R.string.cast_failed else R.string.cast_note),
        color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 16.sp,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun StopwatchPopover(tray: Tray, onDismiss: () -> Unit) {
    val w = tray.stopwatch
    // Tenths move faster than the tray's clock, so the open popover reads the time itself.
    val elapsed by produceState(w.elapsed(System.currentTimeMillis()), w) {
        while (true) {
            value = w.elapsed(System.currentTimeMillis())
            if (w.run != Run.RUNNING) break
            delay(100L)
        }
    }
    ReadoutCard(TrayTime.elapsed(elapsed, tenths = true))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val (main, icon) = when (w.run) {
            Run.RUNNING -> R.string.tray_pause to NnotesIcons.pause
            Run.PAUSED -> R.string.tray_resume to NnotesIcons.play
            else -> R.string.tray_start to NnotesIcons.play
        }
        MenuAction(stringResource(main), icon, Modifier.weight(1f)) {
            val starting = w.run == Run.IDLE
            tray.toggleStopwatch()
            if (starting) onDismiss()
        }
        if (w.run != Run.IDLE) MenuAction(stringResource(R.string.reset), NnotesIcons.restore, Modifier.weight(1f)) { tray.resetStopwatch() }
    }
    FloatingBarSwitch(tray)
}
