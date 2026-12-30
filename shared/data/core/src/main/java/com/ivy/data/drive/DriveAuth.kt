package com.ivy.data.drive

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

sealed interface DriveAccess {
    data class Granted(val token: String) : DriveAccess

    /** The user has to approve access on the screen which [consent] opens. */
    data class NeedsConsent(val consent: PendingIntent) : DriveAccess
    data object Unavailable : DriveAccess
}

/** Access to the files this app creates in the user's Drive, and nothing else. */
class DriveAuth @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val client get() = Identity.getAuthorizationClient(context)

    /** Silent once the user has approved access. */
    suspend fun authorize(): DriveAccess = try {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SCOPE)))
            .build()
        access(client.authorize(request).await())
    } catch (ignored: ApiException) {
        DriveAccess.Unavailable
    }

    /**
     * The screen on which the user picks a spreadsheet, which gives the app access to it.
     * Null if it can't be shown.
     */
    suspend fun spreadsheetPicker(): PendingIntent? = try {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SCOPE)))
            .setOptOutIncludingGrantedScopes(true)
            .setPrompt(AuthorizationRequest.Prompt.CONSENT)
            .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_OAUTH_TRIGGER, "true")
            .addResourceParameter(
                AuthorizationRequest.ResourceParameter.PICKER_MIMETYPES,
                "application/vnd.google-apps.spreadsheet"
            )
            .build()
        client.authorize(request).await().pendingIntent
    } catch (ignored: ApiException) {
        null
    }

    /** The id of the file picked on [spreadsheetPicker]'s screen. */
    fun pickedFile(data: Intent?): String? = try {
        client.getAuthorizationResultFromIntent(data).tokenResponseParams
            ?.getString("picked_file_ids")?.substringBefore(",")?.ifBlank { null }
    } catch (ignored: ApiException) {
        null
    }

    /** Reads the answer of the consent screen. */
    fun fromConsent(data: Intent?): DriveAccess = try {
        access(client.getAuthorizationResultFromIntent(data))
    } catch (ignored: ApiException) {
        DriveAccess.Unavailable
    }

    /** Drops a token which Drive rejected, so that the next one is fresh. */
    suspend fun forget(token: String) {
        try {
            client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await()
        } catch (ignored: ApiException) {
            // the next request fails and reports it
        }
    }

    private fun access(result: AuthorizationResult): DriveAccess {
        val consent = result.pendingIntent
        val token = result.accessToken
        return when {
            result.hasResolution() && consent != null -> DriveAccess.NeedsConsent(consent)
            token != null -> DriveAccess.Granted(token)
            else -> DriveAccess.Unavailable
        }
    }

    companion object {
        private const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
