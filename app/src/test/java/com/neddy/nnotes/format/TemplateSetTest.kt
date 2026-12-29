package com.neddy.nnotes.format

import com.neddy.nnotes.core.template.firstPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TemplateSetTest {
    private fun template(name: String, set: String? = null) =
        TemplateReader.read("""{ "xtemplate": 1, "name": "$name", ${set?.let { "\"set\": $it," }.orEmpty()} "items": [] }""")

    private fun page(id: String, n: Int) = template("$id $n", """{ "id": "$id", "name": "$id", "page": $n }""")

    @Test fun aSetIsListedByItsFirstPage() {
        val list = listOf(page("a", 2), template("plain"), page("a", 1), page("b", 3), page("b", 2))
        assertEquals(listOf("plain", "a 1", "b 2"), list.firstPages { it }.map { it.name })
    }

    @Test fun aTemplateWithoutAUsableSetStandsAlone() {
        assertNull(template("old").set)
        for (bad in listOf("3", "{}", """{ "id": "", "page": 1 }""", """{ "id": "a" }""", """{ "id": "a", "page": 0 }""")) assertNull(bad, template("x", bad).set)
        assertEquals(2, listOf(template("same"), template("same")).firstPages { it }.size)
    }
}
