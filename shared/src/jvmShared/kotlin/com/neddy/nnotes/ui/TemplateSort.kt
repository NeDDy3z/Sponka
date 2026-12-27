package com.neddy.nnotes.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.neddy.nnotes.res.*
import com.neddy.nnotes.core.util.NaturalOrder
import com.neddy.nnotes.platform.TemplateLibrary
import com.neddy.nnotes.settings.TemplateSort
import com.neddy.nnotes.settings.TemplateUse
import org.jetbrains.compose.resources.stringResource

/** Orders templates by [sort]; equal ones, such as those never used, go A to Z. [TemplateSort.DEFAULT] keeps the order given. */
internal fun templateComparator(sort: TemplateSort, usage: Map<String, TemplateUse>): Comparator<TemplateLibrary.Entry> {
    fun last(e: TemplateLibrary.Entry) = usage[e.key]?.last ?: 0L
    fun count(e: TemplateLibrary.Entry) = usage[e.key]?.count ?: 0
    val byName = compareBy<TemplateLibrary.Entry, String>(NaturalOrder) { it.template.name }
    return when (sort) {
        TemplateSort.DEFAULT -> Comparator { _, _ -> 0 }
        TemplateSort.A_TO_Z -> byName
        TemplateSort.Z_TO_A -> byName.reversed()
        TemplateSort.LAST_USED -> compareByDescending(::last).then(byName)
        TemplateSort.LONGEST_UNUSED -> compareBy(::last).then(byName)
        TemplateSort.MOST_USED -> compareByDescending(::count).then(byName)
        TemplateSort.LEAST_USED -> compareBy(::count).then(byName)
    }
}

@Composable
internal fun templateSortLabel(sort: TemplateSort): String = stringResource(
    when (sort) {
        TemplateSort.DEFAULT -> Res.string.default_choice
        TemplateSort.A_TO_Z -> Res.string.sort_a_to_z
        TemplateSort.Z_TO_A -> Res.string.sort_z_to_a
        TemplateSort.LAST_USED -> Res.string.sort_last_used
        TemplateSort.LONGEST_UNUSED -> Res.string.sort_longest_unused
        TemplateSort.MOST_USED -> Res.string.sort_most_used
        TemplateSort.LEAST_USED -> Res.string.sort_least_used
    },
)

/** The template orders in a menu under [button], which is given what opens it. */
@Composable
internal fun TemplateSortMenu(sort: TemplateSort, onSort: (TemplateSort) -> Unit, button: @Composable (open: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        button { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            TemplateSort.entries.forEach { s ->
                ChoiceMenuItem(s == sort, onClick = { open = false; onSort(s) }) { fg -> Text(templateSortLabel(s), color = fg) }
            }
        }
    }
}
