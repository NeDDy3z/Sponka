package com.neddy.nnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.shapes.ConnectorPage
import com.neddy.nnotes.core.shapes.ConnectorPreset
import com.neddy.nnotes.core.shapes.ConnectorPresets
import com.neddy.nnotes.core.shapes.Head
import com.neddy.nnotes.core.shapes.ShapePage
import com.neddy.nnotes.core.shapes.ShapePreset
import com.neddy.nnotes.core.shapes.ShapePresets
import com.neddy.nnotes.core.tools.ShapeConfig
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolConversions
import com.neddy.nnotes.res.*
import org.jetbrains.compose.resources.StringResource
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import org.jetbrains.compose.resources.stringResource

/**
 * The shape tool's popup: its chips page by page, swiped sideways, the connectors below them the
 * same way, then the settings the chosen chip takes. A closed chip offers a fill with its own
 * colour, an open one or a connector a head at either end, and a star or polygon a minus/plus for
 * its count.
 */
@Composable
fun ShapeConfigPopup(editor: ToolPopupHost, onDismiss: () -> Unit) {
    var config by remember { mutableStateOf(editor.hostShapeConfig) }
    fun emit(next: ShapeConfig) {
        config = next
        editor.updateShapeConfig(next)
    }
    val chip = config.chip
    val connecting = config.connector != null
    val ink = editor.hostInk

    ToolMenu(stringResource(Res.string.title_shape), onDismiss, width = MENU_WIDTH.dp) {
        PanelCard(padding = PaddingValues(INSET.dp)) {
            ShapePager(config, editor.hostHiddenShapes, editor.hostShapeOrder, onPage = { emit(config.copy(shapePage = it)) }, onPick = { emit(config.choose(it)) })
        }
        PanelCard(padding = PaddingValues(INSET.dp)) {
            ConnectorPager(config, editor.hostHiddenShapes, editor.hostShapeOrder, onPage = { emit(config.copy(connectorPage = it)) }, onPick = { emit(config.choose(it)) })
        }
        MenuCard(buildList<MenuGroup> {
            if (!connecting && chip.counted) add { CountRow(config) { emit(config.copy(n = it)) } }
            if (!connecting && !config.placesCorners) {
                add {
                    MenuSwitch(stringResource(Res.string.caption_perfect), config.perfect) { emit(config.copy(perfect = it)) }
                    if (!chip.kind.isEndpointShape) {
                        MenuSwitch(stringResource(Res.string.caption_from_centre), config.fromCentre) { emit(config.copy(fromCentre = it)) }
                    }
                }
            }
            // A filled closed shape may drop its border altogether.
            val borderless = !connecting && chip.kind.isClosed && config.fill
            val widest = ToolConversions.widthRange(Tool.SHAPE, config.expandRange).endInclusive
            add {
                MenuSlider(stringResource(Res.string.caption_thickness), config.strokeWidth.toFloat(), (if (borderless) 0f else 1f)..widest.toFloat(), step = ToolConversions.widthStep(config.expandRange).toFloat(), onType = {
                    val typed = if (borderless && it <= 0f) 0.0 else ToolConversions.snapWidth(Tool.SHAPE, it.toDouble(), ToolConversions.FINE_WIDTH_STEP)
                    emit(config.copy(strokeWidth = typed, expandRange = config.expandRange || ToolConversions.needsExpandedRange(Tool.SHAPE, typed)))
                }) {
                    emit(config.copy(strokeWidth = it.toDouble()))
                }
                MenuSwitch(stringResource(Res.string.expand_range), config.expandRange) { on ->
                    val keep = on || config.strokeWidth == 0.0
                    emit(config.copy(expandRange = on, strokeWidth = if (keep) config.strokeWidth else narrowWidth(Tool.SHAPE, config.strokeWidth)))
                }
            }
            if (!connecting && chip.kind.isClosed) {
                add {
                    MenuSwitch(stringResource(Res.string.caption_fill), config.fill) { emit(config.copy(fill = it, strokeWidth = if (it) config.strokeWidth else config.strokeWidth.coerceAtLeast(1.0))) }
                    if (config.fill) {
                        FillColourRow(config.fillColor, ink, editor) { emit(config.copy(fillColor = it)) }
                        val minPct = (ShapeConfig.FILL_ALPHA_MIN * 100).toFloat()
                        MenuSlider(stringResource(Res.string.caption_opacity), (config.fillAlpha * 100).toFloat(), minPct..100f, child = true) {
                            emit(config.copy(fillAlpha = (it / 100.0).coerceIn(ShapeConfig.FILL_ALPHA_MIN, ShapeConfig.FILL_ALPHA_MAX)))
                        }
                    }
                }
            } else {
                add { HeadRow(stringResource(Res.string.caption_head_start), config.headStart, atStart = true) { emit(config.copy(headStart = it)) } }
                add { HeadRow(stringResource(Res.string.caption_head_end), config.headEnd, atStart = false) { emit(config.copy(headEnd = it)) } }
            }
            add {
                MenuSwitch(stringResource(Res.string.caption_dashed), config.dashed) { emit(config.copy(dashed = it)) }
                if (config.dashed) {
                    MenuSlider(stringResource(Res.string.caption_dash), config.dashLength.toFloat(), 2f..40f, child = true) { emit(config.copy(dashLength = it.toDouble())) }
                    MenuSlider(stringResource(Res.string.caption_gap), config.dashGap.toFloat(), 2f..40f, child = true) { emit(config.copy(dashGap = it.toDouble())) }
                }
            }
            add {
                MenuSwitch(stringResource(Res.string.caption_neon), config.neon) { emit(config.copy(neon = it)) }
                if (config.neon) {
                    val intensity = ToolConversions.neonStrengthToIntensity(config.neonStrength).toFloat()
                    MenuSlider(stringResource(Res.string.caption_glow_intensity), intensity, 0f..100f, child = true) {
                        emit(config.copy(neonStrength = ToolConversions.intensityToNeonStrength(it.toDouble())))
                    }
                }
            }
        })
        MenuCard(buildList<MenuGroup> {
            // SCALE off: a new shape keeps a constant on-screen thickness whatever zoom you draw at.
            add { MenuSwitch(stringResource(Res.string.caption_scale), config.scale) { emit(config.copy(scale = it)) } }
            add { MenuSwitch(stringResource(Res.string.caption_keep_selected), config.keepSelected) { emit(config.copy(keepSelected = it)) } }
        })
    }
}

