package com.xnotes.ui

import android.content.Context
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.xnotes.platform.PlatformContext
import com.xnotes.ui.theme.LocalPalette

@Composable
internal actual fun NativeField(
    value: String,
    onText: (String) -> Unit,
    modifier: Modifier,
    numeric: Boolean,
    decimal: Boolean,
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
    val textColor = LocalPalette.current.text.toArgb()
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PickerEditText(ctx).apply {
                background = null
                setPadding(0, 0, 0, 0)
                minHeight = 0
                minimumHeight = 0
                includeFontPadding = false
                isSingleLine = true
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, textSp)
                inputType = when {
                    time -> InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
                    decimal -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    numeric -> InputType.TYPE_CLASS_NUMBER
                    else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                }
                imeOptions = EditorInfo.IME_ACTION_DONE
                gravity = when {
                    centered -> Gravity.CENTER
                    endAlign -> Gravity.END or Gravity.CENTER_VERTICAL
                    else -> Gravity.START or Gravity.CENTER_VERTICAL
                }
                val filterList = mutableListOf<InputFilter>(InputFilter.LengthFilter(maxLen))
                if (hexOnly) {
                    filterList.add(InputFilter { src, start, end, _, _, _ ->
                        val kept = StringBuilder()
                        for (i in start until end) {
                            val c = src[i]
                            if (c.isDigit() || c.lowercaseChar() in 'a'..'f') kept.append(c.uppercaseChar())
                        }
                        if (kept.toString() == src.subSequence(start, end).toString()) null else kept.toString()
                    })
                }
                filters = filterList.toTypedArray()
                onImeBack = { clearFocus() }
                if (onBlur != null) setOnFocusChangeListener { _, has -> if (!has) onBlur() }
                setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_DONE) { onDone?.invoke(); clearFocus(); true } else false
                }
                addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) { if (hasFocus()) onText(s?.toString().orEmpty()) }
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                })
                if (autoFocus) post {
                    requestFocus()
                    selectAll()
                    val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showSoftInput(this, 0)
                }
            }
        },
        update = { et ->
            et.setTextColor(textColor)
            // Mirror the live colour only while the user isn't typing, so an edit isn't clobbered.
            if (!et.hasFocus() && et.text?.toString() != value) {
                et.setText(value)
                et.setSelection(et.text.length)
            }
        },
    )
}

/** [EditText] that reports a keyboard-dismissing BACK press so the caller can blur it (the platform
 *  otherwise keeps the field focused — and its caret blinking — after the keyboard slides away). */
private class PickerEditText(context: PlatformContext) : EditText(context) {
    var onImeBack: (() -> Unit)? = null

    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) onImeBack?.invoke()
        return super.onKeyPreIme(keyCode, event)
    }
}

@Composable
internal actual fun nativeFieldFocused(): () -> Boolean {
    val view = androidx.compose.ui.platform.LocalView.current
    return { view.findFocus() is EditText }
}
