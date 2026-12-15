package app.smartconvo.communities

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.content.Context
import app.smartconvo.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await

object Dore {
    @Volatile var app: FirebaseApp? = null
        private set
    private val session = Mutex()
    val signedIn = androidx.compose.runtime.mutableStateOf(false)

    fun init() {
        app = FirebaseApp.getInstance()
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
        signedIn.value = !isGuest
    }

    private fun auth(): FirebaseAuth = FirebaseAuth.getInstance(app ?: error("Communities isn't set up"))

    val uid: String? get() = app?.let { auth().currentUser?.uid }
    val isGuest: Boolean get() = app?.let { auth().currentUser?.isAnonymous ?: true } ?: true
    val displayName: String? get() = app?.let { auth().currentUser?.displayName }
    val email: String? get() = app?.let { auth().currentUser?.email }
    val photoUrl: String? get() = app?.let { auth().currentUser?.photoUrl?.toString() }

    /** A signed-in account (guest if needed). */
    suspend fun ensureSignedIn() = session.withLock {
        val a = auth()
        if (a.currentUser == null) a.signInAnonymously().await()
        Unit
    }

    suspend fun idToken(): String {
        ensureSignedIn()
        return auth().currentUser!!.getIdToken(false).await().token ?: error("no token")
    }

    suspend fun appCheckToken(): String? =
        withTimeoutOrNull(12_000L) {
            try {
                FirebaseAppCheck.getInstance(app!!).getAppCheckToken(false).await().token
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // The service enforces its configured App Check policy.
                null
            }
        }

    /** Google sign-in: links to the guest account so its follows and questions are kept. */
    suspend fun signInWithGoogle(context: Context) {
        val idToken = GoogleSignIn.idToken(context, BuildConfig.WEB_ID.ifBlank { "27191889478-69nan5dml1kd8jk319s31nvoqj79bt7k.apps.googleusercontent.com" })
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val a = auth()
        val user = a.currentUser
        if (user != null && user.isAnonymous) {
            try { user.linkWithCredential(credential).await() } catch (_: com.google.firebase.auth.FirebaseAuthUserCollisionException) {
                // This Google account is already in use: switch to it (the guest's follows stay with the guest).
                a.signInWithCredential(credential).await()
            }
        } else {
            a.signInWithCredential(credential).await()
        }
        PushTokens.register()
        signedIn.value = !isGuest
    }

    /**
     * Sign out: this phone stops getting the account's pushes (token removed on the server and on the
     * phone, which also drops its topic subscriptions), Google forgets the chosen account, then Firebase
     * signs out. Documents in the library are not touched: they belong to the phone, not the account.
     */
    suspend fun signOut(context: Context) {
        val fb = app ?: return
        runCatching {
            val m = messaging()
            if (m?.isAutoInitEnabled != true) return@runCatching
            m.isAutoInitEnabled = false
            val token = m.token.await()
            runCatching { Api.unregisterPushToken(token) }
            m.deleteToken().await()
        }
        runCatching {
            androidx.credentials.CredentialManager.create(context)
                .clearCredentialState(androidx.credentials.ClearCredentialStateRequest())
        }
        FirebaseAuth.getInstance(fb).signOut()
        signedIn.value = false
    }

    fun messaging(): FirebaseMessaging? = app?.let { it.get(FirebaseMessaging::class.java) }
}