/**
 * The shape chips, [ShapePresets.COLUMNS] to a row, one family to a page, without the chips and
 * pages Preferences hides, in its order. The remembered page is an index into every page, hidden ones too.
 */
@Composable
private fun ShapePager(config: ShapeConfig, hidden: Set<String>, order: List<String>, onPage: (Int) -> Unit, onPick: (ShapePreset) -> Unit) {
    val pages = ShapePresets.shown(hidden, order)
    if (pages.isEmpty()) return
    val all = ShapePresets.pages.map { it.key }
    val initial = pages.indexOfFirst { it.key == all.getOrNull(config.shapePage) }.coerceAtLeast(0)
    ChipPager(pages.size, initial, { pageLabel(pages[it]) }, { (pages[it].presets.size + ShapePresets.COLUMNS - 1) / ShapePresets.COLUMNS }, { onPage(all.indexOf(pages[it].key)) }) { page ->
        for (row in pages[page].presets.chunked(ShapePresets.COLUMNS)) {
            Row(horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
                for (p in row) MenuTile(ShapeIcons.of(p), chipLabel(p), selected = p.key == config.preset, size = CHIP.dp, latex = chipLatex(p), outlined = true) { onPick(p) }
            }
        }
    }
}

/** The connector chips, [ConnectorPresets.COLUMNS] to a row, two rows to a page, without those Preferences hides, in its order. */
@Composable
private fun ConnectorPager(config: ShapeConfig, hidden: Set<String>, order: List<String>, onPage: (Int) -> Unit, onPick: (ConnectorPreset) -> Unit) {
    val pages = ConnectorPresets.shown(hidden, order)
    if (pages.isEmpty()) return
    val all = ConnectorPresets.pages.map { it.key }
    val initial = pages.indexOfFirst { it.key == all.getOrNull(config.connectorPage) }.coerceAtLeast(0)
    ChipPager(pages.size, initial, { connectorPageLabel(pages[it]) }, { (pages[it].presets.size + ConnectorPresets.COLUMNS - 1) / ConnectorPresets.COLUMNS }, { onPage(all.indexOf(pages[it].key)) }) { page ->
        for (row in pages[page].presets.chunked(ConnectorPresets.COLUMNS)) {
            Row(horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
                for (p in row) MenuTile(ShapeIcons.connector(p), stringResource(connectorLabel(p.key)), selected = p.key == config.preset, size = CHIP.dp, outlined = true) { onPick(p) }
            }
        }
    }
}

