package com.neddy.nnotes.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.neddy.nnotes.R
import com.neddy.nnotes.core.model.PageEdge
import com.neddy.nnotes.core.model.PageSize
import com.neddy.nnotes.core.model.TapeMode
import com.neddy.nnotes.core.model.TapePattern
import com.neddy.nnotes.core.pal.FontFace
import com.neddy.nnotes.core.text.TableBorders
import com.neddy.nnotes.core.tools.MarkupMode
import com.neddy.nnotes.core.tools.SelectKind
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolbarItem
import com.neddy.nnotes.platform.FontCatalog
import com.neddy.nnotes.settings.ExplorerLayout
import com.neddy.nnotes.settings.FolderPlacement
import com.neddy.nnotes.settings.GroupBy
import java.time.DayOfWeek
import java.time.Month

// Display names for core enums, which stay free of Android resources.

@get:StringRes
val SelectKind.labelRes: Int
    get() = when (this) {
        SelectKind.INK -> R.string.select_kind_lines
        SelectKind.HIGHLIGHTER -> R.string.select_kind_highlighter
        SelectKind.SHAPES -> R.string.select_kind_shapes
        SelectKind.TEXT -> R.string.select_kind_text_boxes
        SelectKind.IMAGES -> R.string.select_kind_images
        SelectKind.TABLES -> R.string.select_kind_tables
        SelectKind.TAPE -> R.string.select_kind_tape
        SelectKind.AUDIO -> R.string.select_kind_audio
    }

@get:StringRes
val Tool.labelRes: Int
    get() = when (this) {
        Tool.PEN -> R.string.tool_pen
        Tool.DASHED -> R.string.tool_dashed
        Tool.CALLIGRAPHY -> R.string.tool_calligraphy
        Tool.SPEED -> R.string.tool_speed
        Tool.TAPER -> R.string.tool_taper
        Tool.HIGHLIGHTER -> R.string.tool_highlighter
        Tool.ERASER -> R.string.tool_eraser
        Tool.PAN -> R.string.tool_pan
        Tool.SELECT -> R.string.tool_select
        Tool.LASSO -> R.string.tool_lasso
        Tool.SCREENSHOT -> R.string.tool_screenshot
        Tool.SHAPE -> R.string.tool_shape
        Tool.TEXT -> R.string.tool_text
        Tool.TEXT_BOX -> R.string.tool_text_box
        Tool.IMAGE -> R.string.tool_image
        Tool.TABLE -> R.string.tool_table
        Tool.MARKUP -> R.string.tool_markup
        Tool.TAPE -> R.string.tool_tape
        Tool.INSERT_SPACE -> R.string.tool_insert_space
    }

@get:StringRes
val TapeMode.labelRes: Int
    get() = when (this) {
        TapeMode.STRAIGHT -> R.string.tape_straight
        TapeMode.RECTANGLE -> R.string.shape_rectangle
        TapeMode.FREEHAND -> R.string.tape_freehand
    }

@get:StringRes
val TapePattern.labelRes: Int
    get() = when (this) {
        TapePattern.SOLID -> R.string.tape_solid
        TapePattern.STRIPES -> R.string.tape_stripes
        TapePattern.DOTS -> R.string.pattern_dots
        TapePattern.GRID -> R.string.pattern_grid
    }

@get:StringRes
val MarkupMode.labelRes: Int
    get() = when (this) {
        MarkupMode.SELECT -> R.string.tool_select
        MarkupMode.HIGHLIGHT -> R.string.markup_highlight
        MarkupMode.UNDERLINE -> R.string.underline
        MarkupMode.STRIKEOUT -> R.string.strikethrough
        MarkupMode.SQUIGGLY -> R.string.markup_squiggly
    }


