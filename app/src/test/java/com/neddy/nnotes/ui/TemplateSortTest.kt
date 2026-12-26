package com.neddy.nnotes.ui

import com.neddy.nnotes.format.TemplateReader
import com.neddy.nnotes.platform.TemplateLibrary
import com.neddy.nnotes.settings.TemplateSort
import com.neddy.nnotes.settings.TemplateUse
import org.junit.Assert.assertEquals
import org.junit.Test

class TemplateSortTest {

    private fun entry(name: String, source: TemplateLibrary.Source = TemplateLibrary.Source.BUNDLED) =
        TemplateLibrary.Entry("key:$name", TemplateReader.read("""{ "xtemplate": 1, "name": "$name", "items": [] }"""), "", source)

    // Library order: built-ins, bundled, imports.
    private val entries = listOf(
        entry("Lines", TemplateLibrary.Source.BUILT_IN), entry("Dots", TemplateLibrary.Source.BUILT_IN),
        entry("Week 10"), entry("week 2"), entry("Agenda", TemplateLibrary.Source.IMPORTED),
    )

    private val usage = mapOf("key:Lines" to TemplateUse(5, 100L), "key:Agenda" to TemplateUse(2, 300L), "key:week 2" to TemplateUse(2, 200L))

    private fun order(sort: TemplateSort) = entries.sortedWith(templateComparator(sort, usage)).map { it.template.name }

    @Test fun defaultKeepsTheLibraryOrder() = assertEquals(entries.map { it.template.name }, order(TemplateSort.DEFAULT))

    @Test fun namesMixImportsInAndReadNumbersByValue() {
        assertEquals(listOf("Agenda", "Dots", "Lines", "week 2", "Week 10"), order(TemplateSort.A_TO_Z))
        assertEquals(listOf("Week 10", "week 2", "Lines", "Dots", "Agenda"), order(TemplateSort.Z_TO_A))
    }

    @Test fun neverUsedGoLastByLastUseAndFirstTheOtherWay() {
        assertEquals(listOf("Agenda", "week 2", "Lines", "Dots", "Week 10"), order(TemplateSort.LAST_USED))
        assertEquals(listOf("Dots", "Week 10", "Lines", "week 2", "Agenda"), order(TemplateSort.LONGEST_UNUSED))
    }

    @Test fun equalCountsGoByNameBothWays() {
        assertEquals(listOf("Lines", "Agenda", "week 2", "Dots", "Week 10"), order(TemplateSort.MOST_USED))
        assertEquals(listOf("Dots", "Week 10", "Agenda", "week 2", "Lines"), order(TemplateSort.LEAST_USED))
    }
}
