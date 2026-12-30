package com.neddy.nnotes.ui

import android.graphics.Bitmap
import com.neddy.nnotes.R
import com.neddy.nnotes.platform.SystemClipboard
import com.neddy.nnotes.platform.TextOcr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Reads the printed text in [picture] and puts it on the clipboard. */
internal fun Editor.extractText(picture: Bitmap?) {
    if (picture == null) {
        say(appContext.getString(R.string.ocr_no_text))
        return
    }
    say(appContext.getString(R.string.extract_text_working))
    autosaveScope.launch {
        val text = try {
            TextOcr.recognize(appContext, picture, settings.prefs.ocrLanguage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            say(appContext.getString(R.string.extract_text_failed, e.message))
            return@launch
        }
        if (text.isNotBlank()) SystemClipboard.putText(appContext, text)
        say(appContext.getString(if (text.isBlank()) R.string.ocr_no_text else R.string.extract_text_copied))
    }
}
