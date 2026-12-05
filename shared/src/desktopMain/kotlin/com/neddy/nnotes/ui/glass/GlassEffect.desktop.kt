package com.neddy.nnotes.ui.glass

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asSkiaPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.neddy.nnotes.core.glass.GlassTuning
import org.jetbrains.skia.ClipMode
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Paint

internal actual fun DrawScope.drawGlassShadow(shape: Shape, dark: Boolean) {
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawGlassShadow)) }.asSkiaPath()
    val paint = Paint().apply {
        isAntiAlias = true
        color = Color.Black.copy(alpha = if (dark) 0.55f else 0.16f).toArgb()
        maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, 12.dp.toPx() * 0.57735f + 0.5f)
    }
    drawIntoCanvas { c ->
        val n = c.nativeCanvas
        n.save()
        n.clipPath(path, ClipMode.DIFFERENCE, true)
        n.translate(0f, 4.dp.toPx())
        n.drawPath(path, paint)
        n.restore()
    }
}

// shortcut: plain blur on desktop; the AGSL bend, tint and rim shader could be ported to SkSL later.
internal actual fun glassRenderEffect(
    blurPx: Float, size: Size, radius: Float, sides: GlassSides, sheet: Boolean, t: GlassTuning, dark: Boolean, density: Float,
): RenderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)

internal actual val glassShaded: Boolean = false
