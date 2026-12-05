package com.neddy.nnotes.res

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringArrayResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.getStringArray

// Strings for code outside composition (toasts, notifications, messages), in the current locale.
// shortcut: blocks the caller while a strings file is first read (CMP caches it after), move hot callers to the suspend getters if that shows in traces.
fun str(res: StringResource, vararg args: Any): String = runBlocking { getString(res, *args) }

fun plural(res: PluralStringResource, quantity: Int, vararg args: Any): String = runBlocking { getPluralString(res, quantity, *args) }

fun strArray(res: StringArrayResource): Array<String> = runBlocking { getStringArray(res) }.toTypedArray()
