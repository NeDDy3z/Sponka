package com.neddy.nnotes.ui

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor

private var focusedFields = 0

@Composable
internal actual fun nativeFieldFocused(): () -> Boolean = { focusedFields > 0 }

@Composable
internal actual fun NativeField(
    value: String,
    onText: (String) -> Unit,
    modifier: Modifier,
    numeric: Boolean,
    decimal: Boolean,
    signed: Boolean,
    maxLen: Int,
    hexOnly: Boolean,
    time: Boolean,
    endAlign: Boolean,
    centered: Boolean,
    autoFocus: Boolean,
    textSp: Float,
    onDone: (() -> Unit)?,
    onBlur: (() -> Unit)?,
) {
    val color = LocalPalette.current.text.toComposeColor()
    var focused by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    // Mirror the live value only while the user isn't typing, so an edit isn't clobbered.
    if (!focused && field.text != value) field = TextFieldValue(value, TextRange(value.length))
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) {
        focus.requestFocus()
        field = field.copy(selection = TextRange(0, field.text.length))
    }
    DisposableEffect(Unit) { onDispose { if (focused) focusedFields-- } }
    BasicTextField(
        value = field,
        onValueChange = { next ->
            val text = if (hexOnly) next.text.filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }.uppercase() else next.text
            if (text.length > maxLen) return@BasicTextField
            field = next.copy(text = text)
            if (focused) onText(text)
        },
        modifier = modifier.focusRequester(focus).onFocusChanged {
            if (focused && !it.isFocused) onBlur?.invoke()
            if (focused != it.isFocused) focusedFields += if (it.isFocused) 1 else -1
            focused = it.isFocused
        },
        singleLine = true,
        textStyle = TextStyle(
            color = color,
            fontSize = textSp.sp,
            textAlign = when {
                centered -> TextAlign.Center
                endAlign -> TextAlign.End
                else -> TextAlign.Start
            },
        ),
        cursorBrush = SolidColor(color),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric || decimal) KeyboardType.Number else KeyboardType.Text,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
    )
}
