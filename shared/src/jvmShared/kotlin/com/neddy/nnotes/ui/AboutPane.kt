package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.PlatformContext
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
import com.neddy.nnotes.platform.LocalPlatformContext
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.res.*
import com.neddy.nnotes.platform.showToast
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import org.jetbrains.compose.resources.stringResource

// The project's links.
private const val N_REPO_URL = "https://github.com/NeDDy3z/Sponka"
private const val N_ISSUES_URL = "https://github.com/NeDDy3z/Sponka/issues/new"
private const val N_WIKI_URL = "https://github.com/NeDDy3z/Sponka/wiki"
private const val N_ROADMAP_URL = "https://github.com/users/NeDDy3z/projects/6"
private const val SITE_URL = "https://sponka.neddy.dev"

// GitHub logins shown on the About pane.
private val TEAM = listOf("NeDDy3z" to Res.string.about_role_owner, "failure-404" to Res.string.about_role_manager)
private val THANKS = listOf(
    "shardulvs" to Res.string.about_role_xnotes,
    "Luciana650" to Res.string.about_role_tester,
    "rrcccontreras" to Res.string.about_role_tester,
    "frpacificus" to Res.string.about_role_tester,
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
    val ctx = LocalPlatformContext.current

    val version = remember { com.neddy.nnotes.platform.appVersion(ctx) }

    fun open(url: String) {
        com.neddy.nnotes.platform.openUrl(ctx, url)
    }

    Column(
        Modifier.fillMaxSize().dragVerticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PrefCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Image(
                        painterResource(Res.drawable.sponka_logo), contentDescription = null, modifier = Modifier.size(56.dp),
                        colorFilter = ColorFilter.tint(palette.accent.toComposeColor()),
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Sponka", color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Spacer(Modifier.height(2.dp))
                        PrefHelp(stringResource(Res.string.about_fork_tagline))
                        if (version.isNotEmpty()) {
                            // Tap to copy, so a version string is easy to paste into a report.
                            Tooltip(stringResource(Res.string.copy_version)) {
                                Row(
                                    Modifier.clip(MaterialTheme.shapes.small).clickable { copyVersion(ctx, version) }.padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(Res.string.version_n, version), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(NnotesIcons.copy, stringResource(Res.string.copy_version), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                    }
                }
            }

            LinkCard(
                stringResource(Res.string.about_help_docs),
                AboutLink(NnotesIcons.bookOpen, stringResource(Res.string.about_wiki)) { open(N_WIKI_URL) },
                AboutLink(NnotesIcons.info, stringResource(Res.string.about_faq)) { open("$N_WIKI_URL/FAQ") },
                AboutLink(NnotesIcons.magicWand, stringResource(Res.string.about_tips)) { open("$N_WIKI_URL/Tips-and-hidden-features") },
                AboutLink(NnotesIcons.map, stringResource(Res.string.about_roadmap)) { open(N_ROADMAP_URL) },
            )
            // The fork's own feedback channel: issues land on the n-notes repo.
            LinkCard(
                stringResource(Res.string.help_make_n_notes_better),
                AboutLink(NnotesIcons.star, stringResource(Res.string.star_on_github)) { open(N_REPO_URL) },
                AboutLink(NnotesIcons.bug, stringResource(Res.string.report_bug)) { open(bugReportUrl(N_ISSUES_URL, version)) },
                AboutLink(NnotesIcons.idea, stringResource(Res.string.request_feature)) { open(featureRequestUrl(N_ISSUES_URL)) },
            )
            for ((title, people) in listOf(Res.string.about_team to TEAM, Res.string.about_special_thanks to THANKS)) {
                LinkCard(
                    stringResource(title),
                    *people.map { (login, role) -> AboutLink(NnotesIcons.github, "@$login", stringResource(role)) { open("https://github.com/$login") } }.toTypedArray(),
                )
            }
            LinkCard(
                stringResource(Res.string.about_legal),
                AboutLink(NnotesIcons.info, stringResource(Res.string.about_license)) { open("$N_REPO_URL/blob/master/LICENSE") },
                AboutLink(NnotesIcons.info, stringResource(Res.string.about_privacy)) { open("$SITE_URL/privacy-policy") },
                AboutLink(NnotesIcons.info, stringResource(Res.string.about_terms)) { open("$SITE_URL/tos") },
            )
        }
    }
}

private class AboutLink(val icon: ImageVector, val label: String, val detail: String? = null, val onClick: () -> Unit)

/** A Preferences card of link rows: accent glyph, label, and a chevron, split by dividers. */
@Composable
private fun LinkCard(title: String?, vararg links: AboutLink) {
    val palette = LocalPalette.current
    PrefCard(title, spacing = 0.dp, vertical = 4.dp) {
        links.forEach { link ->
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = link.onClick).padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(link.icon, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(link.label, color = palette.text.toComposeColor(), fontSize = 16.sp, lineHeight = 20.sp)
                    // A tight line, so a row with a detail keeps the same top and bottom space as the sides.
                    link.detail?.let { Text(it, color = palette.textDim.toComposeColor(), fontSize = 12.sp, lineHeight = 16.sp) }
                }
                Icon(NnotesIcons.chevronRight, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun copyVersion(ctx: PlatformContext, version: String) {
    runCatching {
        com.neddy.nnotes.platform.SystemClipboard.putText(ctx, "Sponka $version", "sponka version")
        showToast(ctx, str(Res.string.version_copied))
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
        ${com.neddy.nnotes.platform.hardwareModel()}
        ${com.neddy.nnotes.platform.systemDescription()}
    """.trimIndent()
    return "$issuesUrl?title=${java.net.URLEncoder.encode("[Bug] ", "UTF-8").replace("+", "%20")}&body=${java.net.URLEncoder.encode(body, "UTF-8").replace("+", "%20")}"
}

/** GitHub new-issue link with a lightweight feature template. */
private fun featureRequestUrl(issuesUrl: String): String {
    val body = """
        **What would you like to see added?**

    """.trimIndent()
    return "$issuesUrl?title=${java.net.URLEncoder.encode("[Feature] ", "UTF-8").replace("+", "%20")}&body=${java.net.URLEncoder.encode(body, "UTF-8").replace("+", "%20")}"
}
