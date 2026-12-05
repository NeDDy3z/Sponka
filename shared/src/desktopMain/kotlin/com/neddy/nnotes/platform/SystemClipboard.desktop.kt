package com.neddy.nnotes.platform

import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

actual object SystemClipboard {
    private val clipboard get() = Toolkit.getDefaultToolkit().systemClipboard

    actual fun hasImage(context: PlatformContext): Boolean =
        runCatching { clipboard.isDataFlavorAvailable(DataFlavor.imageFlavor) }.getOrDefault(false)

    actual fun hasText(context: PlatformContext): Boolean =
        runCatching { clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor) }.getOrDefault(false)

    actual fun putImage(context: PlatformContext, bmp: Bitmap, label: String): Boolean = runCatching {
        val png = ByteArrayOutputStream().also { bmp.compress(CompressFormat.PNG, 100, it) }.toByteArray()
        val image = ImageIO.read(ByteArrayInputStream(png)) ?: return false
        clipboard.setContents(ImageSelection(image), null)
        true
    }.getOrDefault(false)

    actual fun imageBytes(context: PlatformContext): ByteArray? {
        val image = runCatching { clipboard.getData(DataFlavor.imageFlavor) as? Image }.getOrNull()
        if (image != null) {
            val buffered = image as? BufferedImage ?: BufferedImage(image.getWidth(null), image.getHeight(null), BufferedImage.TYPE_INT_ARGB)
                .also { it.createGraphics().apply { drawImage(image, 0, 0, null); dispose() } }
            return ByteArrayOutputStream().also { ImageIO.write(buffered, "png", it) }.toByteArray()
        }
        val text = runCatching { clipboard.getData(DataFlavor.stringFlavor) as? String }.getOrNull() ?: return null
        val t = text.trimStart('﻿').trimStart()
        val looksSvg = t.startsWith("<svg") || ((t.startsWith("<?xml") || t.startsWith("<!")) && t.contains("<svg"))
        return if (looksSvg) text.toByteArray() else null
    }

    actual fun putText(context: PlatformContext, text: String, label: String, html: String?) {
        runCatching { clipboard.setContents(if (html != null) HtmlSelection(text, html) else java.awt.datatransfer.StringSelection(text), null) }
    }

    actual fun text(context: PlatformContext): String? =
        runCatching { clipboard.getData(DataFlavor.stringFlavor) as? String }.getOrNull()?.takeIf { it.isNotEmpty() }

    actual fun html(context: PlatformContext): String? =
        runCatching { clipboard.getData(HTML) as? String }.getOrNull()?.takeIf { it.isNotBlank() }

    private val HTML = DataFlavor("text/html;class=java.lang.String")

    private class HtmlSelection(private val text: String, private val html: String) : Transferable {
        override fun getTransferDataFlavors() = arrayOf(HTML, DataFlavor.stringFlavor)
        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == HTML || flavor == DataFlavor.stringFlavor
        override fun getTransferData(flavor: DataFlavor): Any = when (flavor) {
            HTML -> html
            DataFlavor.stringFlavor -> text
            else -> throw UnsupportedFlavorException(flavor)
        }
    }

    private class ImageSelection(private val image: Image) : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.imageFlavor
        override fun getTransferData(flavor: DataFlavor): Any = if (flavor == DataFlavor.imageFlavor) image else throw UnsupportedFlavorException(flavor)
    }
}
