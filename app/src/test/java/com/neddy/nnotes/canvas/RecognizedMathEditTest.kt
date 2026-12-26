package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.FakeMathTypesetter
import com.neddy.nnotes.core.FakeSurfaceFactory
import com.neddy.nnotes.core.FakeTextMeasurer
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.history.History
import com.neddy.nnotes.core.model.Document
import com.neddy.nnotes.core.model.MathOrigin
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.TextItem
import com.neddy.nnotes.ui.theme.Palette
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class RecognizedMathEditTest {

    private val calls = ArrayList<Triple<String, String, String>>()

    @After fun reset() {
        TextItem.mathTypesetter = null
    }

    private fun edit(origin: MathOrigin?): History {
        TextItem.mathTypesetter = FakeMathTypesetter()
        val box = TextItem(Pt(10.0, 10.0), 100.0, "a+b", measurer = FakeTextMeasurer(), math = true).also { it.ocr = origin }
        val st = CanvasState(Document(mutableListOf(Page(400.0, 400.0, mutableListOf(box)))), FakeSurfaceFactory(), Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1000
            relayout()
        }
        val history = History()
        val ctrl = InteractionController(st, history, FakeTextMeasurer(), requestRender = {})
        ctrl.onMathRelearn = { o, from, to -> calls += Triple(o.model, from, to) }
        ctrl.selectAll()
        ctrl.setSelectedMath("\\alpha+b")
        return history
    }

    @Test fun editOfRecognizedFormulaRelearnsAndUndoTakesItBack() {
        val history = edit(MathOrigin("pix2text-mfr", "a+b"))
        history.undo()
        history.redo()
        assertEquals(
            listOf(
                Triple("pix2text-mfr", "a+b", "\\alpha+b"),
                Triple("pix2text-mfr", "\\alpha+b", "a+b"),
                Triple("pix2text-mfr", "a+b", "\\alpha+b"),
            ),
            calls,
        )
    }

    @Test fun editOfTypedFormulaTeachesNothing() {
        edit(null)
        assertEquals(emptyList<Triple<String, String, String>>(), calls)
    }
}
