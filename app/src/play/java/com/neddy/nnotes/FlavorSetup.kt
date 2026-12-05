package com.neddy.nnotes

import com.neddy.nnotes.platform.HandwritingOcr
import com.neddy.nnotes.sync.gdrive.FlavorSignIn
import com.neddy.nnotes.sync.gdrive.GoogleDriveService

fun installFlavor() {
    Flavor.handwriting = HandwritingOcr
    Flavor.cloudServices = listOf(GoogleDriveService)
    Flavor.signIn = { service, onBack, onSignedIn -> FlavorSignIn(service, onBack, onSignedIn) }
}
