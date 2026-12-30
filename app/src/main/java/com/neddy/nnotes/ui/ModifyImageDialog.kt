package com.neddy.nnotes.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.R
import com.neddy.nnotes.core.model.BackgroundCut
import com.neddy.nnotes.core.model.ImageItem
import com.neddy.nnotes.platform.BackgroundRemover
import com.neddy.nnotes.platform.ImageDecoder
import com.neddy.nnotes.platform.ImageLook
import com.neddy.nnotes.platform.ImageRetouch
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** The side the picture is shown, and its background found, at; the mask is stretched over the full picture. */
private const val PREVIEW_SIDE = 1280

/** Colours, transparency and background of [item]'s picture; [onSave] gets the look and the mask, null for nothing cleared. */
@Composable
internal fun ModifyImageDialog(item: ImageItem, onDismiss: () -> Unit, onSave: (ImageLook, Bitmap?) -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val base by produceState<Bitmap?>(null) {
        value = withContext(Dispatchers.IO) {
            ImageDecoder.decodeSampledFile(item.image.file.path, PREVIEW_SIDE, PREVIEW_SIDE)?.copy(Bitmap.Config.ARGB_8888, false)
        }
    }
    var look by remember { mutableStateOf(ImageLook()) }
    val masks = remember { mutableStateListOf<ByteArray>() }
    var tolerance by remember { mutableStateOf(12f) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val mask = masks.lastOrNull()
    val shown by produceState(base, base, mask) {
        val b = base
        value = if (b == null || mask == null) b
        else withContext(Dispatchers.Default) { ImageRetouch.masked(b, ImageRetouch.maskBitmap(mask, b.width, b.height)) }
    }

    fun cut(find: suspend (Bitmap, ByteArray) -> ByteArray) {
        val b = base ?: return
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                masks += withContext(Dispatchers.Default) { find(b, mask ?: BackgroundCut.whole(b.width * b.height)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if (e is IOException) R.string.play_model_failed else R.string.image_background_failed
            } finally {
                busy = false
            }
        }
    }

    fun removeBackground() = cut { b, before ->
        val found = BackgroundRemover.mask(context, b)
        check(found.any { it.toInt() and 0xFF > 127 })
        ByteArray(found.size) { minOf(found[it].toInt() and 0xFF, before[it].toInt() and 0xFF).toByte() }
    }

    fun clearAt(x: Int, y: Int) = cut { b, before ->
        val pixels = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        BackgroundCut.clear(pixels, b.width, b.height, listOf(y * b.width + x), (tolerance * 2.55f).toInt(), before)
    }

    SheetDialog(
        title = stringResource(R.string.modify_image),
        onDismiss = onDismiss,
        width = 440.dp,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
                DialogButton(stringResource(R.string.save), enabled = !busy && base != null && (mask != null || look != ImageLook())) {
                    val b = base
                    onSave(look, if (mask != null && b != null) ImageRetouch.maskBitmap(mask, b.width, b.height) else null)
                }
            }
        },
    ) {
        Box(Modifier.fillMaxWidth().height(260.dp).clip(MaterialTheme.shapes.small).background(Color.White)) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(base) {
                    detectTapGestures { at ->
                        val b = base ?: return@detectTapGestures
                        val p = floatArrayOf(at.x, at.y)
                        val back = Matrix().also { placed(b, item, size.width.toFloat(), size.height.toFloat()).invert(it) }
                        back.mapPoints(p)
                        if (p[0] >= 0 && p[1] >= 0 && p[0] < b.width && p[1] < b.height) clearAt(p[0].toInt(), p[1].toInt())
                    }
                },
            ) {
                checkerboard()
                val picture = shown ?: return@Canvas
                drawIntoCanvas { it.nativeCanvas.drawBitmap(picture, placed(picture, item, size.width, size.height), look.paint()) }
            }
            if (busy || base == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Text(
            stringResource(error ?: R.string.image_clear_hint),
            color = (if (error != null) palette.text else palette.textDim).toComposeColor(),
            fontSize = 13.sp,
        )
        SliderRow(stringResource(R.string.image_clear_tolerance), tolerance, 0f..60f, step = 2f, suffix = "%") { tolerance = it }
        DialogButtons {
            DialogButton(stringResource(R.string.undo), enabled = masks.isNotEmpty() && !busy) { masks.removeAt(masks.lastIndex) }
            DialogButton(stringResource(R.string.image_remove_background), enabled = base != null && !busy) { removeBackground() }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val plain = look.copy(grey = false, invert = false, sepia = false)
            for ((label, filtered) in listOf(
                R.string.image_original to plain,
                R.string.image_greyscale to plain.copy(grey = true),
                R.string.filter_invert to plain.copy(invert = true),
                R.string.filter_sepia to plain.copy(sepia = true),
            )) Chip(stringResource(label), selected = look == filtered) { look = filtered }
        }
        SliderRow(stringResource(R.string.filter_brightness), look.brightness.toFloat(), 0f..200f, step = 5f, suffix = "%") { look = look.copy(brightness = it.toInt()) }
        SliderRow(stringResource(R.string.filter_contrast), look.contrast.toFloat(), 0f..200f, step = 5f, suffix = "%") { look = look.copy(contrast = it.toInt()) }
        SliderRow(stringResource(R.string.image_transparency), look.transparency.toFloat(), 0f..90f, step = 5f, suffix = "%") { look = look.copy(transparency = it.toInt()) }
    }
}

/** Where [picture] goes in a [w] by [h] box: turned and mirrored as [item] shows it, and fitted. */
private fun placed(picture: Bitmap, item: ImageItem, w: Float, h: Float): Matrix {
    val m = Matrix()
    m.postTranslate(-picture.width / 2f, -picture.height / 2f)
    m.postRotate(item.orientation.toFloat())
    m.postScale(if (item.flip.x) -1f else 1f, if (item.flip.y) -1f else 1f)
    val box = RectF(0f, 0f, picture.width.toFloat(), picture.height.toFloat()).also { m.mapRect(it) }
    val k = minOf(w / box.width(), h / box.height())
    m.postScale(k, k)
    m.postTranslate(w / 2, h / 2)
    return m
}

private fun DrawScope.checkerboard() {
    val cell = 10.dp.toPx()
    for (y in 0..(size.height / cell).toInt()) for (x in 0..(size.width / cell).toInt()) {
        if ((x + y) % 2 == 0) drawRect(Color(0xFFDDDDDD), Offset(x * cell, y * cell), Size(cell, cell))
    }
}
