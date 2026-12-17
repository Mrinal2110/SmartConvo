package app.smartconvo.admin

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** The signed-in staff member, as the server confirmed it (GET /v1/admin/me). */
data class Me(val uid: String, val email: String, val name: String, val role: String) {
    val admin: Boolean get() = role == "admin"
}

/**
 * Staff sign-in: Google only (Credential Manager), then Firebase, so the server sees provider google.com
 * with a verified email. There is no guest mode. The server checks the role claim and the staff list on
 * every call; the app only hides what the role can't use.
 */
object Session {
    private var app: FirebaseApp? = null

    /** Null until signed in and confirmed as staff. */
    val me = mutableStateOf<Me?>(null)
    /** A plain message for the sign-in screen (why the last session ended, or why sign-in failed). */
    val notice = mutableStateOf<String?>(null)

    val configured: Boolean get() = app != null && BuildConfig.ADMIN_API_URL.isNotEmpty() && BuildConfig.WEB_CLIENT_ID.isNotEmpty()

    fun init(context: Context) {
        if (app != null || BuildConfig.FIREBASE_APP_ID.isEmpty()) return
        val options = FirebaseOptions.Builder()
            .setApplicationId(BuildConfig.FIREBASE_APP_ID)
            .setApiKey(BuildConfig.FIREBASE_API_KEY)
            .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
            .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
            .build()
        val fb = runCatching { FirebaseApp.initializeApp(context, options) }.getOrNull() ?: return
        runCatching { FirebaseAppCheck.getInstance(fb).installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance()) }
        app = fb
    }

    private fun auth(): FirebaseAuth = FirebaseAuth.getInstance(app ?: error("This build isn't set up for sign-in."))

    val hasFirebaseUser: Boolean get() = app?.let { auth().currentUser != null } ?: false

    suspend fun idToken(): String =
        auth().currentUser?.getIdToken(false)?.await()?.token ?: throw ApiError(401, "Sign in first.")

    /** App Check token when Play Integrity can give one; the server runs App Check in monitor mode for now. */
    suspend fun appCheckToken(): String? = runCatching {
        withTimeoutOrNull(4000) { FirebaseAppCheck.getInstance(app!!).getAppCheckToken(false).await().token }
    }.getOrNull()

    /** Google account picker, then Firebase, then the server's staff check. */
    suspend fun signIn(context: Context) {
        notice.value = null
        check(configured) { "This build has no server address or Google sign-in ids." }
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(BuildConfig.WEB_CLIENT_ID).build())
            .build()
        val result = try {
            CredentialManager.create(context).getCredential(context, request)
        } catch (_: NoCredentialException) {
            throw ApiError(0, "Add a Google account to this phone, then try again.")
        } catch (_: GetCredentialCancellationException) {
            throw ApiError(0, "Google sign-in was cancelled.")
        } catch (e: GetCredentialException) {
            throw ApiError(0, if (BuildConfig.FIREBASE_REGISTERED) "Google sign-in failed. Check Google Play services and try again."
                else "Google sign-in isn't set up for this app yet: app.smartconvo.admin must be added to the Firebase project with the signing key's SHA-1.")
        }
        val c = result.credential
        if (c !is CustomCredential || c.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) error("Google sign-in returned no account.")
        val google = GoogleIdTokenCredential.createFrom(c.data).idToken
        auth().signInWithCredential(GoogleAuthProvider.getCredential(google, null)).await()
        confirm()
    }

    /** Ask the server who this is. A non-staff account is signed out again with a plain reason. */
    suspend fun confirm() {
        // A fresh token picks up a role granted since the last one was minted.
        auth().currentUser?.getIdToken(true)?.await()
        try {
            val j = Api.get("/v1/admin/me")
            me.value = Me(j.optString("uid"), j.optString("email"), j.optString("name"), j.optString("role"))
        } catch (e: ApiError) {
            if (e.code == 403) { signOut(null, e.message); return }
            throw e
        }
    }

    /** The server ended the session (expired, revoked or role removed). */
    fun ended(reason: String) {
        me.value = null
        notice.value = reason
        runCatching { auth().signOut() }
    }

    suspend fun signOut(context: Context?, reason: String? = null) {
        if (context != null) runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
        runCatching { auth().signOut() }
        me.value = null
        notice.value = reason
    }
}
