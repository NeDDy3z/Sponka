package com.xnotes.format

import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class SpkpFormatException(message: String) : Exception(message)

/** One raster layer; [png] holds its pixels as the painting engine exports them. */
class PaintLayer(
    val id: Int,
    val name: String,
    val visible: Boolean,
    val opacity: Double,
    val blend: String,
    val png: ByteArray,
    val alphaLock: Boolean = false,
    val clipped: Boolean = false,
)

class PaintFile(val width: Int, val height: Int, val layers: List<PaintLayer>, val thumbnail: ByteArray?)

/**
 * The `.spkp` bundle: a ZIP with stored `layers/<id>.png`, `thumbnail.png` and a deflated
 * `manifest.json`, laid out like ProCraft's artwork folder so its pixels map one to one.
 */
object PaintCodec {
    const val FORMAT = "spkp"
    const val VERSION = 1
    const val ENGINE = "procraft 0.0.9-beta@00cab1f"
    /** Twice the largest size offered for a new painting; anything bigger is a broken or hostile file. */
    const val MAX_SIDE = 8192

    fun write(file: PaintFile, out: OutputStream) {
        // An empty export means the engine couldn't read a layer; writing it would leave a file that never opens again.
        for (layer in file.layers) if (layer.png.isEmpty()) throw SpkpFormatException("no pixels for layer ${layer.id}")
        if (file.thumbnail?.isEmpty() == true) throw SpkpFormatException("empty thumbnail")
        ZipOutputStream(out).use { zos ->
            zos.setLevel(java.util.zip.Deflater.BEST_SPEED)
            // First, so explorer tiles find it without streaming past the layers.
            file.thumbnail?.let { zos.putStored("thumbnail.png", it) }
            for (layer in file.layers) zos.putStored("layers/${layer.id}.png", layer.png)
            zos.putNextEntry(ZipEntry("manifest.json").apply { method = ZipEntry.DEFLATED })
            val w = java.io.BufferedWriter(java.io.OutputStreamWriter(zos, Charsets.UTF_8))
            val j = JsonWrite(w)
            j.beginObject()
            j.name("format").value(FORMAT)
            j.name("version").value(VERSION)
            j.name("engine").value(ENGINE)
            j.name("width").value(file.width)
            j.name("height").value(file.height)
            j.name("layers").beginArray()
            for (l in file.layers) {
                j.beginObject()
                j.name("id").value(l.id)
                j.name("name").value(l.name)
                j.name("visible").value(l.visible)
                j.name("opacity").value(l.opacity)
                j.name("blend").value(l.blend)
                if (l.alphaLock) j.name("alphaLock").value(true)
                if (l.clipped) j.name("clipped").value(true)
                j.endObject()
            }
            j.endArray()
            j.endObject()
            w.flush()
            zos.closeEntry()
        }
    }

    fun read(input: InputStream): PaintFile {
        val entries = HashMap<String, ByteArray>()
        ZipInputStream(input).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                if (!e.isDirectory) entries[e.name] = zis.readBytes()
            }
        }
        val manifest = entries["manifest.json"] ?: throw SpkpFormatException("missing manifest.json")
        val p = JsonPull(InputStreamReader(manifest.inputStream(), Charsets.UTF_8))
        var format = ""
        var width = 0
        var height = 0
        val layers = ArrayList<PaintLayer>()
        try {
            p.beginObject()
            while (p.hasNext()) {
                when (p.nextName()) {
                    "format" -> format = p.nextString()
                    "width" -> width = p.nextInt()
                    "height" -> height = p.nextInt()
                    "layers" -> {
                        p.beginArray()
                        while (p.hasNext()) layers += readLayer(p, entries)
                        p.endArray()
                    }
                    else -> p.skipValue()
                }
            }
            p.endObject()
        } catch (e: JsonPullException) {
            throw SpkpFormatException("bad manifest: ${e.message}")
        }
        if (format != FORMAT) throw SpkpFormatException("not a .spkp file")
        if (width !in 1..MAX_SIDE || height !in 1..MAX_SIDE) throw SpkpFormatException("bad canvas size")
        return PaintFile(width, height, layers, entries["thumbnail.png"])
    }

    /** Only the thumbnail, for explorer tiles: skips the layer pixels. */
    fun readThumbnail(input: InputStream): ByteArray? {
        ZipInputStream(input).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: return null
                if (e.name == "thumbnail.png") return zis.readBytes()
            }
        }
    }

    private fun readLayer(p: JsonPull, entries: Map<String, ByteArray>): PaintLayer {
        var id = -1
        var name = ""
        var visible = true
        var opacity = 1.0
        var blend = "normal"
        var alphaLock = false
        var clipped = false
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "id" -> id = p.nextInt()
                "name" -> name = p.nextString()
                "visible" -> visible = p.nextBoolean()
                "opacity" -> opacity = p.nextDouble()
                "blend" -> blend = p.nextString()
                "alphaLock" -> alphaLock = p.nextBoolean()
                "clipped" -> clipped = p.nextBoolean()
                else -> p.skipValue()
            }
        }
        p.endObject()
        val png = entries["layers/$id.png"] ?: throw SpkpFormatException("missing pixels of layer $id")
        return PaintLayer(id, name, visible, opacity, blend, png, alphaLock, clipped)
    }

    private fun ZipOutputStream.putStored(name: String, bytes: ByteArray) {
        val crc = CRC32().apply { update(bytes) }
        putNextEntry(ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = bytes.size.toLong()
            compressedSize = bytes.size.toLong()
            this.crc = crc.value
        })
        write(bytes)
        closeEntry()
    }
}
