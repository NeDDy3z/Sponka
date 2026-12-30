package com.neddy.nnotes.platform

import android.content.Context
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.android.gms.tasks.Task
import com.neddy.nnotes.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The ML Kit models Play Services downloads on first use. */
object PlayModules {
    /** Returns once the model behind [api] is on the device; throws when it cannot be fetched. */
    suspend fun ensure(context: Context, api: OptionalModuleApi) = try {
        fetch(context, api)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw IOException(context.getString(R.string.play_model_failed), e)
    }

    private suspend fun fetch(context: Context, api: OptionalModuleApi) {
        val installer = ModuleInstall.getClient(context)
        if (installer.areModulesAvailable(api).awaitResult().areModulesAvailable()) return
        val done = CompletableDeferred<Unit>()
        val listener = InstallStatusListener { update ->
            when (update.installState) {
                InstallState.STATE_COMPLETED -> done.complete(Unit)
                InstallState.STATE_FAILED, InstallState.STATE_CANCELED ->
                    done.completeExceptionally(IOException("Google Play Services error ${update.errorCode}"))
            }
        }
        try {
            val request = ModuleInstallRequest.newBuilder().addApi(api).setListener(listener).build()
            if (!installer.installModules(request).awaitResult().areModulesAlreadyInstalled()) done.await()
        } finally {
            installer.unregisterListener(listener)
        }
    }
}

internal suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { waiting ->
    addOnSuccessListener { waiting.resume(it) }
    addOnFailureListener { waiting.resumeWithException(it) }
    addOnCanceledListener { waiting.cancel() }
}
