package com.neddy.nnotes.ui.glass

import android.graphics.BlurMaskFilter
import android.graphics.Shader
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.neddy.nnotes.core.glass.GlassTuning
import com.neddy.nnotes.platform.sdkInt
import kotlin.math.min

private class ShadowPaint(alpha: Float) : android.graphics.Paint(ANTI_ALIAS_FLAG) {
    var blurPx = 0f
    init { color = Color.Black.copy(alpha = alpha).toArgb() }
}

private val darkShadow = ShadowPaint(0.55f)
private val lightShadow = ShadowPaint(0.16f)

/** A soft shadow outside [shape] only, so none of it darkens what shows through the glass. */
internal actual fun DrawScope.drawGlassShadow(shape: Shape, dark: Boolean) {
    val paint = if (dark) darkShadow else lightShadow
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawGlassShadow)) }.asAndroidPath()
    val blur = 12.dp.toPx()
    if (paint.maskFilter == null || paint.blurPx != blur) { paint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL); paint.blurPx = blur }
    drawIntoCanvas { c ->
        val n = c.nativeCanvas
        n.save()
        n.clipOutPath(path)
        n.translate(0f, 4.dp.toPx())
        n.drawPath(path, paint)
        n.restore()
    }
}

@androidx.annotation.RequiresApi(31)
internal actual fun glassRenderEffect(
    blurPx: Float, size: Size, radius: Float, sides: GlassSides, sheet: Boolean, t: GlassTuning, dark: Boolean, density: Float,
): RenderEffect {
    val blur = android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
    val effect = if (glassShaded && sdkInt >= 33) {
        // A sheet's rim is wider, so it still reads as a curved edge on a shape ten times a bar's size.
        val bezel = min((if (sheet) 24f else 16f) * density, min(size.width, size.height) / 2f - 1f).coerceAtLeast(1f)
        val tint = if (dark) floatArrayOf(DARK_TINT.red, DARK_TINT.green, DARK_TINT.blue) else floatArrayOf(1f, 1f, 1f)
        val u = GlassUniforms(
            left = if (sides.left) 0f else -FAR,
            top = if (sides.top) 0f else -FAR,
            right = if (sides.right) size.width else size.width + FAR,
            bottom = if (sides.bottom) size.height else size.height + FAR,
            radius = radius, bezel = bezel, thickness = bezel * 0.875f,
            bend = t.bend, saturation = t.saturation, tint = tint,
            tintMatching = if (sheet) t.sheetTintMatching else t.tintMatching,
            tintContrasting = if (sheet) t.sheetTintContrasting else t.tintContrasting,
            dark = dark, rim = t.rim,
        )
        android.graphics.RenderEffect.createChainEffect(
            android.graphics.RenderEffect.createRuntimeShaderEffect(glassShader(u), "content"),
            blur,
        )
    } else {
        val saturate = android.graphics.ColorMatrix().apply { setSaturation(t.saturation) }
        android.graphics.RenderEffect.createChainEffect(
            android.graphics.RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(saturate)),
            blur,
        )
    }
    return effect.asComposeRenderEffect()
}
