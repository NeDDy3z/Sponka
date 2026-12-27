package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.configurationKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.neddy.nnotes.res.*
import org.jetbrains.compose.resources.StringResource
import com.neddy.nnotes.settings.ExplorerLayout
import com.neddy.nnotes.settings.FolderPlacement
import com.neddy.nnotes.settings.GroupBy
import java.time.DayOfWeek
import java.time.Month
import org.jetbrains.compose.resources.stringResource

// Display names for core enums, which stay free of Android resources.

val SelectKind.labelRes: StringResource
    get() = when (this) {
        SelectKind.INK -> Res.string.select_kind_lines
        SelectKind.HIGHLIGHTER -> Res.string.select_kind_highlighter
        SelectKind.SHAPES -> Res.string.select_kind_shapes
        SelectKind.TEXT -> Res.string.select_kind_text_boxes
        SelectKind.IMAGES -> Res.string.select_kind_images
        SelectKind.TABLES -> Res.string.select_kind_tables
        SelectKind.TAPE -> Res.string.select_kind_tape
        SelectKind.AUDIO -> Res.string.select_kind_audio
    }

val Tool.labelRes: StringResource
    get() = when (this) {
        Tool.PEN -> Res.string.tool_pen
        Tool.DASHED -> Res.string.tool_dashed
        Tool.CALLIGRAPHY -> Res.string.tool_calligraphy
        Tool.SPEED -> Res.string.tool_speed
        Tool.TAPER -> Res.string.tool_taper
        Tool.HIGHLIGHTER -> Res.string.tool_highlighter
        Tool.ERASER -> Res.string.tool_eraser
        Tool.PAN -> Res.string.tool_pan
        Tool.SELECT -> Res.string.tool_select
        Tool.LASSO -> Res.string.tool_lasso
        Tool.SCREENSHOT -> Res.string.tool_screenshot
        Tool.SHAPE -> Res.string.tool_shape
        Tool.TEXT -> Res.string.tool_text
        Tool.TEXT_BOX -> Res.string.tool_text_box
        Tool.IMAGE -> Res.string.tool_image
        Tool.TABLE -> Res.string.tool_table
        Tool.MARKUP -> Res.string.tool_markup
        Tool.TAPE -> Res.string.tool_tape
        Tool.INSERT_SPACE -> Res.string.tool_insert_space
    }

val TapeMode.labelRes: StringResource
    get() = when (this) {
        TapeMode.STRAIGHT -> Res.string.tape_straight
        TapeMode.RECTANGLE -> Res.string.shape_rectangle
        TapeMode.FREEHAND -> Res.string.tape_freehand
    }

val TapePattern.labelRes: StringResource
    get() = when (this) {
        TapePattern.SOLID -> Res.string.tape_solid
        TapePattern.STRIPES -> Res.string.tape_stripes
        TapePattern.DOTS -> Res.string.pattern_dots
        TapePattern.GRID -> Res.string.pattern_grid
    }

val MarkupMode.labelRes: StringResource
    get() = when (this) {
        MarkupMode.SELECT -> Res.string.tool_select
        MarkupMode.HIGHLIGHT -> Res.string.markup_highlight
        MarkupMode.UNDERLINE -> Res.string.underline
        MarkupMode.STRIKEOUT -> Res.string.strikethrough
        MarkupMode.SQUIGGLY -> Res.string.markup_squiggly
    }