/**
 * Chips swiped sideways a page at a time: the page's caption above with its dots. The pager is as
 * tall as the page's [rows], easing between two pages as a swipe crosses, so a short page leaves no
 * empty room under it and the popup never jumps. Remembers its page through [onPage].
 */
@Composable
private fun ChipPager(
    pageCount: Int,
    initialPage: Int,
    caption: (Int) -> StringResource,
    rows: (Int) -> Int,
    onPage: (Int) -> Unit,
    content: @Composable (Int) -> Unit,
) {
    val state = rememberPagerState(initialPage = initialPage.coerceIn(0, pageCount - 1)) { pageCount }
    LaunchedEffect(state.settledPage) { if (state.settledPage != initialPage) onPage(state.settledPage) }
    val palette = LocalPalette.current
    PanelCaption(stringResource(caption(state.currentPage))) {
        if (pageCount > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until pageCount) {
                    val on = i == state.currentPage
                    Box(Modifier.size(6.dp).clip(CircleShape).background((if (on) palette.accent else palette.border).toComposeColor()))
                }
            }
        }
    }
    fun tall(page: Int): Float = rows(page).let { it * CHIP + (it - 1) * GAP }.toFloat()
    val offset = state.currentPageOffsetFraction
    val next = (state.currentPage + if (offset < 0f) -1 else 1).coerceIn(0, pageCount - 1)
    val height = tall(state.currentPage) + (tall(next) - tall(state.currentPage)) * kotlin.math.abs(offset)
    HorizontalPager(state = state, modifier = Modifier.dragScroll(state).fillMaxWidth().height(height.dp), verticalAlignment = Alignment.Top) { page ->
        Column(verticalArrangement = Arrangement.spacedBy(GAP.dp)) { content(page) }
    }
}

/**
 * The fill's colour: the outline's own, or one of the toolbar's swatches, the same ones in the same
 * order. Tapping the chosen swatch again opens the picker on it, as the toolbar does, and the swatch
 * takes the new colour everywhere.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FillColourRow(chosen: Rgba?, ink: Rgba, host: SwatchHost, onPick: (Rgba?) -> Unit) {
    var editing by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 12.dp)) {
        PanelCaption(stringResource(Res.string.caption_fill_colour))
        FlowRow(
            Modifier.padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Swatch(ink, selected = chosen == null, label = stringResource(Res.string.fill_match_outline), mark = true) { onPick(null) }
            host.shownSwatches.forEachIndexed { i, c ->
                val colour = c.withAlpha(255)
                val on = chosen == colour
                Box {
                    Swatch(colour, selected = on, label = null) { if (on) editing = i else onPick(colour) }
                    if (editing == i) {
                        ColorPickerPopup(
                            initial = colour,
                            recents = host.hostRecentColors,
                            onDismiss = {
                                host.rememberSwatchColor(i)
                                editing = null
                            },
                            onPick = { picked ->
                                host.recolorSwatch(i, picked)
                                onPick(picked.withAlpha(255))
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Swatch(color: Rgba, selected: Boolean, label: String?, mark: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val body = @Composable {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(color.toComposeColor())
                .border(if (selected) 2.dp else 1.dp, (if (selected) palette.accent else palette.border).toComposeColor(), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (mark) {
                Icon(
                    NnotesIcons.link,
                    contentDescription = label,
                    tint = (if (color.luminance() > 0.55) Rgba(0, 0, 0) else Rgba(255, 255, 255)).toComposeColor(),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
    if (label != null) Tooltip(label) { body() } else body()
}

/** One end's head: a segment for each, drawn on a short line. */
@Composable
internal fun HeadRow(caption: String, chosen: Head, atStart: Boolean, onPick: (Head) -> Unit) {
    val heads = Head.entries
    Column(Modifier.padding(10.dp)) {
        PanelCaption(caption)
        IconSegmented(heads.map { ShapeIcons.head(it, atStart) }, heads.map { stringResource(headLabel(it)) }, heads.indexOf(chosen)) { onPick(heads[it]) }
    }
}

