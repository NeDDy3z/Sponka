package com.xnotes.gl

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import com.xnotes.core.model.Stroke
import com.xnotes.platform.DesktopContext
import com.xnotes.ui.InfiniteEditor
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class InfiniteCanvasInputTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun mouseDragInksTheCanvas() {
        lateinit var ed: InfiniteEditor
        rule.runOnIdle {
            ed = InfiniteEditor(DesktopContext)
        }
        rule.setContent { ed.view.Host(Modifier.size(600.dp, 400.dp).testTag("canvas")) }
        rule.onNodeWithTag("canvas").performMouseInput {
            moveTo(Offset(100f, 100f))
            press()
            moveTo(Offset(200f, 150f))
            moveTo(Offset(300f, 200f))
            release()
        }
        rule.waitUntil(5_000) { ed.document.items.any { it is Stroke } }
        assertTrue(ed.document.items.any { it is Stroke })
    }
}
