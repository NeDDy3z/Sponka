package com.neddy.nnotes.core.shapes

import com.neddy.nnotes.core.geometry.Flip
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.vector.VectorContour
import com.neddy.nnotes.core.vector.VectorSeg
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// The Circuits & logic page. Each symbol runs its leads out to the box's edge, where connectors
// glue (its terminals), so wires snap to the ends of the leads.

private val LEFT = Pt(-1.0, 0.0)
private val RIGHT = Pt(1.0, 0.0)
private val UP = Pt(0.0, -1.0)
private val DOWN = Pt(0.0, 1.0)

/** A point at shares [x], [y] of [b]. */
private fun Rect.at(x: Double, y: Double) = Pt(left + x * w, top + y * h)

private fun seg(vararg points: Pt) = ShapePath.lines(points.toList(), closed = false)

private fun strokes(vararg contours: VectorContour) = ShapePath(contours.toList(), PathRole.STROKE_ONLY)

/** A symbol: [draw] gives its paths and [terminals] its lead ends with the way each faces, both for the box. */
internal class CircuitKind(
    id: String,
    override val iconAspect: Double,
    override val flips: Flip,
    private val terminals: (Rect) -> List<Pair<Pt, Pt>>,
    private val text: (Rect) -> Rect = { b -> Rect(b.left, b.top - 0.6 * b.h, b.w, 0.6 * b.h) },
    private val draw: (Rect) -> List<ShapePath>,
) : ShapeKind(id) {
    override val isClosed get() = true
    override val dragFlips get() = flips.and(Flip.X)
    override fun build(box: Rect, p: ShapeParams): ShapeGeometry =
        ShapeGeometry(draw(box), emptyList(), terminals(box).map { (at, out) -> ConnectionPoint(at, listOf(out)) }, text(box))
}

internal object CircuitKinds {

    /** Leads in from the left and out to the right along the middle. */
    private val twoEnds: (Rect) -> List<Pair<Pt, Pt>> = { b -> listOf(b.at(0.0, 0.5) to LEFT, b.at(1.0, 0.5) to RIGHT) }

    /** The two leads of a symbol whose body spans [from] to [to] across the middle. */
    private fun leads(b: Rect, from: Double, to: Double) = listOf(seg(b.at(0.0, 0.5), b.at(from, 0.5)), seg(b.at(to, 0.5), b.at(1.0, 0.5)))

    /** A small open arrowhead at [tip] pointing along unit [dir]. */
    private fun chevron(tip: Pt, dir: Pt, size: Double): VectorContour {
        val back = tip - dir * size
        val n = dir.perp() * (size * 0.5)
        return seg(back + n, tip, back - n)
    }

    /** [humps] half-ellipses from [from] to [to] along a line, bulging toward [side]. */
    private fun humps(from: Pt, to: Pt, humps: Int, depth: Double, side: Pt): VectorContour {
        val d = (to - from) * (1.0 / humps)
        val half = d.length() / 2.0
        val horizontal = abs(d.x) > abs(d.y)
        val segs = (0 until humps).flatMap { i ->
            val c = from + d * (i + 0.5)
            if (horizontal) arcSegments(c, half, depth, PI, if (side.y < 0) PI else -PI)
            else arcSegments(c, depth, half, -PI / 2.0, if (side.x < 0) -PI else PI)
        }
        return VectorContour(from, segs, false)
    }

    private fun bubble(c: Pt, r: Double) = ShapePath.ellipse(c.x, c.y, r, r)

    val RESISTOR: ShapeKind = CircuitKind("circuit_resistor", 3.0, Flip.NONE, twoEnds) { b ->
        val zig = (0..12).map { i -> b.at(0.2 + 0.05 * i, if (i == 0 || i == 12) 0.5 else if (i % 2 == 1) 0.15 else 0.85) }
        listOf(ShapePath(leads(b, 0.2, 0.8) + ShapePath.lines(zig, false), PathRole.STROKE_ONLY))
    }