val com.neddy.nnotes.core.tools.SelectionAction.labelRes: StringResource
    get() = when (this) {
        com.neddy.nnotes.core.tools.SelectionAction.DELETE -> Res.string.delete
        com.neddy.nnotes.core.tools.SelectionAction.CUT -> Res.string.cut
        com.neddy.nnotes.core.tools.SelectionAction.COPY -> Res.string.copy
        com.neddy.nnotes.core.tools.SelectionAction.DUPLICATE -> Res.string.duplicate
        com.neddy.nnotes.core.tools.SelectionAction.ARRANGE -> Res.string.arrange
        com.neddy.nnotes.core.tools.SelectionAction.LOCK -> Res.string.lock
        com.neddy.nnotes.core.tools.SelectionAction.PLAY -> Res.string.audio_play
        com.neddy.nnotes.core.tools.SelectionAction.CROP -> Res.string.crop
        com.neddy.nnotes.core.tools.SelectionAction.SIZE -> Res.string.selection_size
        com.neddy.nnotes.core.tools.SelectionAction.MIRROR -> Res.string.mirror
        com.neddy.nnotes.core.tools.SelectionAction.AUDIO_RENAME -> Res.string.audio_rename
        com.neddy.nnotes.core.tools.SelectionAction.MERGE_CELLS -> Res.string.merge_cells
        com.neddy.nnotes.core.tools.SelectionAction.SPLIT_CELLS -> Res.string.split_cells
        com.neddy.nnotes.core.tools.SelectionAction.EVEN_ROWS -> Res.string.distribute_rows
        com.neddy.nnotes.core.tools.SelectionAction.EVEN_COLUMNS -> Res.string.distribute_columns
        com.neddy.nnotes.core.tools.SelectionAction.AUDIO_SAVE -> Res.string.audio_save
        com.neddy.nnotes.core.tools.SelectionAction.AUDIO_SHARE -> Res.string.audio_share
        com.neddy.nnotes.core.tools.SelectionAction.AUDIO_UNLINK -> Res.string.audio_unlink
        com.neddy.nnotes.core.tools.SelectionAction.CHANGE_STYLE -> Res.string.change_style
        com.neddy.nnotes.core.tools.SelectionAction.EDIT_FUNCTION -> Res.string.canvas_menu_edit_function
        com.neddy.nnotes.core.tools.SelectionAction.EDIT_TEXT -> Res.string.canvas_menu_edit
        com.neddy.nnotes.core.tools.SelectionAction.CONVERT_TEXT -> Res.string.canvas_menu_convert_to_text
        com.neddy.nnotes.core.tools.SelectionAction.CONVERT_MATH -> Res.string.canvas_menu_convert_to_math
        com.neddy.nnotes.core.tools.SelectionAction.LINK -> Res.string.canvas_menu_add_link
        com.neddy.nnotes.core.tools.SelectionAction.CAPTION -> Res.string.canvas_menu_add_caption
        com.neddy.nnotes.core.tools.SelectionAction.LABEL -> Res.string.shape_label_add
        com.neddy.nnotes.core.tools.SelectionAction.REROUTE -> Res.string.connector_reroute
        com.neddy.nnotes.core.tools.SelectionAction.GROUP -> Res.string.group
        com.neddy.nnotes.core.tools.SelectionAction.UNGROUP -> Res.string.ungroup
        com.neddy.nnotes.core.tools.SelectionAction.COPY_IMAGE -> Res.string.copy_as_image
        com.neddy.nnotes.core.tools.SelectionAction.SHARE_IMAGE -> Res.string.share_as_image
        com.neddy.nnotes.core.tools.SelectionAction.SAVE_STICKER -> Res.string.save_as_sticker
    }

