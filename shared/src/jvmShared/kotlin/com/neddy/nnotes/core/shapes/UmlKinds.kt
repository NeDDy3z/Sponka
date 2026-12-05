package com.neddy.nnotes.core.shapes

import com.neddy.nnotes.core.geometry.Flip
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import kotlin.math.min
import kotlin.math.sqrt

// The UML page's own symbols. Object is a chip of the rectangle; these are the rest.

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

/**
 * A symbol drawn by [draw] from its box and knob value, glued at its side middles, its label in
 * [text]. [perfect] is the width-to-height the Perfect switch draws it at.
 */
internal class UmlKind(
    id: String,
    override val iconAspect: Double,
    override val flips: Flip,
    private val perfect: Double = 1.0,
    override val defaultAdj: DoubleArray = DoubleArray(0),
    knob: KnobDef? = null,
    private val text: (Rect, Double) -> Rect,
    private val draw: (Rect, Double) -> List<ShapePath>,
) : ShapeKind(id) {
    override val isClosed get() = true
    override val dragFlips get() = flips.and(Flip.X)
    override val knobs = listOfNotNull(knob)
    override fun perfectAspect(n: Int) = perfect
    override fun build(box: Rect, p: ShapeParams): ShapeGeometry {
        val a = if (defaultAdj.isEmpty()) 0.0 else adjOf(p.adj, 0)
        return ShapeGeometry(draw(box, a), emptyList(), cardinalConnections(box), text(box, a))
    }
}

internal object UmlKinds {

    val CLASS: ShapeKind = UmlClassKind("uml_class")