    val CAPACITOR: ShapeKind = CircuitKind("circuit_capacitor", 2.0, Flip.NONE, twoEnds) { b ->
        listOf(ShapePath(leads(b, 0.44, 0.56) + seg(b.at(0.44, 0.05), b.at(0.44, 0.95)) + seg(b.at(0.56, 0.05), b.at(0.56, 0.95)), PathRole.STROKE_ONLY))
    }

    val INDUCTOR: ShapeKind = CircuitKind("circuit_inductor", 3.0, Flip.Y, twoEnds) { b ->
        listOf(ShapePath(leads(b, 0.2, 0.8) + humps(b.at(0.2, 0.5), b.at(0.8, 0.5), 4, 0.4 * b.h, UP), PathRole.STROKE_ONLY))
    }

    val DIODE: ShapeKind = CircuitKind("circuit_diode", 2.5, Flip.X, twoEnds) { b ->
        listOf(
            ShapePath.polygon(listOf(b.at(0.35, 0.1), b.at(0.65, 0.5), b.at(0.35, 0.9))),
            ShapePath(leads(b, 0.35, 0.65) + seg(b.at(0.65, 0.1), b.at(0.65, 0.9)), PathRole.STROKE_ONLY),
        )
    }

    val LED: ShapeKind = CircuitKind(
        "circuit_led", 2.0, Flip.X,
        terminals = { b -> listOf(b.at(0.0, 0.65) to LEFT, b.at(1.0, 0.65) to RIGHT) },
    ) { b ->
        val size = 0.12 * b.h
        val dir = Pt(0.6, -1.0).normalized()
        val arrows = listOf(b.at(0.45, 0.3), b.at(0.6, 0.3)).flatMap { from ->
            val tip = from + dir * (0.3 * b.h)
            listOf(seg(from, tip), chevron(tip, dir, size))
        }
        listOf(
            ShapePath.polygon(listOf(b.at(0.35, 0.35), b.at(0.65, 0.65), b.at(0.35, 0.95))),
            ShapePath(
                listOf(seg(b.at(0.0, 0.65), b.at(0.35, 0.65)), seg(b.at(0.65, 0.65), b.at(1.0, 0.65)), seg(b.at(0.65, 0.35), b.at(0.65, 0.95))) + arrows,
                PathRole.STROKE_ONLY,
            ),
        )
    }

    val DC_SOURCE: ShapeKind = CircuitKind("circuit_dc_source", 2.0, Flip.X, twoEnds) { b ->
        listOf(ShapePath(leads(b, 0.45, 0.55) + seg(b.at(0.45, 0.05), b.at(0.45, 0.95)) + seg(b.at(0.55, 0.3), b.at(0.55, 0.7)), PathRole.STROKE_ONLY))
    }

    val AC_SOURCE: ShapeKind = CircuitKind(
        "circuit_ac_source", 2.0, Flip.NONE, twoEnds,
        text = { b -> ShapeKind.inset(Rect(b.centerX - 0.3 * b.h, b.top, 0.6 * b.h, b.h)) },
    ) { b ->
        val r = min(b.w, b.h) * 0.45
        val c = b.center
        val wave = (0..24).map { i -> Pt(c.x - 0.6 * r + 1.2 * r * i / 24.0, c.y - 0.3 * r * sin(2 * PI * i / 24.0)) }
        listOf(
            ShapePath.ellipse(c.x, c.y, r, r),
            ShapePath(listOf(seg(b.at(0.0, 0.5), Pt(c.x - r, c.y)), seg(Pt(c.x + r, c.y), b.at(1.0, 0.5)), ShapePath.lines(wave, false)), PathRole.STROKE_ONLY),
        )
    }

    val FUSE: ShapeKind = CircuitKind("circuit_fuse", 3.0, Flip.NONE, twoEnds) { b ->
        listOf(ShapePath.rect(Rect(b.left + 0.25 * b.w, b.top + 0.25 * b.h, 0.5 * b.w, 0.5 * b.h)), strokes(seg(b.at(0.0, 0.5), b.at(1.0, 0.5))))
    }

