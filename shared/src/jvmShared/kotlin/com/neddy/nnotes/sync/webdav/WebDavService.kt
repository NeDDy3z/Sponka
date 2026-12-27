package com.neddy.nnotes.sync.webdav

import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.res.*
import com.neddy.nnotes.sync.CloudService
import com.neddy.nnotes.sync.CloudStorage
import com.neddy.nnotes.sync.SecureBlob
import com.neddy.nnotes.sync.nextcloud.NextcloudDav
import com.neddy.nnotes.sync.nextcloud.NextcloudService
import com.neddy.nnotes.sync.nextcloud.NextcloudStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL

/** Any WebDAV server, reusing the Nextcloud client. The user gives the full folder URL, which is the sync root. */
object WebDavService : CloudService {
    override val id = "webdav"
    override val displayName = "WebDAV"

    private class Login(val url: String, val user: String, val password: String) {
        fun dav() = NextcloudDav(url, user, password)
    }

    private fun blob(context: PlatformContext) = SecureBlob(context, "webdav_secure", "n_notes_webdav_key")

    private fun login(context: PlatformContext): Login? = runCatching {
        val j = JSONObject(blob(context).load() ?: return null)
        Login(j.getString("url"), j.getString("user"), j.getString("password"))
    }.getOrNull()

    private fun rootPath(url: String) = URL(url).path.trimEnd('/') + "/"

    override fun account(context: PlatformContext): String? = login(context)?.let { "${it.user} on ${URL(it.url).host}" }

    suspend fun signIn(context: PlatformContext, url: String, user: String, password: String, httpsOnly: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = url.trim().trimEnd('/').let { if ("://" in it) it else "https://$it" } + "/"
                require(NextcloudService.schemeAllowed(base, httpsOnly)) { str(Res.string.nextcloud_https_required) }
                NextcloudDav(base, user.trim(), password).propfind(rootPath(base), 0)
                blob(context).save(JSONObject().put("url", base).put("user", user.trim()).put("password", password).toString())
            }
        }

    override fun signOut(context: PlatformContext) = blob(context).clear()

    override fun rootFolderId(context: PlatformContext): String = login(context)?.let { rootPath(it.url) }.orEmpty()

    override fun storage(context: PlatformContext): CloudStorage =
        NextcloudStorage(login(context)?.dav() ?: throw IllegalStateException("Not signed in to WebDAV"))
}