    /** A stick figure over its name. */
    val ACTOR: ShapeKind = UmlKind(
        "uml_actor", 0.6, Flip.NONE, perfect = 0.5,
        text = { b, _ -> Rect(b.left, b.top + 0.78 * b.h, b.w, 0.22 * b.h) },
    ) { b, _ ->
        fun at(x: Double, y: Double) = Pt(b.left + x * b.w, b.top + y * b.h)
        val r = min(0.2 * b.w, 0.09 * b.h)
        val head = Pt(b.centerX, b.top + r)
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

    /** The module's tabs: as wide as the knob's share of the box height, so widening the box never stretches them. */
    private fun moduleTab(b: Rect, a: Double) = (a * b.h).coerceIn(0.0, 0.8 * b.w)

    /** A module: a box with two small tabs across its left side, the knob setting how wide they are. */
    val MODULE: ShapeKind = UmlKind(
        "uml_module", 1.4, Flip.X,
        defaultAdj = doubleArrayOf(0.3),
        knob = KnobDef(
            position = { b, adj, _ -> Pt(b.left + moduleTab(b, adj.getOrNull(0) ?: 0.3), b.top + 0.295 * b.h) },
            drag = { to, b, _, _ -> doubleArrayOf(if (b.h > 0.0) ((to.x - b.left).coerceIn(0.0, 0.8 * b.w) / b.h).coerceIn(0.1, 2.0) else 0.3) },
        ),
        text = { b, a -> moduleTab(b, a).let { t -> ShapeKind.inset(Rect(b.left + t, b.top, (b.w - t).coerceAtLeast(0.0), b.h)) } },
    ) { b, a ->
        val tw = moduleTab(b, a)
        val th = 0.15 * b.h
        listOf(
            ShapePath.rect(Rect(b.left + tw / 2.0, b.top, b.w - tw / 2.0, b.h)),
            ShapePath.rect(Rect(b.left, b.top + 0.22 * b.h, tw, th)),
            ShapePath.rect(Rect(b.left, b.top + 0.63 * b.h, tw, th)),
        )
    }

    private fun tabHeight(b: Rect) = 0.18 * b.h

    /** A folder: a tab on the top left over the body, the knob setting the tab's width. */
    val PACKAGE: ShapeKind = UmlKind(
        "uml_package", 1.3, Flip.X,
        defaultAdj = doubleArrayOf(0.4),
        knob = shareKnob { b, a -> Pt(b.left + a * b.w, b.top) },
        text = { b, _ -> ShapeKind.inset(Rect(b.left, b.top + tabHeight(b), b.w, b.h - tabHeight(b))) },
    ) { b, a ->
        val t = tabHeight(b)
        val tx = b.left + a.coerceIn(0.1, 0.9) * b.w
        listOf(
            ShapePath.polygon(listOf(b.topLeft, Pt(tx, b.top), Pt(tx, b.top + t), Pt(b.right, b.top + t), Pt(b.right, b.bottom), Pt(b.left, b.bottom))),
            ShapePath.polyline(listOf(Pt(b.left, b.top + t), Pt(tx, b.top + t))),
        )
    }

    private fun lifelineHead(b: Rect) = min(0.2 * b.h, b.w * 0.6)

    /** Where a lifeline's dashed line ends: the knob's share of the box height, never above the head. */
    private fun lifelineEnd(b: Rect, a: Double) = b.top + a.coerceIn(0.0, 1.0) * b.h

    /** A lifeline: a head box and the dashed line down from it, the knob at the line's end setting how far it runs. */
    val LIFELINE: ShapeKind = UmlKind(
        "uml_lifeline", 0.5, Flip.NONE, perfect = 0.5,
        defaultAdj = doubleArrayOf(1.0),
        knob = KnobDef(
            position = { b, adj, _ -> Pt(b.centerX, lifelineEnd(b, adj.getOrNull(0) ?: 1.0).coerceAtLeast(b.top + lifelineHead(b))) },
            drag = { to, b, _, _ ->
                val min = if (b.h > 0.0) lifelineHead(b) / b.h else 0.0
                doubleArrayOf(if (b.h > 0.0) ((to.y - b.top) / b.h).coerceIn(min, 1.0) else 1.0)
            },
        ),
        text = { b, _ -> ShapeKind.inset(Rect(b.left, b.top, b.w, lifelineHead(b))) },
    ) { b, a ->
        val h = lifelineHead(b)
        listOf(
            ShapePath.rect(Rect(b.left, b.top, b.w, h)),
            ShapePath.polyline(listOf(Pt(b.centerX, b.top + h), Pt(b.centerX, lifelineEnd(b, a).coerceAtLeast(b.top + h))), PathRole.HIDDEN),
        )
    }

    /** A use case: an oval, which Perfect keeps wider than tall. */
    val USE_CASE: ShapeKind = UmlKind(
        "uml_use_case", 1.6, Flip.NONE, perfect = 1.6,
        // The biggest box inside an ellipse is the one inscribed at 45 degrees.
        text = { b, _ -> (1.0 / sqrt(2.0)).let { k -> Rect(b.centerX - b.w / 2.0 * k, b.centerY - b.h / 2.0 * k, b.w * k, b.h * k) } },
    ) { b, _ -> listOf(ShapePath.ellipse(b.centerX, b.centerY, b.w / 2.0, b.h / 2.0)) }

    private fun frameTab(b: Rect) = min(0.15 * b.h, b.w)

    /** A frame: a box with a name tab cut in its top left corner, the knob setting the tab's width. */
    val FRAME: ShapeKind = UmlKind(
        "uml_frame", 1.4, Flip.NONE,
        defaultAdj = doubleArrayOf(0.35),
        knob = shareKnob { b, a -> Pt(b.left + a * b.w, b.top + frameTab(b) * 0.6) },
        text = { b, a -> Rect(b.left, b.top, (a.coerceIn(0.1, 0.9) * b.w - frameTab(b) * 0.4).coerceAtLeast(0.0), frameTab(b)) },
    ) { b, a ->
        val th = frameTab(b)
        val tx = b.left + a.coerceIn(0.1, 0.9) * b.w
        listOf(
            ShapePath.rect(b),
            ShapePath.polyline(listOf(Pt(b.left, b.top + th), Pt(tx - 0.4 * th, b.top + th), Pt(tx, b.top + 0.6 * th), Pt(tx, b.top))),
        )
    }

    /** An activation bar: a thin upright box on a lifeline. */
    val ACTIVATION: ShapeKind = UmlKind(
        "uml_activation", 0.25, Flip.NONE, perfect = 0.2,
        text = { b, _ -> ShapeKind.inset(b) },
    ) { b, _ -> listOf(ShapePath.rect(b)) }

    /** A note: its top right corner folded down. */
    val NOTE: ShapeKind = UmlKind("uml_note", 1.2, Flip.X, text = { b, _ -> ShapeKind.inset(b, 0.12) }) { b, _ ->
        val f = 0.2 * min(b.w, b.h)
        listOf(
            ShapePath.polygon(listOf(b.topLeft, Pt(b.right - f, b.top), Pt(b.right, b.top + f), Pt(b.right, b.bottom), Pt(b.left, b.bottom))),
            ShapePath.polyline(listOf(Pt(b.right - f, b.top), Pt(b.right - f, b.top + f), Pt(b.right, b.top + f))),
        )
    }

    /** A knob that slides along the top, its value the share of the box width it sits at. */
    private fun shareKnob(at: (Rect, Double) -> Pt) = KnobDef(
        position = { b, adj, _ -> at(b, (adj.getOrNull(0) ?: 0.4).coerceIn(0.1, 0.9)) },
        drag = { to, b, _, _ -> doubleArrayOf(if (b.w > 0.0) ((to.x - b.left) / b.w).coerceIn(0.1, 0.9) else 0.4) },
    )

    val all: List<ShapeKind> = listOf(CLASS, ACTOR, MODULE, PACKAGE, LIFELINE, USE_CASE, FRAME, ACTIVATION, NOTE)
}