    /** A coil: loops wound along the line. */
    val COIL: ShapeKind = CircuitKind("circuit_coil", 3.0, Flip.Y, twoEnds) { b ->
        val loops = 4
        val steps = loops * 24
        val pts = (0..steps).map { i ->
            val t = 2 * PI * loops * i / steps
            // Moving back faster than it moves on, near the top of each turn, is what closes a loop.
            b.at(0.2 + 0.6 * i / steps + 0.05 * (cos(t) - 1.0), 0.5 - 0.35 * sin(t))
        }
        listOf(ShapePath(leads(b, 0.2, 0.8) + ShapePath.lines(pts, false), PathRole.STROKE_ONLY))
    }

    val TRANSFORMER: ShapeKind = CircuitKind(
        "circuit_transformer", 1.0, Flip.NONE,
        terminals = { b -> listOf(b.at(0.0, 0.15) to LEFT, b.at(0.0, 0.85) to LEFT, b.at(1.0, 0.15) to RIGHT, b.at(1.0, 0.85) to RIGHT) },
        text = { b -> Rect(b.left, b.top - 0.3 * b.h, b.w, 0.3 * b.h) },
    ) { b ->
        listOf(
            strokes(
                seg(b.at(0.0, 0.15), b.at(0.35, 0.15)), seg(b.at(0.0, 0.85), b.at(0.35, 0.85)),
                seg(b.at(0.65, 0.15), b.at(1.0, 0.15)), seg(b.at(0.65, 0.85), b.at(1.0, 0.85)),
                humps(b.at(0.35, 0.15), b.at(0.35, 0.85), 4, 0.1 * b.w, LEFT),
                humps(b.at(0.65, 0.15), b.at(0.65, 0.85), 4, 0.1 * b.w, RIGHT),
                seg(b.at(0.47, 0.1), b.at(0.47, 0.9)), seg(b.at(0.53, 0.1), b.at(0.53, 0.9)),
            ),
        )
    }

    /** An NPN transistor: base from the left, collector up, emitter down with its arrow. */
    val TRANSISTOR: ShapeKind = CircuitKind(
        "circuit_transistor", 1.0, Flip.X,
        terminals = { b -> listOf(b.at(0.0, 0.5) to LEFT, b.at(0.7, 0.0) to UP, b.at(0.7, 1.0) to DOWN) },
        text = { b -> Rect(b.left, b.top - 0.3 * b.h, b.w, 0.3 * b.h) },
    ) { b ->
        val from = b.at(0.38, 0.62)
        val knee = b.at(0.7, 0.82)
        val dir = (knee - from).normalized()
        listOf(
            ShapePath.ellipse(b.left + 0.55 * b.w, b.centerY, 0.4 * b.w, 0.4 * b.h),
            strokes(
                seg(b.at(0.0, 0.5), b.at(0.38, 0.5)),
                seg(b.at(0.38, 0.25), b.at(0.38, 0.75)),
                seg(b.at(0.38, 0.38), b.at(0.7, 0.18), b.at(0.7, 0.0)),
                seg(from, knee, b.at(0.7, 1.0)),
                chevron(from + (knee - from) * 0.8, dir, 0.12 * min(b.w, b.h)),
            ),
        )
    }

    val REGULATOR: ShapeKind = CircuitKind(
        "circuit_regulator", 1.6, Flip.X,
        terminals = { b -> listOf(b.at(0.0, 0.5) to LEFT, b.at(1.0, 0.5) to RIGHT, b.at(0.5, 1.0) to DOWN) },
        text = { b -> ShapeKind.inset(Rect(b.left + 0.2 * b.w, b.top + 0.15 * b.h, 0.6 * b.w, 0.7 * b.h)) },
    ) { b ->
        listOf(
            ShapePath.rect(Rect(b.left + 0.2 * b.w, b.top + 0.15 * b.h, 0.6 * b.w, 0.7 * b.h)),
            strokes(seg(b.at(0.0, 0.5), b.at(0.2, 0.5)), seg(b.at(0.8, 0.5), b.at(1.0, 0.5)), seg(b.at(0.5, 0.85), b.at(0.5, 1.0))),
        )
    }

