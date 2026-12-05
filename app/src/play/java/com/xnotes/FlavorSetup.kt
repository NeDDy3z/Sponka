package com.xnotes

import com.xnotes.platform.HandwritingOcr
import com.xnotes.sync.gdrive.FlavorSignIn
import com.xnotes.sync.gdrive.GoogleDriveService

fun installFlavor() {
    Flavor.handwriting = HandwritingOcr
    Flavor.cloudServices = listOf(GoogleDriveService)
    Flavor.signIn = { service, onBack, onSignedIn -> FlavorSignIn(service, onBack, onSignedIn) }
}
