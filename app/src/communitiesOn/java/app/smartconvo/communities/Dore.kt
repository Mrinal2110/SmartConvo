package app.smartconvo.communities

import android.app.Application
import android.content.Context
import app.smartconvo.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await

/**
 * Firebase for Communities only, set up by hand from public app ids (no google-services plugin, no keys).
 * Sign-in starts as a guest (anonymous) account; Google sign-in upgrades the same account, so follows and
 * questions carry over. Every server call carries the sign-in token and an App Check token.
 */
object Dore {
    @Volatile var app: FirebaseApp? = null; private set

    /** True while a Google account is signed in; the start screen watches it. */
    val signedIn = androidx.compose.runtime.mutableStateOf(false)

    val configured: Boolean get() = BuildConfig.FIREBASE_APP_ID.isNotEmpty() && BuildConfig.DORE_API_URL.isNotEmpty()

    fun init(context: Application) {
        if (!configured || app != null) return
        val options = FirebaseOptions.Builder()
            .setApplicationId(BuildConfig.FIREBASE_APP_ID)
            .setApiKey(BuildConfig.FIREBASE_API_KEY)
            .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
            .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
            .setStorageBucket(BuildConfig.FIREBASE_BUCKET.ifEmpty { null })
            .build()
        val fb = runCatching { FirebaseApp.initializeApp(context, options) }.getOrNull() ?: return
        val checks = FirebaseAppCheck.getInstance(fb)
        if (BuildConfig.DEBUG) {
            // Debug builds print a token to logcat; it is added once under App Check > Manage debug tokens.
            runCatching {
                val factory = Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
                    .getMethod("getInstance").invoke(null) as com.google.firebase.appcheck.AppCheckProviderFactory
                checks.installAppCheckProviderFactory(factory)
            }
        } else {
            checks.installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
        }
        app = fb
        signedIn.value = FirebaseAuth.getInstance(fb).currentUser?.let { !it.isAnonymous } ?: false
    }

    /**
     * Debug builds only: the App Check debug secret this phone uses, so a tester can add it once in
     * Firebase console > App Check > Apps > Manage debug tokens. Created on the first token request.
     */
    suspend fun debugCode(context: Context): String? {
        if (!BuildConfig.DEBUG) return null
        val fb = app ?: return null
        appCheckToken()
        return context.getSharedPreferences("com.google.firebase.appcheck.debug.store.${fb.persistenceKey}", Context.MODE_PRIVATE)
            .getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null)
    }

    private fun auth(): FirebaseAuth = FirebaseAuth.getInstance(app ?: error("Communities isn't set up"))

    val uid: String? get() = app?.let { auth().currentUser?.uid }
    val isGuest: Boolean get() = app?.let { auth().currentUser?.isAnonymous ?: true } ?: true
    val displayName: String? get() = app?.let { auth().currentUser?.displayName }
    val email: String? get() = app?.let { auth().currentUser?.email }
    val photoUrl: String? get() = app?.let { auth().currentUser?.photoUrl?.toString() }

    /** A signed-in account (guest if needed). */
    suspend fun ensureSignedIn() {
        val a = auth()
        if (a.currentUser == null) a.signInAnonymously().await()
    }

    suspend fun idToken(): String {
        ensureSignedIn()
        return auth().currentUser!!.getIdToken(false).await().token ?: error("no token")
    }

    /** "admin" or "moderator" for DoRe staff (a custom claim set from DoRe Console), else null. */
    suspend fun staffRole(): String? = runCatching {
        val user = auth().currentUser ?: return null
        if (user.isAnonymous) return null
        user.getIdToken(false).await().claims["role"] as? String
    }.getOrNull()?.takeIf { it == "admin" || it == "moderator" }

    suspend fun appCheckToken(): String? =
        runCatching { FirebaseAppCheck.getInstance(app!!).getAppCheckToken(false).await().token }.getOrNull()

    /** Google sign-in: links to the guest account so its follows and questions are kept. */
    suspend fun signInWithGoogle(context: Context) {
        val idToken = GoogleSignIn.idToken(context, BuildConfig.FIREBASE_WEB_CLIENT_ID)
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val a = auth()
        val user = a.currentUser
        if (user != null && user.isAnonymous) {
            runCatching { user.linkWithCredential(credential).await() }.getOrElse {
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
            val token = m?.token?.await()
            if (token != null) Api.unregisterPushToken(token)
            m?.deleteToken()?.await()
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