    /** Ground: a lead down from the top onto three shrinking bars. */
    val GROUND: ShapeKind = CircuitKind(
        "circuit_ground", 1.0, Flip.NONE,
        terminals = { b -> listOf(b.at(0.5, 0.0) to UP) },
        text = { b -> Rect(b.left, b.bottom, b.w, 0.3 * b.h) },
    ) { b ->
        listOf(
            strokes(
                seg(b.at(0.5, 0.0), b.at(0.5, 0.4)),
                seg(b.at(0.0, 0.4), b.at(1.0, 0.4)), seg(b.at(0.18, 0.7), b.at(0.82, 0.7)), seg(b.at(0.36, 1.0), b.at(0.64, 1.0)),
            ),
        )
    }

    val IMPEDANCE: ShapeKind = CircuitKind(
        "circuit_impedance", 3.0, Flip.NONE, twoEnds,
        text = { b -> ShapeKind.inset(Rect(b.left + 0.15 * b.w, b.top + 0.1 * b.h, 0.7 * b.w, 0.8 * b.h)) },
    ) { b ->
        listOf(ShapePath.rect(Rect(b.left + 0.15 * b.w, b.top + 0.1 * b.h, 0.7 * b.w, 0.8 * b.h)), ShapePath(leads(b, 0.15, 0.85), PathRole.STROKE_ONLY))
    }

    /** A source: a circle, or a diamond when [controlled], around its [mark], which is drawn for a centre and radius. */
    private fun source(id: String, controlled: Boolean, mark: (Pt, Double) -> List<VectorContour>) =
        CircuitKind(id, 1.25, Flip.X, twoEnds) { b ->
            val r = min(0.4 * b.w, 0.5 * b.h)
            val c = b.center
            val left = c + LEFT * r
            val right = c + RIGHT * r
            listOf(
                if (controlled) ShapePath.polygon(listOf(left, c + UP * r, right, c + DOWN * r)) else ShapePath.ellipse(c.x, c.y, r, r),
                ShapePath(listOf(seg(b.at(0.0, 0.5), left), seg(right, b.at(1.0, 0.5))) + mark(c, r), PathRole.STROKE_ONLY),
            )
        }

    /** Plus on the left, minus on the right, the way round DC_SOURCE has them. */
    private fun plusMinus(c: Pt, r: Double): List<VectorContour> {
        val plus = c + LEFT * (0.38 * r)
        val minus = c + RIGHT * (0.38 * r)
        val arm = 0.2 * r
        return listOf(
            seg(plus + LEFT * arm, plus + RIGHT * arm), seg(plus + UP * arm, plus + DOWN * arm),
            seg(minus + LEFT * arm, minus + RIGHT * arm),
        )
    }

    private fun currentArrow(c: Pt, r: Double): List<VectorContour> {
        val tip = c + RIGHT * (0.55 * r)
        return listOf(seg(c + LEFT * (0.55 * r), tip), chevron(tip, RIGHT, 0.4 * r))
    }

    val VOLTAGE_SOURCE: ShapeKind = source("circuit_voltage_source", false, ::plusMinus)
    val CURRENT_SOURCE: ShapeKind = source("circuit_current_source", false, ::currentArrow)
    val CONTROLLED_VOLTAGE_SOURCE: ShapeKind = source("circuit_controlled_voltage_source", true, ::plusMinus)
    val CONTROLLED_CURRENT_SOURCE: ShapeKind = source("circuit_controlled_current_source", true, ::currentArrow)

    // --- logic gates: inputs on the left at 0.3 and 0.7 of the height, output on the right ---

    private val gateEnds: (Rect) -> List<Pair<Pt, Pt>> =
        { b -> listOf(b.at(0.0, 0.3) to LEFT, b.at(0.0, 0.7) to LEFT, b.at(1.0, 0.5) to RIGHT) }

    private val gateText: (Rect) -> Rect = { b -> Rect(b.left + 0.25 * b.w, b.top + 0.25 * b.h, 0.4 * b.w, 0.5 * b.h) }

    private fun bubbleRadius(b: Rect) = 0.07 * b.h

