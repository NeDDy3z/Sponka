package com.neddy.nnotes.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** A bare one-line text field: an EditText on Android (its IME behaves), a Compose field on desktop. */
@Composable
internal expect fun NativeField(
    value: String,
    onText: (String) -> Unit,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    decimal: Boolean = false,
    signed: Boolean = false,
    maxLen: Int = 6,
    hexOnly: Boolean = false,
    time: Boolean = false,
    endAlign: Boolean = false,
    centered: Boolean = false,
    autoFocus: Boolean = false,
    textSp: Float = 13f,
    onDone: (() -> Unit)? = null,
    onBlur: (() -> Unit)? = null,
)

/** Whether a [NativeField] has the keyboard, so the editor leaves its keys alone. */
@Composable
internal expect fun nativeFieldFocused(): () -> Boolean
