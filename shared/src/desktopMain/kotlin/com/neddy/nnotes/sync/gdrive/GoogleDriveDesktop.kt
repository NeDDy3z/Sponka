package com.neddy.nnotes.sync.gdrive

import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.platform.openUrl
import com.neddy.nnotes.res.*
import com.neddy.nnotes.sync.CloudService
import com.neddy.nnotes.sync.CloudStorage
import com.neddy.nnotes.sync.SecureBlob
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Google Drive with the drive.file scope, signed in through the browser as Google's "Desktop app"
 * OAuth clients are: PKCE and a loopback redirect. Only the refresh token is kept, in a [SecureBlob].
 */
class GoogleDriveDesktop(private val clientId: String, private val clientSecret: String) : CloudService {
    override val id = "gdrive"
    override val displayName = "Google Drive"
    override val setupNotice = Res.string.sync_gdrive_verification

    private class Login(val refreshToken: String, val account: String)

    private fun blob(context: PlatformContext) = SecureBlob(context, "gdrive_secure", "n_notes_gdrive_key")

    private fun login(context: PlatformContext): Login? = runCatching {
        val j = JSONObject(blob(context).load() ?: return null)
        Login(j.getString("refreshToken"), j.getString("account"))
    }.getOrNull()

    override fun account(context: PlatformContext): String? = login(context)?.account

    /** Opens the consent page in the browser and waits for it to come back to a loopback port; cancel the coroutine to give up. */
    suspend fun signIn(context: PlatformContext): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val verifier = b64(ByteArray(48).also { SecureRandom().nextBytes(it) })
            val state = b64(ByteArray(16).also { SecureRandom().nextBytes(it) })
            ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
                val redirect = "http://127.0.0.1:${server.localPort}"
                val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
                val url = "https://accounts.google.com/o/oauth2/v2/auth?" + query(
                    "client_id" to clientId, "redirect_uri" to redirect, "response_type" to "code", "scope" to SCOPE,
                    "code_challenge" to challenge, "code_challenge_method" to "S256", "state" to state,
                    "access_type" to "offline", "prompt" to "consent",
                )
                if (!openUrl(context, url)) error("No browser opened")
                server.soTimeout = 1000
                var code: String? = null
                while (code == null) {
                    coroutineContext.ensureActive()
                    code = accept(server, state)
                }
                val tokens = token(
                    FormBody.Builder().add("grant_type", "authorization_code").add("code", code)
                        .add("code_verifier", verifier).add("redirect_uri", redirect),
                )
                val refresh = tokens.optString("refresh_token").ifEmpty { error("Google gave no refresh token") }
                val first = tokens.getString("access_token")
                val email = DriveApi { stale -> if (stale == null) first else error("Google gave an invalid access token") }.email()
                blob(context).save(JSONObject().put("refreshToken", refresh).put("account", email).toString())
            }
        }
    }

    /** The code from one browser request to the loopback port, or null on a timeout or a request that is not it. */
    internal fun accept(server: ServerSocket, state: String): String? {
        val socket = try {
            server.accept()
        } catch (_: SocketTimeoutException) {
            return null
        }
        return socket.use { s ->
            // A browser may open a connection it sends nothing on; it must not block the real redirect.
            s.soTimeout = 5000
            val line = try {
                s.getInputStream().bufferedReader().readLine().orEmpty()
            } catch (_: SocketTimeoutException) {
                return null
            }
            val params = line.substringAfter("?", "").substringBefore(" ").split('&').mapNotNull {
                val (k, v) = it.split('=', limit = 2).takeIf { p -> p.size == 2 } ?: return@mapNotNull null
                k to URLDecoder.decode(v, Charsets.UTF_8)
            }.toMap()
            val ok = params["state"] == state && params["code"] != null
            val page = if (ok) "Signed in. You can close this tab and return to Sponka." else "Sign-in did not finish. Return to Sponka and try again."
            s.getOutputStream().write(
                "HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nConnection: close\r\n\r\n$page".toByteArray(),
            )
            if (params["state"] == state && params["error"] != null) throw IOException("Google refused: ${params["error"]}")
            if (ok) params["code"] else null
        }
    }

    override fun signOut(context: PlatformContext) {
        login(context)?.let { l ->
            // Revoking makes the next sign-in ask again; offline it is simply left to expire.
            runCatching {
                http.newCall(Request.Builder().url("https://oauth2.googleapis.com/revoke").post(FormBody.Builder().add("token", l.refreshToken).build()).build())
                    .execute().close()
            }
        }
        blob(context).clear()
    }

    override fun rootFolderId(context: PlatformContext) = DriveApi.ROOT

    override fun storage(context: PlatformContext): CloudStorage {
        val refresh = login(context)?.refreshToken ?: throw IllegalStateException("Not signed in to Google Drive")
        var access: String? = null
        return DriveStorage(
            DriveApi { stale ->
                synchronized(this) {
                    if (stale == null || stale != access) access?.let { return@DriveApi it }
                    token(FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh)).getString("access_token").also { access = it }
                }
            },
        )
    }

    private fun token(form: FormBody.Builder): JSONObject {
        form.add("client_id", clientId).add("client_secret", clientSecret)
        return http.newCall(Request.Builder().url("https://oauth2.googleapis.com/token").post(form.build()).build()).execute().use {
            val body = it.body!!.string()
            if (it.code == 400 && "invalid_grant" in body) throw IOException("Google Drive access was revoked, sign in again")
            if (!it.isSuccessful) throw IOException("Google answered HTTP ${it.code}")
            JSONObject(body)
        }
    }

    private companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.file"
        val http = OkHttpClient()

        fun b64(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        fun query(vararg p: Pair<String, String>) = p.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, Charsets.UTF_8) }
    }
}