    private fun andBody(b: Rect, end: Double): VectorContour {
        val c = b.at(end - 0.25, 0.5)
        return VectorContour(
            b.at(0.2, 0.1),
            listOf(VectorSeg.Line(b.at(end - 0.25, 0.1))) + arcSegments(c, 0.25 * b.w, 0.4 * b.h, -PI / 2.0, PI) +
                VectorSeg.Line(b.at(0.2, 0.9)),
            closed = true,
        )
    }

    private fun orBody(b: Rect, end: Double): VectorContour = VectorContour(
        b.at(0.15, 0.1),
        listOf(
            VectorSeg.Cubic(b.at(0.5, 0.1), b.at(end - 0.1, 0.3), b.at(end, 0.5)),
            VectorSeg.Cubic(b.at(end - 0.1, 0.7), b.at(0.5, 0.9), b.at(0.15, 0.9)),
            VectorSeg.Cubic(b.at(0.3, 0.7), b.at(0.3, 0.3), b.at(0.15, 0.1)),
        ),
        closed = true,
    )

    /** A gate: its [body] reaching to [end] of the width, a bubble after it when [inverted], its leads in to [inX]. */
    private fun gate(id: String, inverted: Boolean, inX: Double, body: (Rect, Double) -> VectorContour, extra: (Rect) -> List<VectorContour> = { emptyList() }) =
        CircuitKind(id, 1.4, Flip.X, gateEnds, gateText) { b ->
            val r = bubbleRadius(b)
            val end = if (inverted) 0.8 - 2 * r / b.w else 0.8
            val out = if (inverted) end + 2 * r / b.w else end
            listOfNotNull(
                ShapePath(listOf(body(b, end))),
                if (inverted) bubble(b.at(end, 0.5) + Pt(r, 0.0), r) else null,
                ShapePath(listOf(seg(b.at(0.0, 0.3), b.at(inX, 0.3)), seg(b.at(0.0, 0.7), b.at(inX, 0.7)), seg(b.at(out, 0.5), b.at(1.0, 0.5))) + extra(b), PathRole.STROKE_ONLY),
            )
        }

    // Where the OR body's back curve crosses the input lines.
    private const val OR_BACK = 0.235

    val AND: ShapeKind = gate("logic_and", false, 0.2, ::andBody)
    val NAND: ShapeKind = gate("logic_nand", true, 0.2, ::andBody)
    val OR: ShapeKind = gate("logic_or", false, OR_BACK, ::orBody)
    val NOR: ShapeKind = gate("logic_nor", true, OR_BACK, ::orBody)
    val XOR: ShapeKind = gate("logic_xor", false, OR_BACK - 0.07, ::orBody) { b ->
        listOf(VectorContour(b.at(0.08, 0.1), listOf(VectorSeg.Cubic(b.at(0.23, 0.3), b.at(0.23, 0.7), b.at(0.08, 0.9))), false))
    }

    val NOT: ShapeKind = CircuitKind(
        "logic_not", 1.4, Flip.X,
        terminals = { b -> listOf(b.at(0.0, 0.5) to LEFT, b.at(1.0, 0.5) to RIGHT) },
        text = { b -> Rect(b.left + 0.22 * b.w, b.top + 0.3 * b.h, 0.3 * b.w, 0.4 * b.h) },
    ) { b ->
        val r = bubbleRadius(b)
        val tip = b.at(0.72, 0.5)
        listOf(
            ShapePath.polygon(listOf(b.at(0.2, 0.1), tip, b.at(0.2, 0.9))),
            bubble(tip + Pt(r, 0.0), r),
            strokes(seg(b.at(0.0, 0.5), b.at(0.2, 0.5)), seg(tip + Pt(2 * r, 0.0), b.at(1.0, 0.5))),
        )
    }

    val all: List<ShapeKind> = listOf(
        RESISTOR, CAPACITOR, INDUCTOR, DIODE, LED, DC_SOURCE, AC_SOURCE, FUSE, COIL, TRANSFORMER, TRANSISTOR, REGULATOR,
        GROUND, IMPEDANCE, VOLTAGE_SOURCE, CURRENT_SOURCE, CONTROLLED_VOLTAGE_SOURCE, CONTROLLED_CURRENT_SOURCE,
        AND, NAND, OR, NOR, XOR, NOT,
    )
}
