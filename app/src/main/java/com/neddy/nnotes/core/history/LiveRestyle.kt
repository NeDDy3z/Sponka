package com.neddy.nnotes.core.history

import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.ConnectorItem
import com.neddy.nnotes.core.model.ShapeItem
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.shapes.Head
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolConfig
import com.neddy.nnotes.core.tools.ToolDefaults

/** A drawn shape's or connector's dashes, glow, fill and end heads (null when it has no open ends). */
data class ShapeLook(
    val dashLength: Double,
    val dashGap: Double,
    val neonStrength: Double,
    val fill: com.neddy.nnotes.core.model.Rgba?,
    val headStart: Head? = null,
    val headEnd: Head? = null,
)

/** A pen stroke's kind of pen and the style it was drawn with. */
data class PenLook(val tool: Tool, val config: ToolConfig) {
    /** This stroke as [pen] would have drawn it: that pen's nib, the stroke's own colour, width and effects. */
    fun asPen(pen: Tool): PenLook {
        if (pen == tool) return this
        val nib = ToolDefaults.configFor(pen)
        return PenLook(
            pen,
            config.copy(
                pressureEnabled = nib.pressureEnabled,
                pressureMinFactor = nib.pressureMinFactor,
                directionStrength = nib.directionStrength,
                speedStrength = nib.speedStrength,
                taperEnabled = nib.taperEnabled,
                taperMinFactor = nib.taperMinFactor,
                neon = config.neon && pen != Tool.DASHED,
            ),
        )
    }
}

/** Live restyle for the selection menu. Calls with [preview] skip history; the next call without
 * it records everything since as one undo step. */
class LiveRestyle<S>(private val read: (CanvasItem) -> S?, private val write: (CanvasItem, S) -> Unit) {
    private var baseline: Map<CanvasItem, S>? = null

    fun first(items: List<CanvasItem>): S? = items.firstNotNullOfOrNull { if (it.locked) null else read(it) }

    /** Apply [change] to [items]; returns the step to push once settled, or null. */
    fun apply(items: List<CanvasItem>, preview: Boolean, change: (S) -> S): Command? {
        val start = baseline ?: items.filter { !it.locked }.mapNotNull { i -> read(i)?.let { i to it } }.toMap()
        for (item in start.keys) {
            val now = read(item) ?: continue
            val next = change(now)
            if (next != now) write(item, next)
        }
        if (preview) {
            baseline = start
            return null
        }
        baseline = null
        val steps = start.mapNotNull { (item, before) -> read(item)?.takeIf { it != before }?.let { Triple(item, before, it) } }
        if (steps.isEmpty()) return null
        return object : Command {
            override fun redo() = steps.forEach { (item, _, after) -> write(item, after) }
            override fun undo() = steps.forEach { (item, before, _) -> write(item, before) }
            override fun touched(locate: (CanvasItem) -> com.neddy.nnotes.core.model.Page?) =
                steps.mapNotNull { (item, _, _) -> locate(item)?.let { it to item } }
        }
    }

    companion object {
        fun shapes() = LiveRestyle<ShapeLook>(
            read = { item ->
                when (item) {
                    is ShapeItem -> if (item.isFill || item.shape == com.neddy.nnotes.core.shapes.ShapeKind.GLYPHS) null
                        else ShapeLook(
                            item.dashLength, item.dashGap, item.neonStrength, item.fillRgba,
                            item.headStart.takeIf { item.shape.isOpen }, item.headEnd.takeIf { item.shape.isOpen },
                        )
                    is ConnectorItem -> ShapeLook(item.dashLength, item.dashGap, item.neonStrength, null, item.headStart, item.headEnd)
                    else -> null
                }
            },
            write = { item, look ->
                when (item) {
                    is ShapeItem -> {
                        item.dashLength = look.dashLength; item.dashGap = look.dashGap; item.neonStrength = look.neonStrength; item.fillRgba = look.fill
                        look.headStart?.let { item.headStart = it }
                        look.headEnd?.let { item.headEnd = it }
                    }
                    is ConnectorItem -> {
                        item.dashLength = look.dashLength; item.dashGap = look.dashGap; item.neonStrength = look.neonStrength
                        look.headStart?.let { item.headStart = it }
                        look.headEnd?.let { item.headEnd = it }
                    }
                    else -> {}
                }
            },
        )

        fun tables() = LiveRestyle<com.neddy.nnotes.core.model.TableLook>(
            read = { (it as? com.neddy.nnotes.core.model.TableItem)?.let(com.neddy.nnotes.core.model.TableLook::of) },
            write = { item, look -> look.applyTo(item as com.neddy.nnotes.core.model.TableItem) },
        )

        fun highlighters() = LiveRestyle<com.neddy.nnotes.core.tools.ToolConfig>(
            read = { item -> (item as? Stroke)?.takeIf { it.tool == Tool.HIGHLIGHTER }?.config },
            write = { item, config ->
                (item as Stroke).config = config
                item.invalidate()
            },
        )

        fun pens() = LiveRestyle<PenLook>(
            read = { item -> (item as? Stroke)?.takeIf { it.tool in Tool.PENS }?.let { PenLook(it.tool, it.config) } },
            write = { item, look ->
                (item as Stroke).tool = look.tool
                item.config = look.config
                item.invalidate()
            },
        )
    }
}
