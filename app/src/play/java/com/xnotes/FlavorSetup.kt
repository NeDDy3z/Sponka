package com.xnotes

import com.xnotes.platform.HandwritingOcr
import com.xnotes.sync.gdrive.FlavorSignIn
import com.xnotes.sync.gdrive.GoogleDriveService
import com.xnotes.ui.UpdatePrompt
import com.xnotes.ui.UpdateSection

fun installFlavor() {
    Flavor.handwriting = HandwritingOcr
    Flavor.cloudServices = listOf(GoogleDriveService)
    Flavor.signIn = { service, onBack, onSignedIn -> FlavorSignIn(service, onBack, onSignedIn) }
    Flavor.updatePrompt = { ed, ready, rebuilt -> UpdatePrompt(ed, ready, rebuilt) }
    Flavor.updateSection = { checkOnStartup, onCheckOnStartup -> UpdateSection(checkOnStartup, onCheckOnStartup) }
}