@get:StringRes
val com.neddy.nnotes.core.tools.SelectionAction.labelRes: Int
    get() = when (this) {
        com.neddy.nnotes.core.tools.SelectionAction.DELETE -> R.string.delete
        com.neddy.nnotes.core.tools.SelectionAction.CUT -> R.string.cut
        com.neddy.nnotes.core.tools.SelectionAction.COPY -> R.string.copy
        com.neddy.nnotes.core.tools.SelectionAction.DUPLICATE -> R.string.duplicate
        com.neddy.nnotes.core.tools.SelectionAction.ARRANGE -> R.string.arrange
        com.neddy.nnotes.core.tools.SelectionAction.LAYER -> R.string.move_to_layer
        com.neddy.nnotes.core.tools.SelectionAction.LOCK -> R.string.lock
        com.neddy.nnotes.core.tools.SelectionAction.PLAY -> R.string.audio_play
        com.neddy.nnotes.core.tools.SelectionAction.CROP -> R.string.crop
        com.neddy.nnotes.core.tools.SelectionAction.MODIFY_IMAGE -> R.string.modify_image
        com.neddy.nnotes.core.tools.SelectionAction.SIZE -> R.string.selection_size
        com.neddy.nnotes.core.tools.SelectionAction.MIRROR -> R.string.mirror
        com.neddy.nnotes.core.tools.SelectionAction.AUDIO_RENAME -> R.string.audio_rename
        com.neddy.nnotes.core.tools.SelectionAction.AUDIO_SAVE -> R.string.audio_save
        com.neddy.nnotes.core.tools.SelectionAction.AUDIO_SHARE -> R.string.audio_share
        com.neddy.nnotes.core.tools.SelectionAction.AUDIO_UNLINK -> R.string.audio_unlink
        com.neddy.nnotes.core.tools.SelectionAction.CHANGE_STYLE -> R.string.change_style
        com.neddy.nnotes.core.tools.SelectionAction.MERGE_CELLS -> R.string.merge_cells
        com.neddy.nnotes.core.tools.SelectionAction.SPLIT_CELLS -> R.string.split_cells
        com.neddy.nnotes.core.tools.SelectionAction.EVEN_ROWS -> R.string.distribute_rows
        com.neddy.nnotes.core.tools.SelectionAction.EVEN_COLUMNS -> R.string.distribute_columns
        com.neddy.nnotes.core.tools.SelectionAction.EDIT_FUNCTION -> R.string.canvas_menu_edit_function
        com.neddy.nnotes.core.tools.SelectionAction.EDIT_TEXT -> R.string.canvas_menu_edit
        com.neddy.nnotes.core.tools.SelectionAction.CONVERT_TEXT -> R.string.canvas_menu_convert_to_text
        com.neddy.nnotes.core.tools.SelectionAction.CONVERT_MATH -> R.string.canvas_menu_convert_to_math
        com.neddy.nnotes.core.tools.SelectionAction.LINK -> R.string.canvas_menu_add_link
        com.neddy.nnotes.core.tools.SelectionAction.CAPTION -> R.string.canvas_menu_add_caption
        com.neddy.nnotes.core.tools.SelectionAction.LABEL -> R.string.shape_label_add
        com.neddy.nnotes.core.tools.SelectionAction.REROUTE -> R.string.connector_reroute
        com.neddy.nnotes.core.tools.SelectionAction.GROUP -> R.string.group
        com.neddy.nnotes.core.tools.SelectionAction.UNGROUP -> R.string.ungroup
        com.neddy.nnotes.core.tools.SelectionAction.COPY_IMAGE -> R.string.copy_as_image
        com.neddy.nnotes.core.tools.SelectionAction.SHARE_IMAGE -> R.string.share_as_image
        com.neddy.nnotes.core.tools.SelectionAction.EXTRACT_TEXT -> R.string.extract_text
        com.neddy.nnotes.core.tools.SelectionAction.SAVE_STICKER -> R.string.save_as_sticker
    }

