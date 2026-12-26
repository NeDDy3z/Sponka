package com.neddy.nnotes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor

/** Set while a number is typed inside a menu: one that takes no focus must, or no keyboard opens for it. */
internal val LocalMenuTyping = staticCompositionLocalOf<MutableState<Boolean>?> { null }

/** A slider's value; given [onType], a tap makes it a field and the number typed goes there. */
@Composable
internal fun TypedValue(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalPalette.current.accent.toComposeColor(),
    weight: FontWeight? = null,
    endAlign: Boolean = true,
    onType: ((Float) -> Unit)?,
) {
    var editing by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(text) }
    // Moved by its slider while typing: that value wins and the field goes.
    LaunchedEffect(text) { if (text != started) editing = false }
    if (!editing || onType == null) {
        Text(
            text, color = color, fontSize = 13.sp, fontWeight = weight, maxLines = if (onType == null) Int.MAX_VALUE else 1,
            modifier = if (onType == null) modifier else modifier.clickable(role = Role.Button) { started = text; editing = true },
        )
        return
    }
    val menu = LocalMenuTyping.current
    DisposableEffect(menu) {
        menu?.value = true
        onDispose { menu?.value = false }
    }
    val opened = remember { firstNumber(text).orEmpty() }
    var raw by remember { mutableStateOf(opened) }
    val set by rememberUpdatedState(onType)
    val commit = {
        if (editing) {
            editing = false
            if (raw != opened) firstNumber(raw)?.toFloat()?.let { set(it) }
        }
    }
    val line = LocalPalette.current.accent.toComposeColor()
    Box(
        Modifier.width(60.dp).height(20.dp).drawBehind {
            drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        },
        contentAlignment = Alignment.Center,
    ) {
        NativeField(
            raw, { raw = it }, Modifier.fillMaxWidth(), decimal = true, signed = true, maxLen = 7,
            endAlign = endAlign, autoFocus = true, onDone = commit, onBlur = commit,
        )
    }
}

private val NUMBER = Regex("-?(\\d+(\\.\\d+)?|\\.\\d+)")

/** The first number in [text], whatever digits and decimal mark its language writes, as one that parses. */
internal fun firstNumber(text: String): String? = NUMBER.find(
    text.map { c ->
        when {
            c.isDigit() -> '0' + Character.digit(c, 10)
            c == ',' || c == '\u066B' -> '.'
            c == '\u2212' -> '-'
            else -> c
        }
    }.joinToString(""),
)?.value
