package app.smartconvo.communities

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/** Google account picker through Android's Credential Manager; returns the Google ID token. */
internal object GoogleSignIn {
    suspend fun idToken(context: Context, webClientId: String): String {
        require(webClientId.isNotEmpty()) { "Google sign-in isn't set up for this build" }
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
            .build()
        // Plain words for the usual failures (friends beta).
        val result = try {
            CredentialManager.create(context).getCredential(context, request)
        } catch (_: androidx.credentials.exceptions.NoCredentialException) {
            throw ApiError(0, "Add a Google account to this phone, then try again.")
        } catch (_: androidx.credentials.exceptions.GetCredentialCancellationException) {
            throw ApiError(0, "Google sign-in was cancelled.")
        } catch (_: androidx.credentials.exceptions.GetCredentialException) {
            throw ApiError(0, "Google sign-in failed. Check Google Play services and try again.")
        }
        val c = result.credential
        if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(c.data).idToken
        }
        error("Google sign-in returned no account")
    }
}
