package com.neddy.nnotes.format

import com.neddy.nnotes.core.model.Layer
import com.neddy.nnotes.core.model.LayerStack
import kotlin.math.roundToInt

/** The manifest's "layers", "active_layer" and "pdf_hidden" keys, shared by notes and canvases. Written only once layers were used. */
internal object LayerJson {
    fun write(j: JsonWrite, stack: LayerStack) {
        if (stack.isDefault) return
        j.name("layers").beginArray()
        for (l in stack.layers) {
            j.beginObject()
            j.name("id").value(l.id)
            if (l.name.isNotEmpty()) j.name("name").value(l.name)
            if (!l.visible) j.name("visible").value(false)
            if (l.locked) j.name("locked").value(true)
            if (l.opacity < 100) j.name("opacity").value(l.opacity / 100.0)
            if (l.multiply) j.name("blend").value("multiply")
            j.endObject()
        }
        j.endArray()
        j.name("active_layer").value(stack.active)
        if (stack.pdfHidden) j.name("pdf_hidden").value(true)
    }

    /** Reads the "layers" array; a malformed entry is skipped rather than failing the whole file. */
    fun read(p: JsonPull): List<Layer> {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return emptyList()
        }
        val out = ArrayList<Layer>()
        p.beginArray()
        while (p.hasNext()) {
            if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
                p.skipValue()
                continue
            }
            var id: Int? = null
            var name = ""
            var visible = true
            var locked = false
            var opacity = 100
            var multiply = false
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "id" -> id = if (p.peek() == JsonPull.Token.NUMBER) p.nextInt() else null.also { p.skipValue() }
                    "name" -> name = if (p.peek() == JsonPull.Token.STRING) p.nextString() else "".also { p.skipValue() }
                    "visible" -> visible = if (p.peek() == JsonPull.Token.BOOLEAN) p.nextBoolean() else true.also { p.skipValue() }
                    "locked" -> locked = if (p.peek() == JsonPull.Token.BOOLEAN) p.nextBoolean() else false.also { p.skipValue() }
                    "opacity" -> if (p.peek() == JsonPull.Token.NUMBER) opacity = (p.nextDouble() * 100).roundToInt().coerceIn(Layer.MIN_OPACITY, 100) else p.skipValue()
                    "blend" -> if (p.peek() == JsonPull.Token.STRING) multiply = p.nextString() == "multiply" else p.skipValue()
                    else -> p.skipValue()
                }
            }
            p.endObject()
            if (id != null && out.none { it.id == id }) out.add(Layer(id, name, visible, locked, opacity, multiply))
        }
        p.endArray()
        return out
    }

    /** A page's "hidden_layers": the ids of the layers hidden on it alone. */
    fun readIds(p: JsonPull): Set<Int> {
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return emptySet()
        }
        val out = HashSet<Int>()
        p.beginArray()
        while (p.hasNext()) if (p.peek() == JsonPull.Token.NUMBER) out.add(p.nextInt()) else p.skipValue()
        p.endArray()
        return out
    }

    fun activeOrNull(p: JsonPull): Int? =
        if (p.peek() == JsonPull.Token.NUMBER) p.nextInt() else null.also { p.skipValue() }
}
