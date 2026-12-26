package com.neddy.nnotes.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsMergeTest {
    private fun j(s: String) = JSONObject(s)

    @Test fun aNewDeviceTakesTheCloudSettings() {
        val out = SettingsSync.mergeSettings(null, j("""{"theme":"light","prefs":{"pen":1}}"""), j("""{"theme":"dark","prefs":{"pen":3}}"""))
        assertEquals("dark", out.getString("theme"))
        assertEquals(3, out.getJSONObject("prefs").getInt("pen"))
    }

    @Test fun eachKeyTakesTheSideThatChanged() {
        val base = j("""{"theme":"light","prefs":{"pen":1,"eraser":1}}""")
        val local = j("""{"theme":"light","prefs":{"pen":2,"eraser":1}}""")
        val remote = j("""{"theme":"dark","prefs":{"pen":1,"eraser":5}}""")
        val out = SettingsSync.mergeSettings(base, local, remote)
        assertEquals("dark", out.getString("theme"))
        assertEquals(2, out.getJSONObject("prefs").getInt("pen"))
        assertEquals(5, out.getJSONObject("prefs").getInt("eraser"))
    }

    @Test fun keysOnlyOnOneSideAreKept() {
        val out = SettingsSync.mergeSettings(j("{}"), j("""{"a":1}"""), j("""{"b":2}"""))
        assertEquals(1, out.getInt("a"))
        assertEquals(2, out.getInt("b"))
    }

    @Test fun keyOrderIsNoChange() {
        val base = j("""{"o":{"x":1,"y":2}}""")
        val local = j("""{"o":{"y":2,"x":1}}""")
        val out = SettingsSync.mergeSettings(base, local, j("""{"o":{"x":9,"y":9}}"""))
        assertEquals(9, out.getJSONObject("o").getInt("x"))
    }

    @Test fun kindsLeftOutStayOnThisDevice() {
        val all = setOf("browse_root", "prefs", "theme", "toolbar_layout", "pencilcase", "recent_docs")
        assertEquals(setOf("browse_root", "open_tabs", "template_usage"), SettingsSync.keptTopKeys(all, preferences = true, toolbars = true))
        val noToolbars = SettingsSync.keptTopKeys(all, preferences = true, toolbars = false)
        assertEquals(listOf(true, true, false, false), listOf("toolbar_layout", "pencilcase", "prefs", "theme").map { it in noToolbars })
        assertEquals(setOf("browse_root", "open_tabs", "template_usage", "prefs", "theme"), SettingsSync.keptTopKeys(all, preferences = false, toolbars = true))
    }

    @Test fun aKindSwitchedOnLaterTakesTheCloudUnlessChangedHere() {
        val toolbars = setOf("toolbar_layout")
        val cloud = j("""{"toolbar_layout":"cloud"}""")
        val local = j("""{"toolbar_layout":"default"}""")
        val base = j("{}").also { SettingsSync.keepHeld(it, null, local, toolbars) }
        assertEquals("cloud", SettingsSync.mergeSettings(base, local, cloud).getString("toolbar_layout"))
        assertEquals("mine", SettingsSync.mergeSettings(base, j("""{"toolbar_layout":"mine"}"""), cloud).getString("toolbar_layout"))
        val agreed = j("{}").also { SettingsSync.keepHeld(it, j("""{"toolbar_layout":"old"}"""), local, toolbars) }
        assertEquals("old", agreed.getString("toolbar_layout"))
    }

    @Test fun aKindJustSwitchedOnReadsTheCloudFirst() {
        val toolbars = setOf("toolbar_layout")
        val base = j("{}").also { SettingsSync.keepHeld(it, null, j("{}"), toolbars) }
        assertEquals(true, SettingsSync.switchedOn(base, emptySet()))
        assertEquals(false, SettingsSync.switchedOn(base, toolbars))
        assertEquals(false, SettingsSync.switchedOn(null, emptySet()))
    }

    @Test fun keysNotSyncedHereKeepTheirCloudValues() {
        val out = j("""{"theme":"dark","pencilcase":[1]}""")
        SettingsSync.restoreHeld(out, j("""{"toolbar_layout":"cloud"}"""), setOf("toolbar_layout", "pencilcase"))
        assertEquals("cloud", out.getString("toolbar_layout"))
        assertEquals(false, out.has("pencilcase"))
        assertEquals("dark", out.getString("theme"))
    }
}
