package com.neddy.nnotes.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.neddy.nnotes.cast.Cast
import com.neddy.nnotes.core.tray.Countdown
import com.neddy.nnotes.core.tray.Phase
import com.neddy.nnotes.core.tray.Pomodoro
import com.neddy.nnotes.core.tray.Run
import com.neddy.nnotes.core.tray.Span
import com.neddy.nnotes.core.tray.Stopwatch
import com.neddy.nnotes.core.tray.TrayItem
import com.neddy.nnotes.platform.JsonStore
import org.json.JSONArray
import org.json.JSONObject

/** The tray at the right of the top bar: what it holds and where its timers are, one set for the window. */
@Stable
class Tray internal constructor(private val store: JsonStore, val cast: Cast) {

    var items by mutableStateOf<List<TrayItem>>(emptyList())
        private set

    var timer by mutableStateOf(Countdown())
        private set

    var pomodoro by mutableStateOf(Pomodoro())
        private set

    var stopwatch by mutableStateOf(Stopwatch())
        private set

    /** The toolbar is put away; the bar keeps the way back. */
    var toolbarHidden by mutableStateOf(false)
        private set

    var showBattery by mutableStateOf(true)
        private set

    /** The timers that are not idle show on a bar floating over the app. */
    var floating by mutableStateOf(false)
        private set

    /** The tab strip is put away from the gear panel, across launches. */
    var tabsHidden by mutableStateOf(false)
        private set

    /** The strip shows over a single tab too, asked for from the gear panel. */
    var singleTabShown by mutableStateOf(false)
        private set


    /** The wall clock as the tray last read it, so its cells move on as it does. */
    var now by mutableLongStateOf(System.currentTimeMillis())
        private set

    /** Every item in the order the user set, on or off, so ticking one never moves it. */
    var ordered by mutableStateOf(TrayItem.entries.toList())
        private set

    init {
        restore()
    }

    fun has(item: TrayItem): Boolean = item in items

    /** Ticked or unticked in the + menu; an item taken away stops whatever it was doing. */
    fun toggle(item: TrayItem) {
        val leaving = item in items
        items = if (leaving) items - item else ordered.filter { it in items || it == item }
        if (!leaving) return
        when (item) {
            TrayItem.TIMER -> timer = timer.reset()
            TrayItem.POMODORO -> pomodoro = pomodoro.reset()
            TrayItem.STOPWATCH -> stopwatch = stopwatch.reset()
            TrayItem.CAST -> cast.stop()
            TrayItem.HIDE_TOOLBAR -> toolbarHidden = false
            TrayItem.CLOCK -> Unit
        }
    }

    /** Puts every item in [order]; the strip shows the ones in the tray in that order. */
    fun reorder(order: List<TrayItem>) {
        ordered = order + TrayItem.entries.filter { it !in order }
        items = ordered.filter { it in items }
    }

    /** Reads the clock, and lets a timer that has run out say so. */
    fun tick(at: Long = System.currentTimeMillis()) {
        now = at
        timer = timer.settle(at)
        pomodoro = pomodoro.settle(at)
    }

    /** Something on show moves each second, rather than each minute. */
    val busy: Boolean
        get() = (has(TrayItem.TIMER) && (timer.run == Run.RUNNING || timer.span.blinking(now))) ||
            (has(TrayItem.POMODORO) && (pomodoro.run == Run.RUNNING || pomodoro.span.blinking(now))) ||
            (has(TrayItem.STOPWATCH) && stopwatch.run == Run.RUNNING)

    private inline fun act(change: (Long) -> Unit) {
        val at = System.currentTimeMillis()
        tick(at)
        change(at)
    }

    fun setTimer(ms: Long) = act { timer = timer.withSet(ms) }
    fun startTimer() = act { timer = timer.start(it) }
    fun toggleTimer() = act { timer = timer.toggle(it) }
    fun addMinute() = act { timer = timer.addMinute() }
    fun resetTimer() = act { timer = timer.reset() }

    fun togglePomodoro() = act { pomodoro = pomodoro.toggle(it) }
    fun skipPomodoro() = act { pomodoro = pomodoro.next(it) }
    fun resetPomodoro() = act { pomodoro = pomodoro.reset() }
    fun acknowledgePomodoro() = act { pomodoro = pomodoro.acknowledge(it) }
    fun setPomodoro(focus: Int = pomodoro.focusMin, brk: Int = pomodoro.breakMin, long: Int = pomodoro.longMin) =
        act { pomodoro = pomodoro.withLengths(focus, brk, long) }

