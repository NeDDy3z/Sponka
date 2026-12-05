package com.neddy.nnotes.canvas

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.platform.DesktopContext
import com.neddy.nnotes.ui.Editor
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DesktopCanvasInputTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun mouseDragInksTheOpenNote() {
        lateinit var ed: Editor
        rule.runOnIdle {
            ed = Editor(DesktopContext)
            ed.finishOnboarding()
            ed.newNote()
            ed.selectTool(Tool.PEN)
        }
        rule.setContent { ed.view.Host(Modifier.size(800.dp, 1000.dp).testTag("canvas")) }
        rule.onNodeWithTag("canvas").performMouseInput {
            moveTo(Offset(200f, 240f))
            press()
            moveTo(Offset(300f, 300f))
            moveTo(Offset(400f, 360f))
            moveTo(Offset(500f, 420f))
            release()
        }
        rule.runOnIdle {
            assertTrue(ed.state.document.pages.any { p -> p.items.any { it is Stroke } })
        }
    }
}