/** A star's points or a polygon's sides, a step at a time within what the kind can draw. */
@Composable
private fun CountRow(config: ShapeConfig, onChange: (Int) -> Unit) {
    val range = config.chip.kind.nRange ?: return
    val count = config.count.coerceIn(range.first, range.last)
    MenuRow(stringResource(countLabel(config.chip.kind.countKind))) {
        MenuStepper(
            "$count", stringResource(Res.string.count_fewer), stringResource(Res.string.count_more), Modifier.width(116.dp),
            canLess = count > range.first, canMore = count < range.last,
            onLess = { onChange(count - 1) }, onMore = { onChange(count + 1) },
        )
    }
}

internal fun connectorPageLabel(page: ConnectorPage): StringResource =
    if (page.key == "uml") Res.string.conn_page_uml else Res.string.conn_page_connectors

internal fun connectorLabel(key: String): StringResource = when (key) {
    "conn_straight" -> Res.string.conn_straight
    "conn_straight_arrow" -> Res.string.conn_straight_arrow
    "conn_straight_both" -> Res.string.conn_straight_both
    "conn_elbow" -> Res.string.conn_elbow
    "conn_elbow_arrow" -> Res.string.conn_elbow_arrow
    "conn_elbow_both" -> Res.string.conn_elbow_both
    "conn_curved" -> Res.string.conn_curved
    "conn_curved_arrow" -> Res.string.conn_curved_arrow
    "conn_curved_both" -> Res.string.conn_curved_both
    "conn_rounded" -> Res.string.conn_rounded
    "conn_rounded_arrow" -> Res.string.conn_rounded_arrow
    "conn_rounded_both" -> Res.string.conn_rounded_both
    "uml_association" -> Res.string.uml_association
    "uml_inheritance" -> Res.string.uml_inheritance
    "uml_realization" -> Res.string.uml_realization
    "uml_dependency" -> Res.string.uml_dependency
    "uml_aggregation" -> Res.string.uml_aggregation
    "uml_composition" -> Res.string.uml_composition
    "uml_association_elbow" -> Res.string.uml_association_elbow
    "uml_inheritance_elbow" -> Res.string.uml_inheritance_elbow
    "uml_realization_elbow" -> Res.string.uml_realization_elbow
    "uml_dependency_elbow" -> Res.string.uml_dependency_elbow
    "uml_aggregation_elbow" -> Res.string.uml_aggregation_elbow
    else -> Res.string.uml_composition_elbow
}

internal fun pageLabel(page: ShapePage): StringResource = when (page.key) {
    "flowchart" -> Res.string.shape_page_flowchart
    "arrows" -> Res.string.shape_page_arrows
    "solids_math" -> Res.string.shape_page_solids_math
    "functions" -> Res.string.shape_page_functions
    "uml_shapes" -> Res.string.conn_page_uml
    "circuits" -> Res.string.shape_page_circuits
    "logic" -> Res.string.shape_page_logic
    else -> Res.string.shape_page_basic
}

/** A chip's name: a function chip names what it plots, every other chip its kind. */
@Composable
internal fun chipLabel(p: ShapePreset): String =
    if (p.key.startsWith(ShapePresets.FUNCTION_PREFIX)) functionLabel(p.key.removePrefix(ShapePresets.FUNCTION_PREFIX))
    else stringResource(presetLabel(p.key))