@get:StringRes
val ToolbarItem.labelRes: Int
    get() = when (this) {
        ToolbarItem.HOME -> R.string.toolbar_home
        ToolbarItem.SIDEBAR -> R.string.toolbar_sidebar
        ToolbarItem.PEN -> R.string.tool_pen
        ToolbarItem.HIGHLIGHTER -> R.string.tool_highlighter
        ToolbarItem.ERASER -> R.string.tool_eraser
        ToolbarItem.PAN -> R.string.tool_pan
        ToolbarItem.READER -> R.string.tool_reader
        ToolbarItem.SELECT -> R.string.tool_select
        ToolbarItem.SCREENSHOT -> R.string.tool_screenshot
        ToolbarItem.WAND -> R.string.tool_wand
        ToolbarItem.TAPE -> R.string.tool_tape
        ToolbarItem.INSERT_SPACE -> R.string.tool_insert_space
        ToolbarItem.SHAPE -> R.string.tool_shape
        ToolbarItem.RULER -> R.string.tool_ruler
        ToolbarItem.TEXT -> R.string.tool_text
        ToolbarItem.TEXT_BOX -> R.string.tool_text_box
        ToolbarItem.MARKUP -> R.string.tool_markup
        ToolbarItem.IMAGE -> R.string.insert
        ToolbarItem.TABLE -> R.string.tool_table
        ToolbarItem.UNDO -> R.string.undo
        ToolbarItem.REDO -> R.string.redo
        ToolbarItem.SEARCH -> R.string.search
        ToolbarItem.ADD_PAGE -> R.string.add_page
        ToolbarItem.MARGINS -> R.string.title_margins
        ToolbarItem.LAYERS -> R.string.layers
        ToolbarItem.VIEW -> R.string.toolbar_view
        ToolbarItem.TIMER -> R.string.tray_timer
        ToolbarItem.POMODORO -> R.string.tray_pomodoro
        ToolbarItem.STOPWATCH -> R.string.tray_stopwatch
        ToolbarItem.CAST -> R.string.tray_cast
        ToolbarItem.COLORS -> R.string.toolbar_colours
        ToolbarItem.PENCILCASE -> R.string.toolbar_pencilcase
    }

@get:StringRes
val PageEdge.labelRes: Int
    get() = when (this) {
        PageEdge.LEFT -> R.string.edge_left
        PageEdge.RIGHT -> R.string.edge_right
        PageEdge.TOP -> R.string.edge_top
        PageEdge.BOTTOM -> R.string.edge_bottom
    }

@get:StringRes
val TableBorders.labelRes: Int
    get() = when (this) {
        TableBorders.ALL -> R.string.table_borders_all
        TableBorders.OUTER -> R.string.table_borders_outer
        TableBorders.HORIZONTAL -> R.string.table_borders_rows
        TableBorders.NONE -> R.string.table_borders_none
    }

@Composable
fun pageSizeLabel(size: PageSize): String = when (size) {
    PageSize.CUSTOM -> stringResource(R.string.page_size_custom)
    PageSize.LETTER -> stringResource(R.string.page_size_letter)
    PageSize.LEGAL -> stringResource(R.string.page_size_legal)
    PageSize.SLIDE_16_9 -> stringResource(R.string.page_size_slide_16_9)
    PageSize.SLIDE_4_3 -> stringResource(R.string.page_size_slide_4_3)
    else -> size.displayName
}

@Composable
fun fontLabel(face: FontFace): String = when (face) {
    FontFace.SANS -> stringResource(R.string.font_sans)
    FontFace.SERIF -> stringResource(R.string.font_serif)
    FontFace.MONO -> stringResource(R.string.font_mono)
    FontFace.HAND -> stringResource(R.string.font_hand)
    else -> FontCatalog.label(face)
}

@get:StringRes
val ExplorerLayout.labelRes: Int
    get() = when (this) {
        ExplorerLayout.GRID -> R.string.layout_grid
        ExplorerLayout.GALLERY -> R.string.layout_gallery
        ExplorerLayout.LIST -> R.string.layout_list
        ExplorerLayout.COLUMNS -> R.string.layout_columns
        ExplorerLayout.TIMELINE -> R.string.layout_timeline
    }

@get:StringRes
val GroupBy.labelRes: Int
    get() = when (this) {
        GroupBy.NONE -> R.string.none
        GroupBy.DATE -> R.string.group_date
        GroupBy.KIND -> R.string.group_kind
        GroupBy.COLOUR -> R.string.colour
    }

