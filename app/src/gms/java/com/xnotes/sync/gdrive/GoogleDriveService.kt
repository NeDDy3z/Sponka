package com.xnotes.sync.gdrive

import android.accounts.Account
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import com.xnotes.sync.CloudService
import com.xnotes.sync.CloudStorage
import com.xnotes.sync.SecureBlob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val flavorCloudServices: List<CloudService> = listOf(GoogleDriveService)

/** Google Drive with the drive.file scope: n-notes sees only the files and folders it created itself.
 * Play Services keeps the grant and hands out access tokens, so only the account's email is stored. */
object GoogleDriveService : CloudService {
    override val id = "gdrive"
    override val displayName = "Google Drive"

    private fun blob(context: Context) = SecureBlob(context, "gdrive_secure", "n_notes_gdrive_key")

    override fun account(context: Context): String? = blob(context).load()

    fun request(email: String? = null): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file")))
        .apply { if (email != null) setAccount(Account(email, "com.google")) }
        .build()

    /** After the consent screen (or a grant that needed none), remembers which account was chosen. */
    suspend fun finishSignIn(context: Context, result: AuthorizationResult): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val first = result.accessToken ?: error("Google gave no access token")
            val email = DriveApi { stale -> if (stale == null) first else token(context, null, stale) }.email()
            blob(context).save(email)
        }
    }

    override fun signOut(context: Context) = blob(context).clear()

    override fun rootFolderId(context: Context) = DriveApi.ROOT

    override fun storage(context: Context): CloudStorage {
        val email = account(context) ?: throw IllegalStateException("Not signed in to Google Drive")
        return DriveStorage(DriveApi { stale -> token(context.applicationContext, email, stale) })
    }

    /** Blocks on Play Services, so call it off the main thread. Silent while the grant holds; Play Services caches and refreshes the token. */
    private fun token(context: Context, email: String?, stale: String?): String {
        val client = Identity.getAuthorizationClient(context)
        if (stale != null) Tasks.await(client.clearToken(ClearTokenRequest.builder().setToken(stale).build()))
        val result = Tasks.await(client.authorize(request(email)))
        if (result.hasResolution()) throw IllegalStateException("Google Drive access was revoked, sign in again")
        return result.accessToken ?: error("Google gave no access token")
    }
}