internal fun presetLabel(key: String): StringResource = when (key) {
    "line" -> Res.string.shape_line
    "arrow" -> Res.string.shape_arrow
    "spline" -> Res.string.shape_spline
    "rectangle" -> Res.string.shape_rectangle
    "rounded_rect" -> Res.string.shape_rounded_rect
    "square" -> Res.string.shape_square
    "capsule" -> Res.string.shape_capsule
    "ellipse" -> Res.string.shape_ellipse
    "circle" -> Res.string.shape_circle
    "triangle" -> Res.string.shape_triangle
    "right_triangle" -> Res.string.shape_right_triangle
    "diamond" -> Res.string.shape_diamond
    "parallelogram" -> Res.string.shape_parallelogram
    "trapezoid" -> Res.string.shape_trapezoid
    "pentagon" -> Res.string.shape_pentagon
    "hexagon" -> Res.string.shape_hexagon
    "octagon" -> Res.string.shape_octagon
    "star" -> Res.string.shape_star
    "cross" -> Res.string.shape_cross
    "heart" -> Res.string.shape_heart
    "cloud" -> Res.string.shape_cloud
    "ring" -> Res.string.shape_ring
    "pie" -> Res.string.shape_pie
    "arc" -> Res.string.shape_arc
    ShapePresets.FREE_POLYGON -> Res.string.shape_free_polygon
    "flow_process" -> Res.string.shape_flow_process
    "flow_alt_process" -> Res.string.shape_flow_alt_process
    "flow_decision" -> Res.string.shape_flow_decision
    "flow_data" -> Res.string.shape_flow_data
    "flow_terminator" -> Res.string.shape_flow_terminator
    "flow_preparation" -> Res.string.shape_flow_preparation
    "flow_predefined" -> Res.string.shape_flow_predefined
    "flow_internal_storage" -> Res.string.shape_flow_internal_storage
    "flow_document" -> Res.string.shape_flow_document
    "flow_multidocument" -> Res.string.shape_flow_multidocument
    "flow_manual_input" -> Res.string.shape_flow_manual_input
    "flow_manual_operation" -> Res.string.shape_flow_manual_operation
    "flow_connector" -> Res.string.shape_flow_connector
    "flow_off_page" -> Res.string.shape_flow_off_page
    "flow_database" -> Res.string.shape_flow_database
    "flow_direct_access" -> Res.string.shape_flow_direct_access
    "flow_display" -> Res.string.shape_flow_display
    "flow_delay" -> Res.string.shape_flow_delay
    "flow_stored_data" -> Res.string.shape_flow_stored_data
    "flow_sort" -> Res.string.shape_flow_sort
    "flow_merge" -> Res.string.shape_flow_merge
    "flow_extract" -> Res.string.shape_flow_extract
    "flow_summing" -> Res.string.shape_flow_summing
    "flow_or" -> Res.string.shape_flow_or
    "arrow_right" -> Res.string.shape_arrow_right
    "arrow_left" -> Res.string.shape_arrow_left
    "arrow_up" -> Res.string.shape_arrow_up
    "arrow_down" -> Res.string.shape_arrow_down
    "arrow_left_right" -> Res.string.shape_arrow_left_right
    "arrow_up_down" -> Res.string.shape_arrow_up_down
    "arrow_quad" -> Res.string.shape_arrow_quad
    "arrow_bent" -> Res.string.shape_arrow_bent
    "arrow_u_turn" -> Res.string.shape_arrow_u_turn
    "arrow_chevron" -> Res.string.shape_arrow_chevron
    "arrow_pentagon" -> Res.string.shape_arrow_pentagon
    "arrow_notched" -> Res.string.shape_arrow_notched
    "arrow_curved_right" -> Res.string.shape_arrow_curved_right
    "arrow_curved_left" -> Res.string.shape_arrow_curved_left
    "arrow_circular" -> Res.string.shape_arrow_circular
    "arrow_striped" -> Res.string.shape_arrow_striped
    "arrow_bent_up" -> Res.string.shape_arrow_bent_up
    "arrow_left_up" -> Res.string.shape_arrow_left_up
    "callout_rect" -> Res.string.shape_callout_rect
    "callout_round" -> Res.string.shape_callout_round
    "callout_oval" -> Res.string.shape_callout_oval
    "callout_thought" -> Res.string.shape_callout_thought
    "callout_line" -> Res.string.shape_callout_line
    "burst" -> Res.string.shape_burst
    "solid_cube" -> Res.string.shape_solid_cube
    "solid_cylinder" -> Res.string.shape_solid_cylinder
    "solid_cone" -> Res.string.shape_solid_cone
    "solid_sphere" -> Res.string.shape_solid_sphere
    "solid_pyramid" -> Res.string.shape_solid_pyramid
    "solid_tetrahedron" -> Res.string.shape_solid_tetrahedron
    "solid_tri_prism" -> Res.string.shape_solid_tri_prism
    "solid_hex_prism" -> Res.string.shape_solid_hex_prism
    "solid_pent_prism" -> Res.string.shape_solid_pent_prism
    "solid_frustum" -> Res.string.shape_solid_frustum
    "solid_hemisphere" -> Res.string.shape_solid_hemisphere
    "math_axes_2d" -> Res.string.shape_math_axes_2d
    "math_axes_3d" -> Res.string.shape_math_axes_3d
    "math_number_line" -> Res.string.shape_math_number_line
    "math_grid" -> Res.string.shape_math_grid
    "math_angle" -> Res.string.shape_math_angle
    "math_right_angle" -> Res.string.shape_math_right_angle
    "math_curly_brace" -> Res.string.shape_math_curly_brace
    "math_square_bracket" -> Res.string.shape_math_square_bracket
    "math_round_bracket" -> Res.string.shape_math_round_bracket
    "uml_class" -> Res.string.shape_uml_class
    "uml_object" -> Res.string.shape_uml_object
    "uml_actor" -> Res.string.shape_uml_actor
    "uml_module" -> Res.string.shape_uml_module
    "uml_package" -> Res.string.shape_uml_package
    "uml_lifeline" -> Res.string.shape_uml_lifeline
    "uml_use_case" -> Res.string.shape_uml_use_case
    "uml_frame" -> Res.string.shape_uml_frame
    "uml_activation" -> Res.string.shape_uml_activation
    "uml_note" -> Res.string.shape_uml_note
    "circuit_resistor" -> Res.string.shape_circuit_resistor
    "circuit_capacitor" -> Res.string.shape_circuit_capacitor
    "circuit_inductor" -> Res.string.shape_circuit_inductor
    "circuit_diode" -> Res.string.shape_circuit_diode
    "circuit_led" -> Res.string.shape_circuit_led
    "circuit_dc_source" -> Res.string.shape_circuit_dc_source
    "circuit_ac_source" -> Res.string.shape_circuit_ac_source
    "circuit_fuse" -> Res.string.shape_circuit_fuse
    "circuit_coil" -> Res.string.shape_circuit_coil
    "circuit_transformer" -> Res.string.shape_circuit_transformer
    "circuit_transistor" -> Res.string.shape_circuit_transistor
    "circuit_regulator" -> Res.string.shape_circuit_regulator
    "circuit_ground" -> Res.string.shape_circuit_ground
    "circuit_impedance" -> Res.string.shape_circuit_impedance
    "circuit_voltage_source" -> Res.string.shape_circuit_voltage_source
    "circuit_current_source" -> Res.string.shape_circuit_current_source
    "circuit_controlled_voltage_source" -> Res.string.shape_circuit_controlled_voltage_source
    "circuit_controlled_current_source" -> Res.string.shape_circuit_controlled_current_source
    "logic_and" -> Res.string.shape_logic_and
    "logic_nand" -> Res.string.shape_logic_nand
    "logic_or" -> Res.string.shape_logic_or
    "logic_nor" -> Res.string.shape_logic_nor
    "logic_xor" -> Res.string.shape_logic_xor
    "logic_not" -> Res.string.shape_logic_not
    else -> Res.string.shape_polygon
}