val ToolbarItem.labelRes: StringResource
    get() = when (this) {
        ToolbarItem.HOME -> Res.string.toolbar_home
        ToolbarItem.SIDEBAR -> Res.string.toolbar_sidebar
        ToolbarItem.PEN -> Res.string.tool_pen
        ToolbarItem.HIGHLIGHTER -> Res.string.tool_highlighter
        ToolbarItem.ERASER -> Res.string.tool_eraser
        ToolbarItem.PAN -> Res.string.tool_pan
        ToolbarItem.READER -> Res.string.tool_reader
        ToolbarItem.SELECT -> Res.string.tool_select
        ToolbarItem.SCREENSHOT -> Res.string.tool_screenshot
        ToolbarItem.WAND -> Res.string.tool_wand
        ToolbarItem.TAPE -> Res.string.tool_tape
        ToolbarItem.INSERT_SPACE -> Res.string.tool_insert_space
        ToolbarItem.SHAPE -> Res.string.tool_shape
        ToolbarItem.RULER -> Res.string.tool_ruler
        ToolbarItem.TEXT -> Res.string.tool_text
        ToolbarItem.TEXT_BOX -> Res.string.tool_text_box
        ToolbarItem.MARKUP -> Res.string.tool_markup
        ToolbarItem.IMAGE -> Res.string.insert
        ToolbarItem.TABLE -> Res.string.tool_table
        ToolbarItem.UNDO -> Res.string.undo
        ToolbarItem.REDO -> Res.string.redo
        ToolbarItem.SEARCH -> Res.string.search
        ToolbarItem.ADD_PAGE -> Res.string.add_page
        ToolbarItem.MARGINS -> Res.string.title_margins
        ToolbarItem.VIEW -> Res.string.toolbar_view
        ToolbarItem.TIMER -> Res.string.tray_timer
        ToolbarItem.POMODORO -> Res.string.tray_pomodoro
        ToolbarItem.STOPWATCH -> Res.string.tray_stopwatch
        ToolbarItem.COLORS -> Res.string.toolbar_colours
        ToolbarItem.PENCILCASE -> Res.string.toolbar_pencilcase
        ToolbarItem.CAST -> Res.string.tray_cast
    }

val PageEdge.labelRes: StringResource
    get() = when (this) {
        PageEdge.LEFT -> Res.string.edge_left
        PageEdge.RIGHT -> Res.string.edge_right
        PageEdge.TOP -> Res.string.edge_top
        PageEdge.BOTTOM -> Res.string.edge_bottom
    }

val TableBorders.labelRes: StringResource
    get() = when (this) {
        TableBorders.ALL -> Res.string.table_borders_all
        TableBorders.OUTER -> Res.string.table_borders_outer
        TableBorders.HORIZONTAL -> Res.string.table_borders_rows
        TableBorders.NONE -> Res.string.table_borders_none
    }

@Composable
fun pageSizeLabel(size: PageSize): String = when (size) {
    PageSize.CUSTOM -> stringResource(Res.string.page_size_custom)
    PageSize.LETTER -> stringResource(Res.string.page_size_letter)
    PageSize.LEGAL -> stringResource(Res.string.page_size_legal)
    PageSize.SLIDE_16_9 -> stringResource(Res.string.page_size_slide_16_9)
    PageSize.SLIDE_4_3 -> stringResource(Res.string.page_size_slide_4_3)
    else -> size.displayName
}

@Composable
fun fontLabel(face: FontFace): String = when (face) {
    FontFace.SANS -> stringResource(Res.string.font_sans)
    FontFace.SERIF -> stringResource(Res.string.font_serif)
    FontFace.MONO -> stringResource(Res.string.font_mono)
    FontFace.HAND -> stringResource(Res.string.font_hand)
    else -> FontCatalog.label(face)
}

val ExplorerLayout.labelRes: StringResource
    get() = when (this) {
        ExplorerLayout.GRID -> Res.string.layout_grid
        ExplorerLayout.GALLERY -> Res.string.layout_gallery
        ExplorerLayout.LIST -> Res.string.layout_list
        ExplorerLayout.COLUMNS -> Res.string.layout_columns
        ExplorerLayout.TIMELINE -> Res.string.layout_timeline
    }

val GroupBy.labelRes: StringResource
    get() = when (this) {
        GroupBy.NONE -> Res.string.none
        GroupBy.DATE -> Res.string.group_date
        GroupBy.KIND -> Res.string.group_kind
        GroupBy.COLOUR -> Res.string.colour
    }

