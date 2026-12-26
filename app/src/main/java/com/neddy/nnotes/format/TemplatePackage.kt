package com.neddy.nnotes.format

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * A packaged `.xtemplate` (SPEC §1, Packages): a ZIP holding `template.json` and the pictures its
 * `image` nodes name. Read straight from the file, so pictures never pass through the heap.
 */
object TemplatePackage {

    const val JSON_ENTRY = "template.json"
    const val MAX_BYTES = 16L shl 20

    /** Whether [head], a file's first bytes, starts a ZIP rather than plain JSON. */
    fun isPackage(head: ByteArray): Boolean = head.size >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()

    fun isPackage(file: File): Boolean = isPackage(head(file, 2))

    /** Whether [file] is a PDF, whose header may follow some junk, within the first 1024 bytes as PDFium reads it. */
    fun isPdf(file: File): Boolean = head(file, 1024).let { !isPackage(it) && "%PDF-" in String(it, Charsets.ISO_8859_1) }

    /** The template name for [page] (from 1) of the [count] made from a PDF called [name], padded so the pages sort in order. */
    fun pageName(name: String, page: Int, count: Int): String =
        if (count == 1) name else "$name ${page.toString().padStart(count.toString().length, '0')}"

    /** The first [size] bytes of [file], fewer when it is shorter, none when it cannot be read. */
    private fun head(file: File, size: Int): ByteArray = runCatching {
        file.inputStream().use { input ->
            val head = ByteArray(size)
            var n = 0
            while (n < size) {
                val r = input.read(head, n, size - n)
                if (r < 0) break
                n += r
            }
            head.copyOf(n)
        }
    }.getOrDefault(ByteArray(0))

    /** [file]'s template JSON; throws [TemplateFormatException] when it is not a usable package. */
    fun readJson(file: File): String {
        if (file.length() > MAX_BYTES) throw TemplateFormatException("template package is larger than 16 MiB")
        try {
            ZipFile(file).use { zip ->
                val e = zip.getEntry(JSON_ENTRY) ?: throw TemplateFormatException("package has no $JSON_ENTRY")
                val bytes = zip.getInputStream(e).use { readAtMost(it, TemplateReader.MAX_BYTES) }
                    ?: throw TemplateFormatException("template is larger than 1 MiB")
                return String(bytes, Charsets.UTF_8)
            }
        } catch (e: ZipException) {
            throw TemplateFormatException("not a readable template package")
        }
    }

    /** Whether [src] is a path an `image` may name: relative, with no `..` segment (SPEC §5.3). */
    fun validSrc(src: String): Boolean =
        src.isNotEmpty() && !src.startsWith("/") && src.split('/').none { it == ".." }

    /** Copy picture [src] out of [file] into [dest]; false when it is missing or not allowed. */
    fun extract(file: File, src: String, dest: File): Boolean {
        if (!validSrc(src)) return false
        return runCatching {
            ZipFile(file).use { zip ->
                val e = zip.getEntry(src)?.takeIf { !it.isDirectory } ?: return false
                zip.getInputStream(e).use { input -> FileOutputStream(dest).use { input.copyTo(it) } }
                true
            }
        }.getOrDefault(false)
    }

    /** Noon on 1 February 1980 local time: ZIP times are local, so this is the same bytes in every time zone. */
    private fun entryTime(): Long = GregorianCalendar(1980, Calendar.FEBRUARY, 1, 12, 0).timeInMillis

    /** Write a package of [json] and [pictures] (entry name to file) to [out]; pictures are stored, being compressed already.
     *  The same content always gives the same bytes, as a template is known by their hash. */
    fun write(out: File, json: String, pictures: List<Pair<String, File>>) {
        ZipOutputStream(FileOutputStream(out)).use { zos ->
            zos.putNextEntry(ZipEntry(JSON_ENTRY).apply { time = entryTime() })
            zos.write(json.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            for ((name, file) in pictures) {
                val crc = CRC32()
                file.inputStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        crc.update(buf, 0, n)
                    }
                }
                zos.putNextEntry(ZipEntry(name).apply {
                    time = entryTime()
                    method = ZipEntry.STORED
                    size = file.length()
                    compressedSize = file.length()
                    this.crc = crc.value
                })
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
    }

    private fun readAtMost(input: InputStream, limit: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > limit) return null
            out.write(buf, 0, n)
        }
    }
}