internal fun countLabel(kind: com.neddy.nnotes.core.shapes.CountKind): StringResource = when (kind) {
    com.neddy.nnotes.core.shapes.CountKind.SIDES -> Res.string.caption_sides
    com.neddy.nnotes.core.shapes.CountKind.POINTS -> Res.string.caption_points
    com.neddy.nnotes.core.shapes.CountKind.TICKS -> Res.string.caption_ticks
    com.neddy.nnotes.core.shapes.CountKind.CELLS -> Res.string.caption_cells
    com.neddy.nnotes.core.shapes.CountKind.ROWS -> Res.string.caption_rows
}

private fun headLabel(head: Head): StringResource = when (head) {
    Head.NONE -> Res.string.head_none
    Head.OPEN -> Res.string.head_open
    Head.FILLED -> Res.string.head_filled
    Head.HOLLOW_TRIANGLE -> Res.string.head_hollow_triangle
    Head.FILLED_DIAMOND -> Res.string.head_filled_diamond
    Head.HOLLOW_DIAMOND -> Res.string.head_hollow_diamond
}

/** The menu, and how far its chip cards sit their chips in from its edge. */
private const val MENU_WIDTH = 300
private const val INSET = 10

/** A chip is 38 dp across; six of them and their gaps fill a chip card's 260 dp, to within 2. */
private const val CHIP = 38
private const val GAP = 6
