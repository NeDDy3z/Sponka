package com.neddy.nnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.res.*
import org.jetbrains.compose.resources.StringResource
import com.neddy.nnotes.settings.MaterialStyle
import com.neddy.nnotes.settings.Preferences
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import org.jetbrains.compose.resources.stringResource

private data class ColourPreset(val name: StringResource, val accent: Rgba, val surface: Rgba? = null)
private fun rgb(value: Int) = Rgba.fromArgb(value or (0xff shl 24))

// Row one wears the launcher icons' colours, Cobalt aside; then Base2Tone D3 accents and B3 surfaces (composeResources/files/licenses/base2tone.txt).
private val colourPresets = listOf(
    ColourPreset(Res.string.material_bubblegum, Preferences.DEFAULT_MATERIAL_ACCENT, Preferences.DEFAULT_MATERIAL_SURFACE),
    ColourPreset(Res.string.material_cobalt, rgb(0x2f6fe4), rgb(0x1b275f)),
    ColourPreset(Res.string.material_lime, rgb(0xc8f55a), rgb(0x7a5cff)),
    ColourPreset(Res.string.material_aqua, rgb(0x7df4ea), rgb(0x2fa6b3)),
    ColourPreset(Res.string.material_morning, rgb(0x9a7c42), rgb(0x3d75e6)),
    ColourPreset(Res.string.material_evening, rgb(0xffa142), rgb(0x9a86fd)),
    ColourPreset(Res.string.material_sea, rgb(0x0db57d), rgb(0x57718e)),
    ColourPreset(Res.string.material_forest, rgb(0xb1c44f), rgb(0x687d68)),
    ColourPreset(Res.string.material_earth, rgb(0xcda956), rgb(0x88786d)),
    ColourPreset(Res.string.material_lavender, rgb(0xca80ff), rgb(0xa286fd)),
    ColourPreset(Res.string.material_lake, rgb(0xc4b031), rgb(0x499fbc)),
    ColourPreset(Res.string.material_desert, rgb(0xe58748), rgb(0x957e50)),
)

/** The colour presets as round swatches, each its accent over its surface, then one for a colour of your own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MaterialColourPicker(prefs: Preferences, update: (Preferences) -> Unit) {
    val palette = LocalPalette.current
    // The light theme takes the accent as picked, whatever the style, over surfaces that are always neutral.
    val light = prefs.uiAppearance == "light"
    val coloured = light || prefs.materialStyle != MaterialStyle.MONOCHROME
    val tinted = coloured && prefs.materialStyle != MaterialStyle.RAINBOW
    val selected = colourPresets.firstOrNull { it.accent == prefs.materialAccent && it.surface == prefs.materialSurface }
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.material_colour_presets), color = palette.text.toComposeColor(), fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(stringResource(selected?.name ?: Res.string.material_custom), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
        }
        FlowRow(
            Modifier.selectableGroup().alpha(if (coloured) 1f else 0.4f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (preset in colourPresets) {
                Swatch(preset == selected, coloured, stringResource(preset.name), Modifier.drawBehind {
                    drawRect(preset.accent.toComposeColor())
                    val surface = preset.surface
                    if (!light && surface != null) {
                        drawPath(Path().apply { moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, surface.toComposeColor())
                    }
                }) { update(prefs.copy(materialAccent = preset.accent, materialSurface = preset.surface)) }
            }
            val custom = selected == null
            val accent = prefs.materialAccent.toComposeColor()
            val outline = palette.textDim.toComposeColor()
            Box {
                Swatch(custom, coloured, stringResource(R.string.pref_accent_colour), Modifier.drawBehind {
                    if (custom) drawRect(accent)
                    else drawCircle(outline, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
                }) { picking = true }
                if (!custom) Icon(NnotesIcons.plus, null, tint = outline, modifier = Modifier.align(Alignment.Center).size(16.dp))
                if (picking) ColorPickerPopup(prefs.materialAccent, emptyList(), { picking = false }) { update(prefs.copy(materialAccent = it)) }
            }
        }
        CustomColourField(stringResource(Res.string.pref_accent_colour), prefs.materialAccent, coloured, Modifier.fillMaxWidth()) {
            update(prefs.copy(materialAccent = it))
        }
        if (!light) {
            // Auto takes the surfaces from the accent.
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.material_surface_colour), color = palette.text.toComposeColor(), fontSize = 13.sp, modifier = Modifier.weight(1f))
                ColorOrNone(stringResource(Res.string.auto), prefs.materialSurface, Preferences.DEFAULT_MATERIAL_SURFACE, { update(prefs.copy(materialSurface = it)) }) { dismiss, pick ->
                    ColorPickerPopup(prefs.materialSurface ?: Preferences.DEFAULT_MATERIAL_SURFACE, emptyList(), dismiss, pick)
                }
            }
            if (!tinted && prefs.materialSurface != null) {
                Text(stringResource(Res.string.material_untinted_surfaces), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
            }
        }
    }
}

/** One round swatch, [fill] drawn inside its circle, ringed in the accent while [selected]. */
@Composable
private fun Swatch(selected: Boolean, enabled: Boolean, label: String, fill: Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.border(2.dp, palette.accent.toComposeColor(), CircleShape) else Modifier)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(5.dp)
            .clip(CircleShape)
            .then(fill),
    )
}
