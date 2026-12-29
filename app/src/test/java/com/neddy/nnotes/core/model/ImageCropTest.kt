package com.neddy.nnotes.core.model

import com.neddy.nnotes.core.geometry.Flip
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.history.ReplaceImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageCropTest {

    private fun picture(orientation: Int = 0, flip: Flip = Flip.NONE, angle: Double = 0.0) =
        ImageItem(ImageData(java.io.File("p"), 100, 200), Rect(0.0, 0.0, 100.0, 200.0), orientation, angle, flip)

    private val bottomHalfOfLeft = Rect.ltrb(0.25, 0.5, 0.75, 1.0)

    @Test fun anUprightPictureCropsTheSamePixelsItShows() {
        assertEquals(Rect.ltrb(25.0, 100.0, 75.0, 200.0), ImageCrop.sourceRect(picture(), 100, 200, bottomHalfOfLeft))
    }

    @Test fun aTurnedPictureCropsInItsOwnFrame() {
        // Turned a quarter clockwise, the picture's bottom shows on the box's left.
        assertEquals(Rect.ltrb(0.0, 100.0, 100.0, 200.0), ImageCrop.sourceRect(picture(orientation = 90), 100, 200, Rect.ltrb(0.0, 0.0, 0.5, 1.0)))
        assertEquals(Rect.ltrb(0.0, 0.0, 100.0, 100.0), ImageCrop.sourceRect(picture(orientation = 270), 100, 200, Rect.ltrb(0.0, 0.0, 0.5, 1.0)))
        assertEquals(Rect.ltrb(25.0, 0.0, 75.0, 100.0), ImageCrop.sourceRect(picture(orientation = 180), 100, 200, bottomHalfOfLeft))
    }

    @Test fun aMirroredPictureCropsWhatShowsWhereItShows() {
        assertEquals(Rect.ltrb(50.0, 0.0, 100.0, 200.0), ImageCrop.sourceRect(picture(flip = Flip.X), 100, 200, Rect.ltrb(0.0, 0.0, 0.5, 1.0)))
        assertEquals(Rect.ltrb(0.0, 0.0, 100.0, 100.0), ImageCrop.sourceRect(picture(flip = Flip.Y), 100, 200, Rect.ltrb(0.0, 0.5, 1.0, 1.0)))
    }

    @Test fun theBoxShrinksToThePartAndKeepsItsTurn() {
        assertEquals(Rect(25.0, 100.0, 50.0, 100.0), ImageCrop.croppedRect(picture(), bottomHalfOfLeft))
        // A quarter turn clockwise carries the part's offset below the centre over to its left.
        val turned = ImageCrop.croppedRect(picture(angle = Math.PI / 2), bottomHalfOfLeft)
        assertEquals(-25.0, turned.x, 1e-9)
        assertEquals(50.0, turned.y, 1e-9)
        assertEquals(50.0, turned.w, 1e-9)
        assertEquals(100.0, turned.h, 1e-9)
    }

    private fun assertPt(x: Double, y: Double, p: Pt) {
        assertEquals(x, p.x, 1e-9)
        assertEquals(y, p.y, 1e-9)
    }

    @Test fun anOutlineLandsOnThePixelsItWasDrawnOver() {
        val corner = listOf(Pt(0.25, 0.0))
        assertPt(25.0, 0.0, ImageCrop.sourceOutline(picture(), 100, 200, corner).single())
        assertPt(75.0, 0.0, ImageCrop.sourceOutline(picture(flip = Flip.X), 100, 200, corner).single())
        // Turned a quarter clockwise, the box's top edge is the picture's left one, bottom first.
        assertPt(0.0, 150.0, ImageCrop.sourceOutline(picture(orientation = 90), 100, 200, corner).single())
        val part = picture().also { it.part = Rect.ltrb(0.5, 0.5, 1.0, 1.0) }
        assertPt(62.5, 100.0, ImageCrop.sourceOutline(part, 100, 200, corner).single())
    }

    @Test fun anOutlineStaysInsideThePartCutForIt() {
        for (o in listOf(0, 90, 180, 270)) for (f in listOf(Flip.NONE, Flip.X, Flip.Y)) {
            val item = picture(orientation = o, flip = f)
            val r = ImageCrop.sourceRect(item, 100, 200, bottomHalfOfLeft)
            for (p in ImageCrop.sourceOutline(item, 100, 200, ImageCrop.ellipse(bottomHalfOfLeft))) {
                assertTrue("$o $f $p", p.x in r.left - 1e-9..r.right + 1e-9 && p.y in r.top - 1e-9..r.bottom + 1e-9)
            }
        }
    }

    @Test fun aShakyLoopComesOutSmoothAndClosed() {
        val circle = (0..200).map { val a = 2 * Math.PI * it / 200; val r = 100.0 + if (it % 2 == 0) 1.0 else -1.0; Pt(r * Math.cos(a), r * Math.sin(a)) }
        val loop = ImageCrop.smoothLoop(circle, 3.0)
        for (p in loop) assertEquals(100.0, Math.hypot(p.x, p.y), 6.0)
        val longest = loop.indices.maxOf { loop[it].distanceTo(loop[(it + 1) % loop.size]) }
        assertTrue("a gap of $longest", longest < 20.0)
    }

    @Test fun aLoopClosedNearItsStartMeetsItWithoutAKnot() {
        val square = listOf(Pt(0.0, 0.0), Pt(100.0, 0.0), Pt(100.0, 100.0), Pt(0.0, 100.0), Pt(0.0, 9.0))
        assertEquals(ImageCrop.smoothLoop(square.dropLast(1), 3.0), ImageCrop.smoothLoop(square, 3.0))
    }

    @Test fun aStraightDragIsNoLoop() {
        assertTrue(ImageCrop.smoothLoop((0..50).map { Pt(it.toDouble(), 0.0) }, 3.0).isEmpty())
    }

    @Test fun theWholePictureIsNothingToCrop() {
        assertTrue(ImageCrop.isWhole(Rect.ltrb(0.0, 0.0, 1.0, 1.0)))
        assertFalse(ImageCrop.isWhole(bottomHalfOfLeft))
    }

    @Test fun aGifKeepsItsFileAndShowsThePartOfIt() {
        val gif = picture()
        val file = gif.image
        fun crop(f: Rect) = ReplaceImage(gif, file to gif.rect, file to ImageCrop.croppedRect(gif, f), ImageCrop.partOf(gif, f)).also { it.redo() }
        crop(bottomHalfOfLeft)
        assertEquals(Rect.ltrb(0.25, 0.5, 0.75, 1.0), gif.part)
        val again = crop(Rect.ltrb(0.5, 0.0, 1.0, 1.0))
        assertEquals(Rect.ltrb(0.5, 0.5, 0.75, 1.0), gif.part)
        assertEquals(Rect(50.0, 100.0, 25.0, 100.0), gif.rect)
        again.undo()
        assertEquals(Rect.ltrb(0.25, 0.5, 0.75, 1.0), gif.part)
        assertSame(file, gif.image)
    }
}