/** The group-by chip's label: "Grouped by date", or "No grouping". */
@get:StringRes
val GroupBy.chipRes: Int
    get() = when (this) {
        GroupBy.NONE -> R.string.no_grouping
        GroupBy.DATE -> R.string.grouped_by_date
        GroupBy.KIND -> R.string.grouped_by_kind
        GroupBy.COLOUR -> R.string.grouped_by_colour
    }

@get:StringRes
val FolderPlacement.labelRes: Int
    get() = when (this) {
        FolderPlacement.TOP -> R.string.folders_on_top
        FolderPlacement.MIXED -> R.string.folders_mixed
        FolderPlacement.HIDDEN -> R.string.folders_hidden
    }

/** [ExplorerWords] read from string resources. */
internal class ResourceWords(private val res: Resources) : ExplorerWords {
    private val months = res.getStringArray(R.array.months)
    private val shortMonths = res.getStringArray(R.array.months_short)
    private val weekdays = res.getStringArray(R.array.weekdays_short)
    override fun month(m: Month): String = months[m.value - 1]
    override fun shortMonth(m: Month): String = shortMonths[m.value - 1]
    override fun shortWeekday(d: DayOfWeek): String = weekdays[d.value - 1]
    override val today: String = res.getString(R.string.today)
    override val yesterday: String = res.getString(R.string.yesterday)
    override val earlierThisWeek: String = res.getString(R.string.earlier_this_week)
    override val lastWeek: String = res.getString(R.string.last_week)
    override fun earlierIn(m: Month): String = res.getString(R.string.earlier_in, month(m))
    override fun monthYear(m: Month, year: Int): String = res.getString(R.string.month_year, month(m), year)
    override val justNow: String = res.getString(R.string.just_now)
    override fun minutesAgo(n: Long): String = res.getString(R.string.minutes_ago, n)
    override fun hoursAgo(n: Long): String = res.getString(R.string.hours_ago, n)
    override fun daysAgo(n: Long): String = res.getQuantityString(R.plurals.days_ago, n.toInt(), n)
    override fun dayMonth(day: Int, m: Month): String = res.getString(R.string.day_month, day, shortMonth(m))
    override fun dayMonthYear(day: Int, m: Month, year: Int): String = res.getString(R.string.day_month_year, day, shortMonth(m), year)
    override fun withTime(date: String, clock: String): String = res.getString(R.string.date_with_time, date, clock)
    override fun clock12(hour: Int, minute: Int, pm: Boolean): String =
        res.getString(R.string.clock_12h, hour, minute, res.getString(if (pm) R.string.pm else R.string.am))
    override fun opened(ago: String): String = res.getString(R.string.opened_ago, ago)
    override fun folders(n: Int): String = res.getQuantityString(R.plurals.folders_count, n, n)
    override fun files(n: Int): String = res.getQuantityString(R.plurals.files_count, n, n)
    override fun items(n: Int): String = res.getQuantityString(R.plurals.items_count, n, n)
    override fun kinds(k: EntryKind): String = res.getString(
        when (k) {
            EntryKind.FOLDER -> R.string.kind_folders
            EntryKind.NOTE -> R.string.kind_notes
            EntryKind.PDF -> R.string.kind_pdf_notes
            EntryKind.CANVAS -> R.string.kind_canvases
            EntryKind.FILE -> R.string.kind_read_only_files
        },
    )
    override fun hue(h: Hue): String = res.getString(
        when (h) {
            Hue.BLACK -> R.string.hue_black
            Hue.WHITE -> R.string.hue_white
            Hue.GREY -> R.string.hue_grey
            Hue.RED -> R.string.hue_red
            Hue.ORANGE -> R.string.hue_orange
            Hue.YELLOW -> R.string.hue_yellow
            Hue.GREEN -> R.string.hue_green
            Hue.TEAL -> R.string.hue_teal
            Hue.BLUE -> R.string.hue_blue
            Hue.PURPLE -> R.string.hue_purple
            Hue.PINK -> R.string.hue_pink
        },
    )
    override val noColour: String = res.getString(R.string.no_colour)
}

@Composable
internal fun rememberExplorerWords(): ExplorerWords {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(configuration) { ResourceWords(context.resources) }
}
