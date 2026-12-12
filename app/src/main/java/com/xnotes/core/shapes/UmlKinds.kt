package com.xnotes.core.shapes

import com.xnotes.core.geometry.Flip
import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import kotlin.math.min

// The UML page's own symbols. Use case, node and state are chips of other kinds; these are the rest.

/** A class box: a header and [ShapeParams.n] rows, the label's first line in the header and each next line in a row. */
internal class UmlClassKind(id: String) : ShapeKind(id) {
    override val isClosed get() = true
    override val iconAspect get() = 0.9
    override val flips get() = Flip.NONE
    override val defaultN get() = 3
    override val nRange get() = 1..MAX_ROWS
    override val countKind get() = CountKind.ROWS

    override fun build(box: Rect, p: ShapeParams): ShapeGeometry {
        val n = p.n.coerceIn(1, MAX_ROWS)
        val step = box.h / (n + 1)
        val bands = (0..n).map { Rect(box.left, box.top + it * step, box.w, step) }
        val lines = (1..n).map { ShapePath.lines(listOf(Pt(box.left, bands[it].top), Pt(box.right, bands[it].top)), closed = false) }
        val pad = min(step, box.w) * 0.1
        val rows = bands.map { Rect(it.x + pad, it.y, (it.w - 2 * pad).coerceAtLeast(0.0), it.h) }
        return ShapeGeometry(
            listOf(ShapePath.rect(box), ShapePath(lines, PathRole.STROKE_ONLY)),
            emptyList(),
            boxConnections(box),
            ShapeKind.inset(box),
            rows,
        )
    }

    companion object {
        const val MAX_ROWS = 30
    }
}

/** A symbol drawn by [draw], glued at its side middles, its label in [text]. */
internal class UmlKind(
    id: String,
    override val iconAspect: Double,
    override val flips: Flip,
    private val text: (Rect) -> Rect,
    private val draw: (Rect) -> List<ShapePath>,
) : ShapeKind(id) {
    override val isClosed get() = true
    override val dragFlips get() = flips.and(Flip.X)
    override fun build(box: Rect, p: ShapeParams): ShapeGeometry = ShapeGeometry(draw(box), emptyList(), cardinalConnections(box), text(box))
}

internal object UmlKinds {

    val CLASS: ShapeKind = UmlClassKind("uml_class")

    /** A stick figure over its name. */
    val ACTOR: ShapeKind = UmlKind(
        "uml_actor", 0.6, Flip.NONE,
        text = { b -> Rect(b.left, b.top + 0.78 * b.h, b.w, 0.22 * b.h) },
    ) { b ->
        fun at(x: Double, y: Double) = Pt(b.left + x * b.w, b.top + y * b.h)
        val r = min(0.2 * b.w, 0.09 * b.h)
        val head = at(0.5, 0.0).let { Pt(it.x, it.y + r) }
        val neck = Pt(head.x, head.y + r)
        val hip = at(0.5, 0.5)
        listOf(
            ShapePath.ellipse(head.x, head.y, r, r),
            ShapePath(
                listOf(
                    ShapePath.lines(listOf(neck, hip), false),
                    ShapePath.lines(listOf(at(0.1, 0.3), at(0.9, 0.3)), false),
                    ShapePath.lines(listOf(at(0.15, 0.75), hip, at(0.85, 0.75)), false),
                ),
                PathRole.STROKE_ONLY,
            ),
        )
    }

    /** A folder: a tab on the top left over the body. */
    val PACKAGE: ShapeKind = UmlKind(
        "uml_package", 1.3, Flip.X,
        text = { b -> ShapeKind.inset(Rect(b.left, b.top + tab(b), b.w, b.h - tab(b))) },
    ) { b ->
        val t = tab(b)
        val tx = b.left + 0.4 * b.w
        listOf(
            ShapePath.polygon(listOf(b.topLeft, Pt(tx, b.top), Pt(tx, b.top + t), Pt(b.right, b.top + t), Pt(b.right, b.bottom), Pt(b.left, b.bottom))),
            ShapePath.polyline(listOf(Pt(b.left, b.top + t), Pt(tx, b.top + t))),
        )
    }

    /** A note: its top right corner folded down. */
    val NOTE: ShapeKind = UmlKind("uml_note", 1.2, Flip.X, text = { b -> ShapeKind.inset(b, 0.12) }) { b ->
        val f = 0.2 * min(b.w, b.h)
        listOf(
            ShapePath.polygon(listOf(b.topLeft, Pt(b.right - f, b.top), Pt(b.right, b.top + f), Pt(b.right, b.bottom), Pt(b.left, b.bottom))),
            ShapePath.polyline(listOf(Pt(b.right - f, b.top), Pt(b.right - f, b.top + f), Pt(b.right, b.top + f))),
        )
    }

    /** A component: a box with two small tabs across its left side. */
    val COMPONENT: ShapeKind = UmlKind(
        "uml_component", 1.4, Flip.X,
        text = { b -> ShapeKind.inset(Rect(b.left + 0.2 * b.w, b.top, 0.8 * b.w, b.h)) },
    ) { b ->
        val body = Rect(b.left + 0.1 * b.w, b.top, 0.9 * b.w, b.h)
        val tw = 0.2 * b.w
        val th = 0.15 * b.h
        listOf(
            ShapePath.rect(body),
            ShapePath.rect(Rect(b.left, b.top + 0.22 * b.h, tw, th)),
            ShapePath.rect(Rect(b.left, b.top + 0.63 * b.h, tw, th)),
        )
    }

    /** A lifeline: a head box and the dashed line down from it. */
    val LIFELINE: ShapeKind = UmlKind(
        "uml_lifeline", 0.5, Flip.NONE,
        text = { b -> ShapeKind.inset(Rect(b.left, b.top, b.w, head(b))) },
    ) { b ->
        val h = head(b)
        listOf(
            ShapePath.rect(Rect(b.left, b.top, b.w, h)),
            ShapePath.polyline(listOf(Pt(b.centerX, b.top + h), Pt(b.centerX, b.bottom)), PathRole.HIDDEN),
        )
    }

    private fun tab(b: Rect) = 0.18 * b.h

    private fun head(b: Rect) = min(0.2 * b.h, b.w * 0.6)

    val all: List<ShapeKind> = listOf(CLASS, ACTOR, PACKAGE, NOTE, COMPONENT, LIFELINE)
}
