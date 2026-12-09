package com.neddy.nnotes

import com.neddy.nnotes.platform.HandwritingOcr
import com.neddy.nnotes.sync.gdrive.FlavorSignIn
import com.neddy.nnotes.sync.gdrive.GoogleDriveService
import com.neddy.nnotes.ui.UpdatePrompt
import com.neddy.nnotes.ui.UpdateSection

fun installFlavor() {
    Flavor.handwriting = HandwritingOcr
    Flavor.cloudServices = listOf(GoogleDriveService)
    Flavor.signIn = { service, onBack, onSignedIn -> FlavorSignIn(service, onBack, onSignedIn) }
    Flavor.updatePrompt = { ed, ready, rebuilt -> UpdatePrompt(ed, ready, rebuilt) }
    Flavor.updateSection = { checkOnStartup, onCheckOnStartup -> UpdateSection(checkOnStartup, onCheckOnStartup) }
}
