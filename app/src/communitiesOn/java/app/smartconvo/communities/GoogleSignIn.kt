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
        val result = CredentialManager.create(context).getCredential(context, request)
        val c = result.credential
        if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(c.data).idToken
        }
        error("Google sign-in returned no account")
    }
}
