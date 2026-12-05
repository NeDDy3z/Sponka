package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.model.Rgba

/** Column/row counts and line width for the next table drawn with the table tool. */
data class TableToolDefaults(val cols: Int, val rows: Int, val look: com.neddy.nnotes.core.model.TableLook, val color: Rgba? = null)