    fun toggleStopwatch() = act { stopwatch = stopwatch.toggle(it) }
    fun resetStopwatch() = act { stopwatch = stopwatch.reset() }

    fun toggleToolbar() {
        toolbarHidden = !toolbarHidden
    }

    /** Saved at once, so the strip stays as it was left even if the app is killed. */
    fun toggleTabs() {
        tabsHidden = !tabsHidden
        persist()
    }

    fun toggleSingleTab() {
        singleTabShown = !singleTabShown
        persist()
    }

    fun toggleBattery() {
        showBattery = !showBattery
    }

    fun toggleFloating() {
        floating = !floating
        persist()
    }

    // --- across a restart ---

    fun persist() {
        runCatching {
            store.write(
                JSONObject()
                    .put("items", JSONArray().apply { items.forEach { put(it.id) } })
                    .put("order", JSONArray().apply { ordered.forEach { put(it.id) } })
                    .put("toolbarHidden", toolbarHidden)
                    .put("battery", showBattery)
                    .put("floating", floating)
                    .put("tabsHidden", tabsHidden)
                    .put("singleTabShown", singleTabShown)
                    .put("castWholePage", cast.wholePage)
                    .put("timer", span(timer.span).put("set", timer.setMs))
                    .put(
                        "pomodoro",
                        span(pomodoro.span)
                            .put("focus", pomodoro.focusMin)
                            .put("break", pomodoro.breakMin)
                            .put("long", pomodoro.longMin)
                            .put("phase", pomodoro.phase.name)
                            .put("round", pomodoro.round),
                    )
                    .put(
                        "stopwatch",
                        JSONObject()
                            .put("run", stopwatch.run.name)
                            .put("startedAt", stopwatch.startedAt)
                            .put("acc", stopwatch.accMs),
                    ),
            )
        }
    }

    private fun restore() {
        val o = runCatching { store.read() }.getOrNull() ?: return
        o.optJSONArray("items")?.let { a -> items = (0 until a.length()).mapNotNull { TrayItem.of(a.optString(it)) }.distinct() }
        // Before the order was kept, the tray's own items came first.
        val stored = o.optJSONArray("order")?.let { a -> (0 until a.length()).mapNotNull { TrayItem.of(a.optString(it)) }.distinct() } ?: items
        reorder(stored)
        toolbarHidden = o.optBoolean("toolbarHidden", false) && has(TrayItem.HIDE_TOOLBAR)
        showBattery = o.optBoolean("battery", true)
        floating = o.optBoolean("floating", false)
        tabsHidden = o.optBoolean("tabsHidden", false)
        singleTabShown = o.optBoolean("singleTabShown", false)
        cast.wholePage = o.optBoolean("castWholePage", true)
        o.optJSONObject("timer")?.let { t ->
            val set = t.optLong("set", Countdown.DEFAULT_MS).coerceIn(Countdown.MIN_MS, Countdown.MAX_MS)
            timer = Countdown(set, span(t, set))
        }
        o.optJSONObject("pomodoro")?.let { p ->
            val base = Pomodoro().withLengths(p.optInt("focus", 25), p.optInt("break", 5), p.optInt("long", 15))
            val phase = runCatching { Phase.valueOf(p.optString("phase")) }.getOrDefault(Phase.FOCUS)
            pomodoro = base.copy(phase = phase, round = p.optInt("round", 1).coerceIn(1, Pomodoro.ROUNDS), span = span(p, base.minutes(phase) * 60_000L))
        }
        o.optJSONObject("stopwatch")?.let { w ->
            stopwatch = Stopwatch(runOf(w), w.optLong("startedAt", 0L), w.optLong("acc", 0L)).let { if (it.run == Run.DONE) it.reset() else it }
        }
        tick()
    }

    private fun span(s: Span): JSONObject = JSONObject()
        .put("run", s.run.name)
        .put("length", s.lengthMs)
        .put("endsAt", s.endsAt)
        .put("left", s.leftMs)
        .put("doneAt", s.doneAt)

    private fun span(o: JSONObject, length: Long): Span {
        val len = o.optLong("length", length).takeIf { it > 0L } ?: length
        return Span(len, runOf(o), o.optLong("endsAt", 0L), o.optLong("left", len), o.optLong("doneAt", 0L))
    }

    private fun runOf(o: JSONObject): Run = runCatching { Run.valueOf(o.optString("run")) }.getOrDefault(Run.IDLE)
}
