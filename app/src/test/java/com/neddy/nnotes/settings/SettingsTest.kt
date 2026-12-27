package com.neddy.nnotes.settings

import com.neddy.nnotes.core.model.Orientation
import com.neddy.nnotes.core.model.PageSize
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.tools.InkPalette
import com.neddy.nnotes.core.tools.SelectKind as K
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolbarLayout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {

    @Test fun emptyJsonYieldsDefaults() {
        val s = Settings.fromJson(JSONObject())
        assertEquals(InkPalette.dark, s.toolbarColorsDark)
        assertEquals(InkPalette.light, s.toolbarColorsLight)
        assertEquals(5, s.toolbarColorCount)
        assertEquals(0, s.activeColor)
        assertEquals(1.0, s.renderScale, 1e-9)
        assertFalse(s.sidebarVisible)
        assertEquals(PageSize.A4, s.prefs.defaultPageSize)
        assertEquals("system", s.prefs.uiAppearance)
        assertEquals(com.neddy.nnotes.canvas.ViewSettings(keepImages = true), s.viewDefaultsLight)
        assertEquals(com.neddy.nnotes.canvas.ViewSettings(invert = 95, keepImages = true), s.viewDefaultsDark)
    }

    @Test fun templateSortAndUsesRoundTrip() {
        val s = Settings(templateSort = TemplateSort.MOST_USED).withTemplateUse("a", 10L).withTemplateUse("b", 20L).withTemplateUse("a", 30L)
        assertEquals(mapOf("a" to TemplateUse(2, 30L), "b" to TemplateUse(1, 20L)), s.templateUsage)
        val back = Settings.fromJson(JSONObject(s.toJson().toString()))
        assertEquals(s.templateSort, back.templateSort)
        assertEquals(s.templateUsage, back.templateUsage)
        assertEquals(TemplateSort.DEFAULT, Settings.fromJson(JSONObject()).templateSort)
        assertEquals(TemplateSort.DEFAULT, Settings.fromJson(JSONObject().put("template_sort", "from_a_newer_version")).templateSort)
    }

    @Test fun onboardingDoneDefaultsFromExistingRoot() {
        assertFalse(Settings.fromJson(JSONObject()).onboardingDone)
        assertTrue(Settings.fromJson(JSONObject().put("browse_root", "content://x")).onboardingDone)
        assertFalse(Settings.fromJson(JSONObject().put("browse_root", "content://x").put("onboarding_done", false)).onboardingDone)
        assertTrue(Settings.fromJson(Settings(onboardingDone = true).toJson()).onboardingDone)
    }

    @Test fun sidebarOrderRoundTripsAndKeepsEverySection() {
        val moved = listOf("files") + (Preferences.SIDEBAR_SECTIONS - "files")
        assertEquals(moved, Settings.fromJson(Settings(prefs = Preferences(sidebarOrder = moved)).toJson()).prefs.sidebarOrder)
        val stored = JSONObject().put("prefs", JSONObject().put("sidebar_order", org.json.JSONArray(listOf("files", "gone", "files"))))
        assertEquals(moved, Settings.fromJson(stored).prefs.sidebarOrder)
        assertEquals(Preferences.SIDEBAR_SECTIONS, Settings.fromJson(JSONObject()).prefs.sidebarOrder)
    }

    @Test fun startsOnRoundTripsAndFallsBackToHome() {
        assertEquals("note", Settings.fromJson(Settings(prefs = Preferences(startsOn = "note")).toJson()).prefs.startsOn)
        assertEquals("home", Settings.fromJson(JSONObject().put("prefs", JSONObject().put("starts_on", "gone"))).prefs.startsOn)
    }

    @Test fun openTabsRoundTrip() {
        val tabs = listOf(OpenTab("content://a", "A.xnote", pair = "content://b", ratio = 0.25f, swapped = true), OpenTab("content://b", "B.xcanvas", Rgba(200, 40, 40, 255), reading = true, pinned = true))
        assertEquals(tabs, Settings.fromJson(Settings(openTabs = tabs).toJson()).openTabs)
    }

    @Test fun viewDefaultsRoundTrip() {
        val original = Settings(
            viewDefaultsLight = com.neddy.nnotes.canvas.ViewSettings(
                mode = com.neddy.nnotes.canvas.ViewingMode.DOUBLE,
                sepia = 40,
                keepImages = false,
                scrollbar = true,
                freeMovement = true,
            ),
            viewDefaultsDark = com.neddy.nnotes.canvas.ViewSettings(mode = com.neddy.nnotes.canvas.ViewingMode.DOUBLE, invert = 0),
        )
        val back = Settings.fromJson(original.toJson())
        assertEquals(original.viewDefaultsLight, back.viewDefaultsLight)
        assertEquals(original.viewDefaultsDark, back.viewDefaultsDark)
    }

    @Test fun savedViewDefaultsShareTheirLayoutButNotTheirFilters() {
        val s = Settings().withViewDefaults(
            dark = true,
            com.neddy.nnotes.canvas.ViewSettings(mode = com.neddy.nnotes.canvas.ViewingMode.COVER, rotation = 90, invert = 60),
        )
        assertEquals(60, s.viewDefaultsDark.invert)
        assertEquals(0, s.viewDefaultsLight.invert)
        assertTrue(s.viewDefaultsLight.keepImages)
        assertEquals(com.neddy.nnotes.canvas.ViewingMode.COVER, s.viewDefaultsLight.mode)
        assertEquals(90, s.viewDefaultsLight.rotation)
    }

    @Test fun unfilteredSingleViewDefaultsTakeTheFactoryFiltersPerTheme() {
        val old = JSONObject().put("view_defaults", JSONObject().put("mode", "double").put("scrollbar", true))
        val s = Settings.fromJson(old)
        assertEquals(com.neddy.nnotes.canvas.ViewSettings(mode = com.neddy.nnotes.canvas.ViewingMode.DOUBLE, scrollbar = true, keepImages = true), s.viewDefaultsLight)
        assertEquals(com.neddy.nnotes.canvas.ViewSettings(mode = com.neddy.nnotes.canvas.ViewingMode.DOUBLE, scrollbar = true, invert = 95, keepImages = true), s.viewDefaultsDark)
    }

    @Test fun filteredSingleViewDefaultsStayInBothThemes() {
        val old = JSONObject().put("view_defaults", JSONObject().put("sepia", 30))
        val s = Settings.fromJson(old)
        assertEquals(com.neddy.nnotes.canvas.ViewSettings(sepia = 30), s.viewDefaultsLight)
        assertEquals(com.neddy.nnotes.canvas.ViewSettings(sepia = 30), s.viewDefaultsDark)
        val back = Settings.fromJson(s.toJson())
        assertEquals(s.viewDefaultsLight, back.viewDefaultsLight)
        assertEquals(s.viewDefaultsDark, back.viewDefaultsDark)
    }

    @Test fun readerSettingsRoundTripApartFromViewDefaults() {
        val reader = com.neddy.nnotes.canvas.ReaderSettings(
            view = com.neddy.nnotes.canvas.ViewSettings(sepia = 60, mode = com.neddy.nnotes.canvas.ViewingMode.DOUBLE),
            pageMode = com.neddy.nnotes.canvas.ReaderPageMode.HORIZONTAL,
            turnAnimation = false,
            tapToTurn = false,
        )
        val back = Settings.fromJson(Settings(readerSettings = reader).toJson())
        assertEquals(reader, back.readerSettings)
        assertEquals(Settings().viewDefaults(dark = false), back.viewDefaults(dark = false))
        assertEquals(com.neddy.nnotes.canvas.ReaderSettings(), Settings.fromJson(JSONObject()).readerSettings)
    }

    @Test fun legacyPdfDarkModeSeedsTheViewDefaults() {
        // Settings written before the View menu's Global tab: the old checkboxes migrate.
        val legacy = JSONObject().put(
            "prefs",
            JSONObject().put("pdf_dark_mode", true).put("pdf_keep_image_colors", true),
        )
        val s = Settings.fromJson(legacy)
        for (vs in listOf(s.viewDefaultsLight, s.viewDefaultsDark)) {
            assertEquals(100, vs.invert)
            assertTrue(vs.keepImages)
        }
        // Once written back, the migrated defaults persist on their own.
        val back = Settings.fromJson(s.toJson())
        for (vs in listOf(back.viewDefaultsLight, back.viewDefaultsDark)) {
            assertEquals(100, vs.invert)
            assertTrue(vs.keepImages)
        }
    }

    @Test fun aToolKeptToTheActiveLayerStaysSo() {
        val eraser = Settings().configFor(Tool.ERASER)
        assertTrue(eraser.allLayers)
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.ERASER to eraser.copy(allLayers = false))).toJson())
        assertFalse(back.configFor(Tool.ERASER).allLayers)
        assertTrue(back.configFor(Tool.SELECT).allLayers)
    }

    @Test fun aToolKeepsItsLayer() {
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.PEN to Settings().configFor(Tool.PEN).copy(layerName = "Sketch"))).toJson())
        assertEquals("Sketch", back.configFor(Tool.PEN).layerName)
        assertNull(back.configFor(Tool.HIGHLIGHTER).layerName)
    }

    @Test fun roundTripPreservesValues() {
        val original = Settings(
            tools = mapOf(Tool.PEN to com.neddy.nnotes.core.tools.ToolConfig(5.0, false, 0.2, 0.1, Rgba(1, 2, 3, 255))),
            toolbarColorsDark = InkPalette.dark.reversed(),
            toolbarColorsLight = InkPalette.light.map { it.copy(a = 128) },
            activeColor = 2,
            renderScale = 1.5,
            sidebarVisible = true,
            prefs = Preferences(
                uiAppearance = "light",
                defaultPageSize = PageSize.LETTER,
                defaultPageOrientation = Orientation.LANDSCAPE,
                pageColor = Rgba(20, 20, 20),
                hidePageBorders = true,
            ),
        )
        val back = Settings.fromJson(original.toJson())
        assertEquals(5.0, back.configFor(Tool.PEN).baseWidth, 1e-9)
        assertFalse(back.configFor(Tool.PEN).pressureEnabled)
        assertEquals(2, back.activeColor)
        assertEquals(original.toolbarColorsDark, back.toolbarColorsDark)
        assertEquals(original.toolbarColorsLight, back.toolbarColorsLight)
        assertEquals(1.5, back.renderScale, 1e-9)
        assertTrue(back.sidebarVisible)
        assertEquals("light", back.prefs.uiAppearance)
        assertEquals(PageSize.LETTER, back.prefs.defaultPageSize)
        assertEquals(Orientation.LANDSCAPE, back.prefs.defaultPageOrientation)
        assertEquals(Rgba(20, 20, 20, 255), back.prefs.pageColor)
        assertTrue(back.prefs.hidePageBorders)
    }

    @Test fun lastCanvasToolRoundTripsAndDropsToolsTheCanvasCannotArm() {
        assertEquals(Tool.TAPE, Settings.fromJson(Settings(lastCanvasTool = Tool.TAPE).toJson()).lastCanvasTool)
        assertEquals(Tool.PEN, Settings.fromJson(Settings(lastCanvasTool = Tool.MARKUP).toJson()).lastCanvasTool)
    }

    @Test fun lastCanvasPenAndSelectionRoundTripAndDropToolsOutsideTheirFamily() {
        val back = Settings.fromJson(Settings(lastCanvasPen = Tool.CALLIGRAPHY, lastCanvasSelection = Tool.LASSO).toJson())
        assertEquals(Tool.CALLIGRAPHY, back.lastCanvasPen)
        assertEquals(Tool.LASSO, back.lastCanvasSelection)
        val wrong = Settings.fromJson(Settings(lastCanvasPen = Tool.LASSO, lastCanvasSelection = Tool.PEN).toJson())
        assertEquals(Tool.PEN, wrong.lastCanvasPen)
        assertEquals(Tool.SELECT, wrong.lastCanvasSelection)
    }

    @Test fun theSpeedPensSmoothingAndTopSpeedRoundTrip() {
        val speed = com.neddy.nnotes.core.tools.ToolDefaults.configFor(Tool.SPEED).copy(speedSmoothing = 0.6, speedTop = 0.9)
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.SPEED to speed)).toJson()).configFor(Tool.SPEED)
        assertEquals(0.6, back.speedSmoothing, 1e-9)
        assertEquals(0.9, back.speedTop, 1e-9)
    }

    @Test fun stabilizationRoundTripsPerPen() {
        val pen = com.neddy.nnotes.core.tools.ToolDefaults.configFor(Tool.PEN).copy(stabilize = true, stabilizeTrail = 7.2, stabilizeCrossover = 30.0)
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.PEN to pen)).toJson())
        assertEquals(true, back.configFor(Tool.PEN).stabilize)
        assertEquals(7.2, back.configFor(Tool.PEN).stabilizeTrail, 1e-9)
        assertEquals(30.0, back.configFor(Tool.PEN).stabilizeCrossover, 1e-9)
        assertEquals(false, back.configFor(Tool.HIGHLIGHTER).stabilize)
    }

    @Test fun expandRangeIsRememberedAndReadFromOlderWidths() {
        val pen = com.neddy.nnotes.core.tools.ToolDefaults.configFor(Tool.PEN)
        val shape = com.neddy.nnotes.core.tools.ShapeConfig(strokeWidth = 2.5, expandRange = true)
        val json = Settings(tools = mapOf(Tool.PEN to pen.copy(expandRange = true)), shapeConfig = shape).toJson()
        assertTrue(Settings.fromJson(json).configFor(Tool.PEN).expandRange)
        assertEquals(shape, Settings.fromJson(json).shapeConfig)

        fun saved(width: Double) = Settings(tools = mapOf(Tool.PEN to pen.copy(baseWidth = width))).toJson()
            .also { it.getJSONObject("tools").getJSONObject("pen").remove("expand_range") }
        assertTrue(Settings.fromJson(saved(2.5)).configFor(Tool.PEN).expandRange)
        assertTrue(Settings.fromJson(saved(40.0)).configFor(Tool.PEN).expandRange)
        assertFalse(Settings.fromJson(saved(3.0)).configFor(Tool.PEN).expandRange)
    }

    @Test fun theMarkupToolsModeAndIntensityRoundTrip() {
        val markup = com.neddy.nnotes.core.tools.ToolConfig(markupMode = com.neddy.nnotes.core.tools.MarkupMode.SQUIGGLY, markupIntensity = 0.8)
        val back = Settings.fromJson(Settings(tools = mapOf(Tool.MARKUP to markup)).toJson())
        assertEquals(com.neddy.nnotes.core.tools.MarkupMode.SQUIGGLY, back.configFor(Tool.MARKUP).markupMode)
        assertEquals(0.8, back.configFor(Tool.MARKUP).markupIntensity, 1e-9)
        val wild = Settings(tools = mapOf(Tool.MARKUP to markup)).toJson()
        wild.getJSONObject("tools").getJSONObject("markup").put("markup_intensity", 7.0)
        assertEquals(1.0, Settings.fromJson(wild).configFor(Tool.MARKUP).markupIntensity, 1e-9)
    }

    @Test fun theEraserTakesTextMarkupsUnlessSwitchedOff() {
        assertTrue(Settings().configFor(Tool.ERASER).eraseMarkups)
        val off = Settings().configFor(Tool.ERASER).copy(eraseMarkups = false)
        val json = Settings(tools = mapOf(Tool.ERASER to off)).toJson()
        assertFalse(Settings.fromJson(json).configFor(Tool.ERASER).eraseMarkups)
        // Settings saved before the switch existed read as on.
        json.getJSONObject("tools").getJSONObject("eraser").remove("erase_markups")
        assertTrue(Settings.fromJson(json).configFor(Tool.ERASER).eraseMarkups)
    }

    @Test fun kindFiltersSaveWhatIsOffAndMigrateTheOldLists() {
        val cfg = Settings().configFor(Tool.LASSO).copy(selectKinds = K.ALL - K.TEXT, erasableKinds = setOf(K.INK))
        val json = Settings(tools = mapOf(Tool.LASSO to cfg)).toJson()
        val saved = json.getJSONObject("tools").getJSONObject("lasso")
        assertEquals("[\"text\"]", saved.getJSONArray("select_kinds_off").toString())
        assertFalse(saved.has("select_kinds") || saved.has("select_kinds_v2"))
        val back = Settings.fromJson(json).configFor(Tool.LASSO)
        assertEquals(K.ALL - K.TEXT, back.selectKinds)
        assertEquals(setOf(K.INK), back.erasableKinds)
        // Old full lists: highlighter joins ink when saved before it had a kind, unknown kinds stay off.
        saved.remove("select_kinds_off"); saved.remove("erasable_kinds_off")
        saved.put("select_kinds", org.json.JSONArray(listOf("ink", "text"))).put("erasable_kinds", org.json.JSONArray(listOf("shapes")))
        val old = Settings.fromJson(json).configFor(Tool.LASSO)
        assertEquals(setOf(K.INK, K.HIGHLIGHTER, K.TEXT), old.selectKinds)
        assertEquals(setOf(K.SHAPES), old.erasableKinds)
        saved.put("select_kinds_v2", true)
        assertEquals(setOf(K.INK, K.TEXT), Settings.fromJson(json).configFor(Tool.LASSO).selectKinds)
    }

    @Test fun theTapeToolsModeAndPatternRoundTrip() {
        val d = Settings().configFor(Tool.TAPE)
        assertEquals(com.neddy.nnotes.core.model.TapeItem.DEFAULT_WIDTH, d.baseWidth, 0.0)
        assertEquals("new tape is striped", com.neddy.nnotes.core.model.TapePattern.STRIPES, d.tapePattern)
        val tape = d.copy(tapeMode = com.neddy.nnotes.core.model.TapeMode.FREEHAND, tapePattern = com.neddy.nnotes.core.model.TapePattern.DOTS, baseWidth = 64.0)
        val json = Settings(tools = mapOf(Tool.TAPE to tape)).toJson()
        val back = Settings.fromJson(json).configFor(Tool.TAPE)
        assertEquals(com.neddy.nnotes.core.model.TapeMode.FREEHAND, back.tapeMode)
        assertEquals(com.neddy.nnotes.core.model.TapePattern.DOTS, back.tapePattern)
        assertEquals(64.0, back.baseWidth, 0.0)
    }

    @Test fun scribbleToEraseIsOffUnlessSwitchedOn() {
        assertFalse(Settings().configFor(Tool.ERASER).scribbleErase)
        val on = Settings().configFor(Tool.ERASER).copy(scribbleErase = true)
        val json = Settings(tools = mapOf(Tool.ERASER to on)).toJson()
        assertTrue(Settings.fromJson(json).configFor(Tool.ERASER).scribbleErase)
        // Settings saved before the switch existed read as off.
        json.getJSONObject("tools").getJSONObject("eraser").remove("scribble_erase")
        assertFalse(Settings.fromJson(json).configFor(Tool.ERASER).scribbleErase)
    }

    @Test fun everyTapGestureMappingRoundTrips() {
        val prefs = Preferences(
            twoFingerTap = "undo",
            threeFingerTap = "redo",
            stylusDoubleTap = "toggle_eraser",
            stylusButtonTap = "toggle_pan",
        )
        val back = Settings.fromJson(Settings(prefs = prefs).toJson()).prefs
        assertEquals("undo", back.twoFingerTap)
        assertEquals("redo", back.threeFingerTap)
        assertEquals("toggle_eraser", back.stylusDoubleTap)
        assertEquals("toggle_pan", back.stylusButtonTap)
    }

    @Test fun theOldAutomaticallySwitchOffBecomesNever() {
        assertEquals(0, Preferences.fromJson(JSONObject().put("sync_auto", false).put("sync_interval_minutes", 30)).syncIntervalMinutes)
        assertEquals(0, Preferences.fromJson(JSONObject().put("filen_auto_sync", false)).syncIntervalMinutes)
        assertEquals(0, Preferences.fromJson(JSONObject().put("sync_auto", true).put("sync_interval_minutes", 0)).syncIntervalMinutes)
        assertEquals(30, Preferences.fromJson(JSONObject().put("sync_interval_minutes", 30)).syncIntervalMinutes)
        assertEquals(1440, Preferences.fromJson(JSONObject()).syncIntervalMinutes)
    }

    @Test fun snapRotationKeepsTheOld90SwitchAndOnlyKnownSteps() {
        assertEquals(90, Preferences.fromJson(JSONObject().put("snap_rotation_90", true)).snapRotationStep)
        assertEquals(1, Preferences.fromJson(JSONObject().put("snap_rotation_90", false)).snapRotationStep)
        assertEquals(15, Preferences.fromJson(JSONObject().put("snap_rotation_90", true).put("snap_rotation_step", 15)).snapRotationStep)
        assertEquals(1, Preferences.fromJson(JSONObject().put("snap_rotation_step", 7)).snapRotationStep)
        assertEquals(45, Preferences.fromJson(JSONObject().put("snap_rotation", true).put("snap_rotation_step", 45)).snapRotationStep)
        val back = Preferences.fromJson(Preferences(snapRotation = false, snapRotationStep = 90).toJson())
        assertEquals(false, back.snapRotation)
        assertEquals(90, back.snapRotationStep)
    }

    @Test fun neverRoundTripsAndKeepsOlderVersionsOff() {
        val json = Settings(prefs = Preferences(syncIntervalMinutes = 0)).toJson()
        assertFalse(json.getJSONObject("prefs").getBoolean("sync_auto"))
        assertEquals(0, Settings.fromJson(json).prefs.syncIntervalMinutes)
        assertEquals(120, Settings.fromJson(Settings(prefs = Preferences(syncIntervalMinutes = 120)).toJson()).prefs.syncIntervalMinutes)
    }

    @Test fun redmiFirstButtonBecomesTheFirstButtonsTap() {
        fun tapOf(prefs: JSONObject) = Settings.fromJson(JSONObject().put("prefs", prefs)).prefs.stylusButtonTap
        assertEquals("toggle_lasso", tapOf(JSONObject().put("stylus_button_1_tap", "toggle_lasso")))
        // A tap already set on the first button keeps it.
        assertEquals("undo", tapOf(JSONObject().put("stylus_button_tap", "undo").put("stylus_button_1_tap", "toggle_lasso")))
        assertFalse(Settings(prefs = Preferences(stylusButtonTap = "undo")).toJson().getJSONObject("prefs").has("stylus_button_1_tap"))
    }

    @Test fun secondSideButtonPansUntilSetOtherwise() {
        assertEquals("pan", Settings.fromJson(JSONObject()).prefs.penButton2Tool)
        val back = Settings.fromJson(Settings(prefs = Preferences(penButton2Tool = "select")).toJson()).prefs
        assertEquals("select", back.penButton2Tool)
        assertEquals("eraser", back.penButtonTool)
    }

    @Test fun frontBufferingIsOnUntilItIsTurnedOff() {
        // Settings written before the switch existed, which is every install that has one.
        assertFalse(Settings.fromJson(JSONObject()).prefs.disableFrontBuffering)
        val back = Settings.fromJson(Settings(prefs = Preferences(disableFrontBuffering = true)).toJson()).prefs
        assertTrue(back.disableFrontBuffering)
    }

    @Test fun headingBookmarksAreOnUntilTurnedOff() {
        assertTrue(Settings.fromJson(JSONObject()).prefs.pdfHeadingBookmarks)
        val back = Settings.fromJson(Settings(prefs = Preferences(pdfHeadingBookmarks = false)).toJson()).prefs
        assertFalse(back.pdfHeadingBookmarks)
    }

    @Test fun hiddenLayersStayOutOfAPdfUntilTurnedOn() {
        assertFalse(Settings.fromJson(JSONObject()).prefs.pdfAllLayers)
        assertTrue(Settings.fromJson(Settings(prefs = Preferences(pdfAllLayers = true)).toJson()).prefs.pdfAllLayers)
    }

    @Test fun autoScrollSpeedRoundTripsAndStaysInRange() {
        assertEquals(Preferences.AUTOSCROLL_DEFAULT, Settings.fromJson(JSONObject()).prefs.autoScrollSpeed)
        assertEquals(37, Settings.fromJson(Settings(prefs = Preferences(autoScrollSpeed = 37)).toJson()).prefs.autoScrollSpeed)
        val wild = Settings(prefs = Preferences(autoScrollSpeed = 5000)).toJson()
        assertEquals(Preferences.AUTOSCROLL_MAX, Settings.fromJson(wild).prefs.autoScrollSpeed)
    }

    @Test fun customPageSizeRoundTripsAndSizesANewPage() {
        val prefs = Preferences(
            defaultPageSize = PageSize.CUSTOM,
            defaultPageOrientation = Orientation.LANDSCAPE,
            customPageWidthMm = 254.0,
            customPageHeightMm = 127.0,
        )
        val back = Settings.fromJson(Settings(prefs = prefs).toJson()).prefs
        assertEquals(PageSize.CUSTOM, back.defaultPageSize)
        assertEquals(254.0, back.customPageWidthMm, 1e-9)
        assertEquals(127.0, back.customPageHeightMm, 1e-9)
        // Taken as typed: the landscape chip does not swap a custom page's sides.
        val (w, h) = back.newPagePixels(150)
        assertEquals(1500.0, w, 1e-6)
        assertEquals(750.0, h, 1e-6)
    }

    @Test fun aNamedSizeStillFollowsTheOrientation() {
        val prefs = Preferences(defaultPageSize = PageSize.LEGAL, defaultPageOrientation = Orientation.LANDSCAPE)
        val (w, h) = prefs.newPagePixels(150)
        assertEquals(PageSize.mmToPx(355.6, 150), w, 1e-6)
        assertEquals(PageSize.mmToPx(215.9, 150), h, 1e-6)
    }

    @Test fun anOutOfRangeCustomSideIsPulledBackIn() {
        val o = JSONObject().put(
            "prefs",
            JSONObject().put("custom_page_width_mm", 9000.0).put("custom_page_height_mm", 0.0),
        )
        val back = Settings.fromJson(o).prefs
        assertEquals(PageSize.CUSTOM_MAX_MM, back.customPageWidthMm, 1e-9)
        assertEquals(PageSize.CUSTOM_MIN_MM, back.customPageHeightMm, 1e-9)
    }

    @Test fun malformedAppearanceFallsBackToSystem() {
        val o = JSONObject().put("prefs", JSONObject().put("ui_appearance", "rainbow"))
        assertEquals("system", Settings.fromJson(o).prefs.uiAppearance)
    }

    @Test fun toolbarColorsPaddedToFifteen() {
        val o = JSONObject().put(
            "toolbar_colors",
            org.json.JSONArray().put(org.json.JSONArray().put(0).put(0).put(0).put(255)),
        )
        val s = Settings.fromJson(o)
        assertEquals(15, s.toolbarColorsDark.size)
        assertEquals(15, s.toolbarColorsLight.size)
    }

    // The single swatch set every version before the light and dark sets wrote.
    private val oldSwatches = listOf(
        Rgba(0, 230, 118), Rgba(236, 236, 236), Rgba(255, 92, 92), Rgba(255, 199, 64), Rgba(88, 196, 255),
        Rgba(199, 134, 255), Rgba(128, 128, 128), Rgba(255, 145, 60), Rgba(255, 105, 180), Rgba(70, 120, 255),
        Rgba(190, 240, 60), Rgba(0, 190, 180), Rgba(160, 110, 70), Rgba(40, 60, 140), Rgba(20, 20, 20),
    )

    private fun oldSettings(colors: List<Rgba>) = JSONObject().put("toolbar_colors", org.json.JSONArray().apply {
        colors.forEach { put(org.json.JSONArray().put(it.r).put(it.g).put(it.b).put(it.a)) }
    })

    @Test fun untouchedSwatchesTakeTheNewLightAndDarkSets() {
        for (saved in listOf(oldSwatches, oldSwatches.take(5))) {
            val s = Settings.fromJson(oldSettings(saved))
            assertEquals(InkPalette.dark, s.toolbarColorsDark)
            assertEquals(InkPalette.light, s.toolbarColorsLight)
        }
    }

    @Test fun editedSwatchesServeBothAppearancesUntilOneIsEdited() {
        val edited = oldSwatches.toMutableList().also { it[3] = Rgba(1, 2, 3) }
        val s = Settings.fromJson(oldSettings(edited))
        assertEquals(edited, s.toolbarColorsDark)
        assertEquals(edited, s.toolbarColorsLight)
        val lightEdited = s.copy(toolbarColorsLight = edited.toMutableList().also { it[0] = Rgba(4, 5, 6) })
        val back = Settings.fromJson(lightEdited.toJson())
        assertEquals(edited, back.toolbarColorsDark)
        assertEquals(Rgba(4, 5, 6), back.toolbarColorsLight[0])
    }

    @Test fun theLegacyPresetsAreTheOldSwatches() {
        assertEquals(oldSwatches, InkPalette.legacyPresets)
        assertEquals(InkPalette.dark.size, InkPalette.light.size)
    }

    @Test fun toolbarColorCountDefaultsToFive() {
        assertEquals(5, Settings.fromJson(JSONObject()).toolbarColorCount)
    }

    @Test fun toolbarColorCountRoundTripsAndClamps() {
        assertEquals(15, Settings.fromJson(Settings(toolbarColorCount = 15).toJson()).toolbarColorCount)
        assertEquals(1, Settings.fromJson(Settings(toolbarColorCount = 0).toJson()).toolbarColorCount)
        assertEquals(15, Settings.fromJson(Settings(toolbarColorCount = 99).toJson()).toolbarColorCount)
    }

    @Test fun rememberColorDedupesAndCaps() {
        var s = Settings()
        repeat(30) { s = s.rememberColor(Rgba(it, it, it)) }
        assertEquals(24, s.recentColors.size)
        s = s.rememberColor(Rgba(5, 5, 5))
        assertEquals(Rgba(5, 5, 5, 255), s.recentColors.first())
        assertEquals(24, s.recentColors.size)
    }

    @Test fun swatchesStartAtTheirDefaultsAndWriteNothing() {
        val s = Settings.fromJson(JSONObject())
        SwatchRole.entries.forEach { assertEquals(it.defaults, s.swatchesFor(it)) }
        assertEquals(false, s.toJson().has("swatches"))
    }

    @Test fun aRecolouredSwatchRoundTripsAndLeavesOtherRolesAlone() {
        val s = Settings().withSwatch(SwatchRole.LINES, 2, Rgba(1, 2, 3))
        val back = Settings.fromJson(s.toJson())
        assertEquals(Rgba(1, 2, 3), back.swatchesFor(SwatchRole.LINES)[2])
        assertEquals(SwatchRole.LINES.defaults[0], back.swatchesFor(SwatchRole.LINES)[0])
        assertEquals(SwatchRole.PAPER.defaults, back.swatchesFor(SwatchRole.PAPER))
    }

    @Test fun aShortSavedSwatchListIsPaddedFromTheDefaults() {
        val o = JSONObject().put(
            "swatches",
            JSONObject().put("accent", org.json.JSONArray().put(org.json.JSONArray().put(9).put(9).put(9).put(255))),
        )
        val accent = Settings.fromJson(o).swatchesFor(SwatchRole.ACCENT)
        assertEquals(SwatchRole.COUNT, accent.size)
        assertEquals(Rgba(9, 9, 9), accent[0])
        assertEquals(SwatchRole.ACCENT.defaults[4], accent[4])
    }

    @Test fun recolouringAMissingSwatchChangesNothing() {
        val s = Settings()
        assertEquals(s, s.withSwatch(SwatchRole.PAPER, SwatchRole.COUNT, Rgba(1, 1, 1)))
    }

    @Test fun pageColorNullByDefault() {
        assertNull(Settings.fromJson(JSONObject()).prefs.pageColor)
    }

    @Test fun newNoteStyleEmptyByDefaultAndUnwritten() {
        val s = Settings.fromJson(JSONObject())
        assertTrue(s.newNoteStyle.isEmpty)
        assertFalse(s.toJson().has("new_note_style"))
    }

    @Test fun newNoteStyleRoundTrips() {
        val style = com.neddy.nnotes.core.model.PageStyle(
            pageColor = Rgba(255, 250, 230),
            template = "0123456789abcdef",
            patternColor = Rgba(100, 120, 140, 80),
            spacing = 48.0,
            accentColor = Rgba(200, 10, 10, 150),
            params = mapOf("rows" to 7.0),
            colors = mapOf("frame" to Rgba(1, 2, 3)),
        )
        val back = Settings.fromJson(Settings(newNoteStyle = style).toJson())
        assertEquals(style, back.newNoteStyle)
    }

    @Test fun newNoteStylePartialFieldsStayNull() {
        val style = com.neddy.nnotes.core.model.PageStyle(template = com.neddy.nnotes.core.model.PagePattern.LINES.id)
        val back = Settings.fromJson(Settings(newNoteStyle = style).toJson())
        assertEquals(style, back.newNoteStyle)
        assertNull(back.newNoteStyle.pageColor)
        assertNull(back.newNoteStyle.spacing)
    }

    @Test fun newCanvasBackgroundNullByDefaultAndUnwritten() {
        val s = Settings.fromJson(JSONObject())
        assertNull(s.newCanvasBackground)
        assertFalse(s.toJson().has("new_canvas_background"))
    }

    @Test fun newCanvasBackgroundRoundTrips() {
        val bg = com.neddy.nnotes.core.infinite.CanvasBackground(
            pattern = com.neddy.nnotes.core.model.PagePattern.DOTS,
            patternColor = Rgba(40, 60, 90, 120),
            spacing = 52.0,
            paperColor = Rgba(250, 244, 226),
        )
        val back = Settings.fromJson(Settings(newCanvasBackground = bg).toJson())
        assertEquals(bg, back.newCanvasBackground)
    }

    @Test fun newCanvasBackgroundKeepsThemePaperWhenUnset() {
        val bg = com.neddy.nnotes.core.infinite.CanvasBackground(pattern = com.neddy.nnotes.core.model.PagePattern.NONE)
        val back = Settings.fromJson(Settings(newCanvasBackground = bg).toJson())
        assertEquals(bg, back.newCanvasBackground)
        assertNull(back.newCanvasBackground?.paperColor)
    }

    @Test fun fingerDrawAutoCheckedDefaultsFalse() {
        assertFalse(Settings.fromJson(JSONObject()).fingerDrawAutoChecked)
    }

    @Test fun pdfNotificationsAskedDefaultsFalseAndRoundTrips() {
        assertFalse(Settings.fromJson(JSONObject()).pdfNotificationsAsked)
        assertTrue(Settings.fromJson(Settings(pdfNotificationsAsked = true).toJson()).pdfNotificationsAsked)
    }

    @Test fun fingerDrawAutoCheckedRoundTrips() {
        val back = Settings.fromJson(Settings(fingerDrawAutoChecked = true).toJson())
        assertTrue(back.fingerDrawAutoChecked)
    }

    @Test fun toolbarLayoutDefaultsWhenAbsent() {
        assertEquals(ToolbarLayout.DEFAULT, Settings.fromJson(JSONObject()).toolbarLayout)
    }

    @Test fun toolbarLayoutRoundTrips() {
        val custom = ToolbarLayout.DEFAULT.toggleVisible(2, 0).addSection()
        val back = Settings.fromJson(Settings(toolbarLayout = custom).toJson())
        assertEquals(custom, back.toolbarLayout)
    }

    @Test fun tapGesturesDefaultToNone() {
        val p = Preferences.fromJson(JSONObject())
        assertEquals("none", p.twoFingerTap)
        assertEquals("none", p.threeFingerTap)
    }

    @Test fun tapGesturesRoundTrip() {
        val back = Preferences.fromJson(
            Preferences(twoFingerTap = "undo", threeFingerTap = "toggle_eraser").toJson(),
        )
        assertEquals("undo", back.twoFingerTap)
        assertEquals("toggle_eraser", back.threeFingerTap)
    }

    @Test fun tapGestureMalformedFallsBackToNone() {
        val o = JSONObject().put("two_finger_tap", "explode")
        assertEquals("none", Preferences.fromJson(o).twoFingerTap)
    }

    @Test fun fingerDragsRoundTripAndFallBack() {
        val back = Preferences.fromJson(Preferences(oneFingerDrag = "lasso", twoFingerDrag = "eraser").toJson())
        assertEquals("lasso", back.oneFingerDrag)
        assertEquals("eraser", back.twoFingerDrag)
        val bad = Preferences.fromJson(JSONObject().put("one_finger_drag", "pen").put("two_finger_drag", "explode"))
        assertEquals("pan", bad.oneFingerDrag)
        assertEquals("zoom", bad.twoFingerDrag)
    }

    @Test fun fourFingerTapShowsTheDebugMenuByDefault() {
        assertEquals("debug", Preferences.fromJson(JSONObject()).fourFingerTap)
        assertEquals("debug", Preferences.fromJson(JSONObject().put("four_finger_tap", "explode")).fourFingerTap)
        assertEquals("none", Preferences.fromJson(Preferences(fourFingerTap = "none").toJson()).fourFingerTap)
    }

    @Test fun debugIsATapAction() {
        val back = Preferences.fromJson(Preferences(threeFingerTap = "debug").toJson())
        assertEquals("debug", back.threeFingerTap)
    }

    @Test fun startFullscreenNullByDefaultAndUnwritten() {
        assertNull(Preferences.fromJson(JSONObject()).startFullscreen)
        assertFalse(Preferences().toJson().has("start_fullscreen"))
    }

    @Test fun classicPaletteKeysAreDroppedOnLoad() {
        val o = JSONObject().put("accent_color", "#ff8a1e").put("oled_palette_style", "classic").put("dark_palette_style", "classic")
        val json = Preferences.fromJson(o).toJson()
        for (key in listOf("accent_color", "system_palette_style", "dark_palette_style", "light_palette_style", "oled_palette_style")) {
            assertFalse(key, json.has(key))
        }
    }

    @Test fun materialDefaultsUseSystemWithBubblegumReady() {
        val defaults = Preferences.fromJson(JSONObject())
        assertEquals(MaterialColourMode.SYSTEM, defaults.materialMode)
        assertEquals(MaterialColourMode.SYSTEM, Preferences().materialMode)
        assertEquals(Rgba(255, 107, 154), defaults.materialAccent)
        assertEquals(Rgba(122, 92, 255), defaults.materialSurface)
        val keys = listOf("material_mode", "material_seed", "material_single_seed", "material_dual_seed", "material_surface_seed", "material_surface_auto")
        for (key in keys) assertFalse(key, defaults.toJson().has(key))
    }

    @Test fun legacySingleToneLoadsAsAnAccentWithoutSurface() {
        val loaded = Preferences.fromJson(JSONObject().put("material_seed", "#2196f3"))
        assertEquals(MaterialColourMode.CUSTOM, loaded.materialMode)
        assertEquals(Rgba(33, 150, 243), loaded.materialAccent)
        assertNull(loaded.materialSurface)
        assertEquals(loaded, Preferences.fromJson(loaded.toJson()))
    }

    @Test fun legacyDualToneLoadsBothColours() {
        val loaded = Preferences.fromJson(JSONObject()
            .put("material_dual_tone", true).put("material_seed", "#800000")
            .put("material_surface_seed", "#000080"))
        assertEquals(MaterialColourMode.CUSTOM, loaded.materialMode)
        assertEquals(Rgba(128, 0, 0), loaded.materialAccent)
        assertEquals(Rgba(0, 0, 128), loaded.materialSurface)
        assertEquals(loaded, Preferences.fromJson(loaded.toJson()))
    }

    @Test fun legacyDualToneRetainsOldFallbackColours() {
        val json = JSONObject().put("material_dual_tone", true)
        val loaded = Preferences.fromJson(json)
        assertEquals(Preferences.LEGACY_ACCENT, loaded.materialAccent)
        assertEquals(Rgba(33, 150, 243), loaded.materialSurface)
        val classicAccent = Preferences.fromJson(json.put("accent_color", "#123456"))
        assertEquals(Rgba(18, 52, 86), classicAccent.materialAccent)
        assertEquals(classicAccent, Preferences.fromJson(classicAccent.toJson()))
    }

    @Test fun separateToneSeedsMergeOnTheActiveModesColours() {
        // Dual tone active, with an older single-tone accent saved beside it.
        val dual = Preferences.fromJson(JSONObject().put("material_mode", "dual").put("material_single_seed", "#009688")
            .put("material_seed", "#ff6b9a").put("material_dual_tone", true).put("material_surface_seed", "#7a5cff"))
        assertEquals(MaterialColourMode.CUSTOM, dual.materialMode)
        assertEquals(Rgba(255, 107, 154), dual.materialAccent)
        assertEquals(Rgba(122, 92, 255), dual.materialSurface)
        val single = Preferences.fromJson(JSONObject().put("material_mode", "single").put("material_single_seed", "#009688")
            .put("material_dual_seed", "#800000").put("material_surface_seed", "#000080"))
        assertEquals(Rgba(0, 150, 136), single.materialAccent)
        assertNull(single.materialSurface)
        assertEquals(Rgba(244, 67, 54), Preferences.fromJson(JSONObject().put("material_mode", "single")).materialAccent)
    }

    @Test fun olderVersionsStillReadTheColours() {
        val single = Preferences(materialMode = MaterialColourMode.CUSTOM, materialAccent = Rgba(4, 5, 6), materialSurface = null).toJson()
        assertEquals("single", single.getString("material_mode"))
        assertEquals("#040506", single.getString("material_single_seed"))
        val dual = Preferences(materialMode = MaterialColourMode.CUSTOM, materialAccent = Rgba(4, 5, 6), materialSurface = Rgba(7, 8, 9)).toJson()
        assertEquals("dual", dual.getString("material_mode"))
        assertEquals("#040506", dual.getString("material_dual_seed"))
        assertEquals("#070809", dual.getString("material_surface_seed"))
        assertTrue(dual.getBoolean("material_dual_tone"))
    }

    @Test fun untouchedMorningMovesToBubblegum() {
        // What a two-tone install that never changed its colours saved while Morning was the default.
        val loaded = Preferences.fromJson(JSONObject().put("material_mode", "dual")
            .put("material_seed", "#9a7c42").put("material_dual_tone", true).put("material_surface_seed", "#3d75e6"))
        assertEquals(MaterialColourMode.CUSTOM, loaded.materialMode)
        assertEquals(Preferences.DEFAULT_MATERIAL_ACCENT, loaded.materialAccent)
        assertEquals(Preferences.DEFAULT_MATERIAL_SURFACE, loaded.materialSurface)
        assertEquals(loaded, Preferences.fromJson(loaded.toJson()))
    }

    @Test fun morningChosenSinceBubblegumStays() {
        val morning = Preferences(materialMode = MaterialColourMode.CUSTOM,
            materialAccent = Rgba(154, 124, 66), materialSurface = Rgba(61, 117, 230))
        assertEquals(morning, Preferences.fromJson(morning.toJson()))
        val ownSurface = Preferences.fromJson(JSONObject().put("material_mode", "dual")
            .put("material_seed", "#9a7c42").put("material_dual_tone", true).put("material_surface_seed", "#000080"))
        assertEquals(Rgba(154, 124, 66), ownSurface.materialAccent)
        assertEquals(Rgba(0, 0, 128), ownSurface.materialSurface)
    }

    @Test fun customMaterialOptionsDefaultForgivingly() {
        for (value in listOf<Any>(JSONObject.NULL, "unknown", "medium", "high", 123, JSONObject())) {
            val p = Preferences.fromJson(JSONObject().put("material_style", value).put("material_contrast", value))
            assertEquals(MaterialStyle.TONAL_SPOT, p.materialStyle)
            assertFalse(p.toJson().has("material_contrast"))
        }
        val defaults = Preferences.fromJson(JSONObject())
        assertEquals(MaterialStyle.TONAL_SPOT, defaults.materialStyle)
        assertFalse(defaults.toJson().has("material_style"))
        assertFalse(defaults.toJson().has("material_contrast"))
    }

    @Test fun materialOptionsDefaultForgivingly() {
        for (value in listOf<Any>(JSONObject.NULL, "unknown", 123, JSONObject())) {
            val loaded = Preferences.fromJson(JSONObject()
                .put("material_mode", value).put("material_dual_tone", value)
                .put("material_seed", value).put("material_single_seed", value)
                .put("material_dual_seed", value).put("material_surface_seed", value))
            assertEquals(MaterialColourMode.SYSTEM, loaded.materialMode)
            assertEquals(Preferences.DEFAULT_MATERIAL_ACCENT, loaded.materialAccent)
            assertEquals(Preferences.DEFAULT_MATERIAL_SURFACE, loaded.materialSurface)
        }
    }

    @Test fun customColoursSurviveSystemColoursAndRestarts() {
        fun reload(p: Preferences) = Preferences.fromJson(p.toJson())
        for (surface in listOf(null, Rgba(10, 11, 12))) {
            val custom = reload(Preferences(materialMode = MaterialColourMode.CUSTOM, materialAccent = Rgba(7, 8, 9), materialSurface = surface))
            val system = reload(custom.copy(materialMode = MaterialColourMode.SYSTEM))
            assertFalse(system.toJson().has("material_seed"))
            assertFalse(system.toJson().has("material_dual_tone"))
            assertEquals(custom, reload(system.copy(materialMode = MaterialColourMode.CUSTOM)))
        }
    }

    @Test fun materialColoursAndStylesSurviveAllModesAndAppearanceSwitches() {
        for (style in MaterialStyle.entries) for (mode in MaterialColourMode.entries) for (surface in listOf(null, Rgba(0, 0, 128))) {
            val p = Preferences(materialMode = mode, materialAccent = Rgba(128, 0, 0), materialSurface = surface, materialStyle = style)
            assertEquals(p, Preferences.fromJson(p.toJson()))
            for (appearance in listOf("light", "dark", "oled", "system")) {
                val changed = p.copy(uiAppearance = appearance)
                assertEquals(changed, Preferences.fromJson(changed.toJson()))
            }
        }
    }

    @Test fun materialContrastRoundTripsAndRejectsOutOfRange() {
        for (level in listOf(-1.0, -0.3, 0.5, 1.0)) {
            val p = Preferences(materialContrast = level)
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
        assertEquals(0.0, Preferences.fromJson(JSONObject().put("material_contrast", 1.5)).materialContrast, 0.0)
    }

    @Test fun backgroundBrightnessRoundTripsAndRejectsOutOfRange() {
        for (level in listOf(-1.0, -0.3, 0.5, 1.0)) {
            val p = Preferences(backgroundBrightness = level)
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
        assertEquals(0.0, Preferences.fromJson(JSONObject().put("background_brightness", 1.5)).backgroundBrightness, 0.0)
    }

    @Test fun cornerStyleRoundTripsAndDefaultsToRounded() {
        for (style in CornerStyle.entries) {
            val p = Preferences(cornerStyle = style)
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
        assertEquals(CornerStyle.ROUNDED, Preferences.fromJson(JSONObject().put("corner_style", "blobby")).cornerStyle)
    }

    @Test fun toolbarLookRoundTripsAndDefaults() {
        for (size in ToolbarSize.entries) for (position in ToolbarPosition.entries) for (floating in listOf(false, true)) {
            val p = Preferences(toolbarLook = ToolbarLook(position, size, floating))
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
        val junk = JSONObject().put("toolbar_size", "huge").put("toolbar_position", "middle")
        assertEquals(ToolbarLook(), Preferences.fromJson(junk).toolbarLook)
        assertFalse(Preferences().toJson().has("toolbar_size"))
        assertFalse(Preferences().toJson().has("toolbar_position"))
        assertFalse(Preferences().toJson().has("toolbar_floating"))
    }

    @Test fun liquidGlassIsOffByDefaultAndRoundTrips() {
        assertFalse(Preferences().liquidGlass)
        assertEquals(Preferences.GLASS_DEFAULT, Preferences().glassIntensity)
        assertFalse(Preferences().toJson().has("liquid_glass"))
        assertFalse(Preferences().toJson().has("glass_intensity"))
        for (intensity in listOf(0, 37, 50, 100)) {
            val p = Preferences(liquidGlass = true, glassIntensity = intensity)
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
        assertEquals(100, Preferences.fromJson(JSONObject().put("glass_intensity", 250)).glassIntensity)
    }

    @Test fun defaultPresetsRoundTripInEveryMode() {
        for (mode in MaterialColourMode.entries) {
            val p = Preferences(materialMode = mode)
            assertEquals(p, Preferences.fromJson(p.toJson()))
        }
    }

    @Test fun startFullscreenRoundTrips() {
        assertEquals(false, Preferences.fromJson(Preferences(startFullscreen = false).toJson()).startFullscreen)
        assertEquals(true, Preferences.fromJson(Preferences(startFullscreen = true).toJson()).startFullscreen)
    }

    @Test fun markdownInputDefaultsOnAndRoundTrips() {
        assertTrue(Preferences().markdownInput)
        assertTrue(Settings.fromJson(JSONObject()).prefs.markdownInput)
        val off = Settings(prefs = Preferences(markdownInput = false))
        assertFalse(Settings.fromJson(off.toJson()).prefs.markdownInput)
    }

    @Test fun slashCommandsDefaultsOnAndRoundTrips() {
        assertTrue(Preferences().slashCommands)
        assertTrue(Settings.fromJson(JSONObject()).prefs.slashCommands)
        val off = Settings(prefs = Preferences(slashCommands = false))
        assertFalse(Settings.fromJson(off.toJson()).prefs.slashCommands)
    }

    @Test fun theTwoTypingPreferencesAreIndependent() {
        val s = Settings(prefs = Preferences(markdownInput = false, slashCommands = true))
        val back = Settings.fromJson(s.toJson()).prefs
        assertFalse(back.markdownInput)
        assertTrue(back.slashCommands)
    }


    @Test fun theShapeToolsChipFillAndHeadsRoundTrip() {
        val shape = com.neddy.nnotes.core.tools.ShapeConfig(
            preset = "arrow", fill = true, fillColor = com.neddy.nnotes.core.model.Rgba(1, 2, 3),
            headStart = com.neddy.nnotes.core.shapes.Head.FILLED_DIAMOND, headEnd = com.neddy.nnotes.core.shapes.Head.OPEN, n = 6, shapePage = 0,
        )
        val back = Settings.fromJson(Settings(shapeConfig = shape).toJson()).shapeConfig
        assertEquals(shape, back)
    }

    @Test fun thePerfectSwitchRoundTripsAndStartsOff() {
        val on = com.neddy.nnotes.core.tools.ShapeConfig(perfect = true)
        assertTrue(Settings.fromJson(Settings(shapeConfig = on).toJson()).shapeConfig.perfect)
        val older = JSONObject().put("tools", JSONObject().put("shape", JSONObject().put("shape", "rectangle")))
        assertFalse(Settings.fromJson(older).shapeConfig.perfect)
    }

    @Test fun anOldShapeSettingPicksItsChip() {
        val legacy = JSONObject().put("tools", JSONObject().put("shape", JSONObject().put("shape", "arrow").put("fill", true)))
        val c = Settings.fromJson(legacy).shapeConfig
        assertEquals("arrow", c.preset)
        assertEquals(com.neddy.nnotes.core.shapes.Head.OPEN, c.headEnd)
        assertTrue(c.fill)
    }

    @Test fun aChosenConnectorAndItsPageRoundTrip() {
        val shape = com.neddy.nnotes.core.tools.ShapeConfig().choose(com.neddy.nnotes.core.shapes.ConnectorPresets.byKey("uml_aggregation_elbow")!!)
            .copy(connectorPage = 1)
        val back = Settings.fromJson(Settings(shapeConfig = shape).toJson()).shapeConfig
        assertEquals(shape, back)
        assertEquals("uml_aggregation_elbow", back.connector!!.key)
    }

    @Test fun starredZoomsSurviveTheSettingsRoundTrip() {
        val starred = Settings(favoriteZooms = listOf(1.5f, 3f))
        assertEquals(starred.favoriteZooms, Settings.fromJson(starred.toJson()).favoriteZooms)
    }

    @Test fun pencilcaseItemsSurviveTheSettingsRoundTrip() {
        val items = listOf(
            com.neddy.nnotes.core.tools.PencilcaseItem(
                Tool.CALLIGRAPHY,
                com.neddy.nnotes.core.tools.ToolDefaults.configFor(Tool.CALLIGRAPHY).copy(baseWidth = 7.5, neon = true),
                color = Rgba(10, 20, 30, 255),
            ),
            com.neddy.nnotes.core.tools.PencilcaseItem(
                Tool.SHAPE,
                shape = com.neddy.nnotes.core.tools.ShapeConfig(strokeWidth = 5.0, dashed = true),
                color = Rgba(200, 0, 0, 255),
            ),
        )
        val back = Settings.fromJson(Settings(pencilcase = items).toJson()).pencilcase
        assertEquals(items.map { it.tool to it.color }, back.map { it.tool to it.color })
        assertEquals(items[0].config.copy(rgba = back[0].config.rgba), back[0].config)
        assertEquals(items[1].shape, back[1].shape)
    }

    @Test fun aSavedPencilcaseItemEqualsItsReloadedCopy() {
        val pen = com.neddy.nnotes.core.tools.PencilcaseItem.of(
            Tool.PEN,
            com.neddy.nnotes.core.tools.ToolDefaults.configFor(Tool.PEN).copy(rgba = Rgba(1, 2, 3, 255)),
            com.neddy.nnotes.core.tools.ShapeConfig(strokeWidth = 9.0),
            Rgba(10, 20, 30, 255),
        ).copy(name = "Fine liner")
        assertEquals(listOf(pen), Settings.fromJson(Settings(pencilcase = listOf(pen)).toJson()).pencilcase)
    }

    @Test fun aSavedPencilcaseTableKeepsItsSizeWidthAndColour() {
        fun table(cols: Int, width: Double, own: Rgba?) = com.neddy.nnotes.core.tools.PencilcaseItem.of(
            Tool.TABLE,
            com.neddy.nnotes.core.tools.ToolDefaults.configFor(Tool.TABLE),
            com.neddy.nnotes.core.tools.ShapeConfig(),
            Rgba(10, 20, 30, 255),
            com.neddy.nnotes.canvas.TableToolDefaults(
                cols = cols, rows = 5, color = own,
                look = com.neddy.nnotes.core.model.TableLook(
                    width,
                    com.neddy.nnotes.core.model.BoxStyle(Rgba(1, 2, 3, 64), Rgba(4, 5, 6, 255), 2.5, 8.0),
                    com.neddy.nnotes.core.model.TableLines(dashed = true, dashLength = 12.0, neon = true, neonStrength = 0.3),
                ),
            ),
        )
        val red = table(2, 4.0, Rgba(200, 0, 0, 255))
        assertEquals(Rgba(200, 0, 0, 255), red.color)
        assertEquals(Rgba(10, 20, 30, 255), table(2, 4.0, null).color)
        assertNotEquals(red, table(3, 4.0, Rgba(200, 0, 0, 255)))
        assertNotEquals(red, table(2, 6.0, Rgba(200, 0, 0, 255)))
        assertEquals(listOf(red), Settings.fromJson(Settings(pencilcase = listOf(red)).toJson()).pencilcase)
    }

    @Test fun pencilcaseDropsToolsItCannotHold() {
        val json = Settings().toJson().put("pencilcase", org.json.JSONArray().put(JSONObject().put("tool", "text")).put(JSONObject().put("tool", "nope")))
        assertEquals(emptyList<Any>(), Settings.fromJson(json).pencilcase)
    }

    @Test fun aSettingsFileWithoutStarredZoomsFallsBackToTheDefaults() {
        assertEquals(DEFAULT_FAVORITE_ZOOMS, Settings.fromJson(JSONObject()).favoriteZooms)
    }

    @Test fun starringAZoomAddsItAndStarringItAgainDropsIt() {
        val starred = Settings(favoriteZooms = listOf(2f)).toggleFavoriteZoom(3.25f)
        assertEquals(listOf(2f, 3.25f), starred.favoriteZooms)
        assertEquals(listOf(2f), starred.toggleFavoriteZoom(3.25f).favoriteZooms)
    }

    @Test fun aZoomWithinToleranceOfAStarredOneIsTheSameJump() {
        val starred = Settings(favoriteZooms = listOf(2f)).toggleFavoriteZoom(2f + ZOOM_MATCH_TOLERANCE / 2f)
        assertEquals(emptyList<Float>(), starred.favoriteZooms)
    }

    @Test fun theZoomBarIsOffUntilTurnedOn() {
        assertFalse(Settings.fromJson(JSONObject()).prefs.showZoomBar)
        assertTrue(Settings.fromJson(Settings(prefs = Preferences(showZoomBar = true)).toJson()).prefs.showZoomBar)
    }

    @Test fun savingPastTheCapKeepsTheNewZoom() {
        val full = Settings(favoriteZooms = (1..MAX_FAVORITE_ZOOMS).map { it * 0.25f })
        val saved = full.toggleFavoriteZoom(8f).favoriteZooms
        assertEquals(MAX_FAVORITE_ZOOMS, saved.size)
        assertEquals(8f, saved.last())
    }

    @Test fun theTextBoxDefaultsRoundTrip() {
        val box = com.neddy.nnotes.core.model.BoxDefaults(
            face = com.neddy.nnotes.core.pal.FontFace.SERIF,
            sizePt = 18.0,
            color = com.neddy.nnotes.core.model.Rgba(10, 20, 30, 255),
            box = com.neddy.nnotes.core.model.BoxStyle(
                fill = com.neddy.nnotes.core.model.Rgba(255, 241, 150, 255),
                border = com.neddy.nnotes.core.model.Rgba(0, 0, 0, 255),
                borderWidth = 2.5,
                corner = 8.0,
            ),
        )
        val back = Settings.fromJson(Settings().copy(textBox = box).toJson())
        assertEquals(box, back.textBox)
        // Unset, it stays the factory's and is not written.
        assertEquals(null, Settings.fromJson(Settings().toJson()).textBox)
    }

    @Test fun readerPositionsMarksAndThemeRoundTripAndTheOldDarkSwitchBecomesATheme() {
        val p = Preferences(
            readerTheme = "sepia", readerPaperLook = "old", readerTurnAnimation = false,
            readerPositions = mapOf("Book.epub" to 0.25f), readerMarks = mapOf("Book.epub" to listOf(ReaderMark(0.5f, "Half"))),
        )
        val back = Preferences.fromJson(p.toJson())
        assertEquals("sepia", back.readerTheme)
        assertEquals("old", back.readerPaperLook)
        assertFalse(back.readerTurnAnimation)
        assertEquals(0.25f, back.readerPositions["Book.epub"])
        assertEquals(listOf(ReaderMark(0.5f, "Half")), back.readerMarks["Book.epub"])
        assertEquals("dark", Preferences.fromJson(JSONObject().put("reader_dark", true)).readerTheme)
        assertEquals("auto", Preferences.fromJson(JSONObject()).readerTheme)
    }
}