/** The group-by chip's label: "Grouped by date", or "No grouping". */
val GroupBy.chipRes: StringResource
    get() = when (this) {
        GroupBy.NONE -> Res.string.no_grouping
        GroupBy.DATE -> Res.string.grouped_by_date
        GroupBy.KIND -> Res.string.grouped_by_kind
        GroupBy.COLOUR -> Res.string.grouped_by_colour
    }

val FolderPlacement.labelRes: StringResource
    get() = when (this) {
        FolderPlacement.TOP -> Res.string.folders_on_top
        FolderPlacement.MIXED -> Res.string.folders_mixed
        FolderPlacement.HIDDEN -> Res.string.folders_hidden
    }

/** [ExplorerWords] read from string resources. */
internal class ResourceWords : ExplorerWords {
    private val months = strArray(Res.array.months)
    private val shortMonths = strArray(Res.array.months_short)
    private val weekdays = strArray(Res.array.weekdays_short)
    override fun month(m: Month): String = months[m.value - 1]
    override fun shortMonth(m: Month): String = shortMonths[m.value - 1]
    override fun shortWeekday(d: DayOfWeek): String = weekdays[d.value - 1]
    override val today: String = str(Res.string.today)
    override val yesterday: String = str(Res.string.yesterday)
    override val earlierThisWeek: String = str(Res.string.earlier_this_week)
    override val lastWeek: String = str(Res.string.last_week)
    override fun earlierIn(m: Month): String = str(Res.string.earlier_in, month(m))
    override fun monthYear(m: Month, year: Int): String = str(Res.string.month_year, month(m), year)
    override val justNow: String = str(Res.string.just_now)
    override fun minutesAgo(n: Long): String = str(Res.string.minutes_ago, n)
    override fun hoursAgo(n: Long): String = str(Res.string.hours_ago, n)
    override fun daysAgo(n: Long): String = plural(Res.plurals.days_ago, n.toInt(), n)
    override fun dayMonth(day: Int, m: Month): String = str(Res.string.day_month, day, shortMonth(m))
    override fun dayMonthYear(day: Int, m: Month, year: Int): String = str(Res.string.day_month_year, day, shortMonth(m), year)
    override fun withTime(date: String, clock: String): String = str(Res.string.date_with_time, date, clock)
    override fun clock12(hour: Int, minute: Int, pm: Boolean): String =
        str(Res.string.clock_12h, hour, "%02d".format(minute), str(if (pm) Res.string.pm else Res.string.am))
    override fun opened(ago: String): String = str(Res.string.opened_ago, ago)
    override fun folders(n: Int): String = plural(Res.plurals.folders_count, n, n)
    override fun files(n: Int): String = plural(Res.plurals.files_count, n, n)
    override fun items(n: Int): String = plural(Res.plurals.items_count, n, n)
    override fun kinds(k: EntryKind): String = str(
        when (k) {
            EntryKind.FOLDER -> Res.string.kind_folders
            EntryKind.NOTE -> Res.string.kind_notes
            EntryKind.PDF -> Res.string.kind_pdf_notes
            EntryKind.CANVAS -> Res.string.kind_canvases
            EntryKind.FILE -> Res.string.kind_read_only_files
        },
    )
    override fun hue(h: Hue): String = str(
        when (h) {
            Hue.BLACK -> Res.string.hue_black
            Hue.WHITE -> Res.string.hue_white
            Hue.GREY -> Res.string.hue_grey
            Hue.RED -> Res.string.hue_red
            Hue.ORANGE -> Res.string.hue_orange
            Hue.YELLOW -> Res.string.hue_yellow
            Hue.GREEN -> Res.string.hue_green
            Hue.TEAL -> Res.string.hue_teal
            Hue.BLUE -> Res.string.hue_blue
            Hue.PURPLE -> Res.string.hue_purple
            Hue.PINK -> Res.string.hue_pink
        },
    )
    override val noColour: String = str(Res.string.no_colour)
}

@Composable
internal fun rememberExplorerWords(): ExplorerWords {
    val configuration = configurationKey()
    return remember(configuration) { ResourceWords() }
}
