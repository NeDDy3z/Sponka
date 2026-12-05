package com.xnotes.canvas

import com.xnotes.core.model.Rgba

/** Column/row counts and line width for the next table drawn with the table tool. */
data class TableToolDefaults(val cols: Int, val rows: Int, val look: com.xnotes.core.model.TableLook, val color: Rgba? = null)
