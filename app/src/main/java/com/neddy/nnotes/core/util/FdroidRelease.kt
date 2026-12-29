package com.neddy.nnotes.core.util

import org.json.JSONObject

/** The version F-Droid's package answer [json] suggests, when it is newer than [installed]; else null. */
fun newerFdroidRelease(json: String, installed: Int): String? {
    val o = JSONObject(json)
    val suggested = o.getInt("suggestedVersionCode")
    if (suggested <= installed) return null
    val packages = o.getJSONArray("packages")
    return (0 until packages.length()).map(packages::getJSONObject)
        .firstOrNull { it.getInt("versionCode") == suggested }?.getString("versionName") ?: suggested.toString()
}
