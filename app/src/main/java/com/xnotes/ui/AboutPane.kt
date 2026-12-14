package com.xnotes.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.BuildConfig
import com.xnotes.R
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor

// n-notes: this fork. xnotes: the original project it's built on.
private const val N_REPO_URL = "https://github.com/NeDDy3z/Sponka"
private const val N_ISSUES_URL = "https://github.com/NeDDy3z/Sponka/issues/new"
private const val N_WIKI_URL = "https://github.com/NeDDy3z/Sponka/wiki"
private const val N_ROADMAP_URL = "https://github.com/users/NeDDy3z/projects/6"
private const val XNOTES_REPO_URL = "https://github.com/shardulvs/xnotes-android"
private const val PROCRAFT_REPO_URL = "https://github.com/artcraft-android/procraft"
private const val SITE_URL = "https://sponka.neddy.dev"

// GitHub logins shown on the About pane.
private val TEAM = listOf("NeDDy3z" to R.string.about_role_owner, "failure-404" to R.string.about_role_manager)
private val THANKS = listOf(
    "shardulvs" to R.string.about_role_xnotes,
    "Luciana650" to R.string.about_role_tester,
    "rrcccontreras" to R.string.about_role_tester,
    "frpacificus" to R.string.about_role_tester,
)

/**
 * The About backstage pane: app identity + the one place that points users back at the
 * project. Since the app ships with no accounts or telemetry, these links are the only
 * feedback channel. The bug/feature links open GitHub's new-issue form with the body
 * pre-filled (app version + device + OS for bug reports). Back from here returns to Home.
 * Laid out in the same cards and rows as Preferences.
 */
@Composable
fun AboutPane() {
    val palette = LocalPalette.current
    val ctx = LocalContext.current

    val version = remember {
        runCatching {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            val code = PackageInfoCompat.getLongVersionCode(pi)
            "${pi.versionName} ($code)"
        }.getOrDefault("")
    }

    fun open(url: String) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PrefCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Image(
                        painterResource(R.drawable.sponka_logo), contentDescription = null, modifier = Modifier.size(56.dp),
                        colorFilter = ColorFilter.tint(palette.accent.toComposeColor()),
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Sponka", color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Spacer(Modifier.height(2.dp))
                        PrefHelp(stringResource(R.string.about_fork_tagline))
                        if (version.isNotEmpty()) {
                            // Tap to copy, so a version string is easy to paste into a report.
                            Tooltip(stringResource(R.string.copy_version)) {
                                Row(
                                    Modifier.clip(MaterialTheme.shapes.small).clickable { copyVersion(ctx, version) }.padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.version_n, version), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(XnotesIcons.copy, stringResource(R.string.copy_version), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                    }
                }
            }

            LinkCard(
                stringResource(R.string.about_help_docs),
                AboutLink(XnotesIcons.bookOpen, stringResource(R.string.about_wiki)) { open(N_WIKI_URL) },
                AboutLink(XnotesIcons.info, stringResource(R.string.about_faq)) { open("$N_WIKI_URL/FAQ") },
                AboutLink(XnotesIcons.magicWand, stringResource(R.string.about_tips)) { open("$N_WIKI_URL/Tips-and-hidden-features") },
                AboutLink(XnotesIcons.map, stringResource(R.string.about_roadmap)) { open(N_ROADMAP_URL) },
            )
            // The fork's own feedback channel: issues land on the n-notes repo.
            LinkCard(
                stringResource(R.string.help_make_n_notes_better),
                AboutLink(XnotesIcons.star, stringResource(R.string.star_on_github)) { open(N_REPO_URL) },
                AboutLink(XnotesIcons.bug, stringResource(R.string.report_bug)) { open(bugReportUrl(N_ISSUES_URL, version)) },
                AboutLink(XnotesIcons.idea, stringResource(R.string.request_feature)) { open(featureRequestUrl(N_ISSUES_URL)) },
            )
            for ((title, people) in listOf(R.string.about_team to TEAM, R.string.about_special_thanks to THANKS)) {
                LinkCard(
                    stringResource(title),
                    *people.map { (login, role) -> AboutLink(XnotesIcons.github, "@$login", stringResource(role)) { open("https://github.com/$login") } }.toTypedArray(),
                )
            }
            LinkCard(
                stringResource(R.string.about_legal),
                AboutLink(XnotesIcons.info, stringResource(R.string.about_license)) { open("$N_REPO_URL/blob/master/LICENSE") },
                AboutLink(XnotesIcons.info, stringResource(R.string.about_privacy)) { open("$SITE_URL/privacy-policy") },
                AboutLink(XnotesIcons.info, stringResource(R.string.about_terms)) { open("$SITE_URL/tos") },
            )
            LinkCard(
                null,
                AboutLink(XnotesIcons.github, stringResource(R.string.about_based_on) + "xnotes ${BuildConfig.UPSTREAM_VERSION_NAME}") { open(XNOTES_REPO_URL) },
                AboutLink(XnotesIcons.brush, stringResource(R.string.about_painting_engine) + "ProCraft 0.0.9-beta (00cab1f)") { open(PROCRAFT_REPO_URL) },
            )
        }
    }
}

private class AboutLink(val icon: ImageVector, val label: String, val detail: String? = null, val onClick: () -> Unit)

/** A Preferences card of link rows: accent glyph, label, and a chevron, split by dividers. */
@Composable
private fun LinkCard(title: String?, vararg links: AboutLink) {
    val palette = LocalPalette.current
    PrefCard(title, spacing = 0.dp) {
        links.forEachIndexed { i, link ->
            if (i > 0) CardDivider(start = 36.dp)
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = link.onClick).padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(link.icon, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(link.label, color = palette.text.toComposeColor(), fontSize = 16.sp)
                    link.detail?.let { PrefHelp(it) }
                }
                Icon(XnotesIcons.chevronRight, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun copyVersion(ctx: Context, version: String) {
    runCatching {
        val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clip.setPrimaryClip(ClipData.newPlainText("sponka version", "Sponka $version"))
        Toast.makeText(ctx, ctx.getString(R.string.version_copied), Toast.LENGTH_SHORT).show()
    }
}

/** GitHub new-issue link with a bug template and the reporter's version/device/OS pre-filled. */
private fun bugReportUrl(issuesUrl: String, version: String): String {
    val body = """
        **What happened?**


        **Steps to reproduce**
        1.
        2.

        **What did you expect instead?**


        ---
        Sponka ${version.ifEmpty { "(unknown)" }}
        ${Build.MANUFACTURER} ${Build.MODEL}
        Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
    """.trimIndent()
    return "$issuesUrl?title=${Uri.encode("[Bug] ")}&body=${Uri.encode(body)}"
}

/** GitHub new-issue link with a lightweight feature template. */
private fun featureRequestUrl(issuesUrl: String): String {
    val body = """
        **What would you like to see added?**

    """.trimIndent()
    return "$issuesUrl?title=${Uri.encode("[Feature] ")}&body=${Uri.encode(body)}"
}
