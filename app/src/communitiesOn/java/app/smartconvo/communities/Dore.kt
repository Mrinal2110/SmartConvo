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
 * Google sign-in is the only way in: no guest (anonymous) accounts, in the app, on the server or in the
 * Firebase project. An old guest session is replaced at sign-in. Every server call carries the sign-in token and an App Check token.
 */
object Dore {
    @Volatile var app: FirebaseApp? = null; private set

    /** True while a Google account is signed in; the start screen watches it. */
    val signedIn = androidx.compose.runtime.mutableStateOf(false)

    /** False while an email account hasn't confirmed its address (Google accounts are always confirmed). */
    val verified = androidx.compose.runtime.mutableStateOf(false)
    /** True once this account went through the setup page on this phone (name, username, where files are kept). */
    val setupDone = androidx.compose.runtime.mutableStateOf(false)
    private var prefs: android.content.SharedPreferences? = null

    /** Reads the account's state after any sign-in, sign-out or check. */
    private fun syncState() {
        val u = app?.let { FirebaseAuth.getInstance(it).currentUser }?.takeIf { !it.isAnonymous }
        signedIn.value = u != null
        verified.value = u != null && emailVerified
        setupDone.value = u != null && prefs?.getBoolean("setup_" + u.uid, false) == true
    }

    /** The setup page is finished for this account; the app opens. */
    fun finishSetup() {
        val id = uid ?: return
        prefs?.edit()?.putBoolean("setup_$id", true)?.apply()
        setupDone.value = true
    }

    val configured: Boolean get() = Api.fake != null || (BuildConfig.FIREBASE_APP_ID.isNotEmpty() && BuildConfig.DORE_API_URL.isNotEmpty())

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
        } else if (BuildConfig.APP_CHECK == "play") {
            // Play Integrity only vouches for copies installed from Google Play. Sideloaded tester builds
            // (Check for updates) are built with -Pdore.appCheck=off and skip it: the cloud runs App Check in
            // monitor mode for them, and Firebase sign-in is still checked on every call.
            checks.installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
        }
        app = fb
        prefs = context.getSharedPreferences("dore_beta", android.content.Context.MODE_PRIVATE)
        syncState()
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

    /** A Google account must be signed in: there are no guest accounts (user decision 2026-12-15). */
    suspend fun ensureSignedIn() {
        val u = auth().currentUser
        if (u == null || u.isAnonymous) throw ApiError(401, "Sign in with Google")
    }

    suspend fun idToken(): String {
        ensureSignedIn()
        return auth().currentUser!!.getIdToken(false).await().token ?: error("no token")
    }

    /**
     * The server refused the sign-in. Asks Google for a fresh one: true when there is one now, so the call can go again.
     * When the account itself is gone, closed or its sign-in was taken back, this phone signs out, so nobody is left on
     * pages that no longer load. No network leaves everything as it is.
     */
    suspend fun renew(): Boolean {
        val user = auth().currentUser ?: return false
        return try { user.getIdToken(true).await(); true } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: com.google.firebase.auth.FirebaseAuthInvalidUserException) { app?.let { signOut(it.applicationContext) }; false }
        catch (_: Exception) { false }
    }

    /** "admin" or "moderator" for DoRe staff (a custom claim set from DoRe Console), else null. */
    suspend fun staffRole(): String? = runCatching {
        val user = auth().currentUser ?: return null
        if (user.isAnonymous) return null
        user.getIdToken(false).await().claims["role"] as? String
    }.getOrNull()?.takeIf { it == "admin" || it == "moderator" }

    suspend fun appCheckToken(): String? {
        if (!BuildConfig.DEBUG && BuildConfig.APP_CHECK != "play") return null
        // Never let a slow attestation hold up a screen: without a token the call still goes (monitor mode).
        return kotlinx.coroutines.withTimeoutOrNull(5_000L) {
            runCatching { FirebaseAppCheck.getInstance(app!!).getAppCheckToken(false).await().token }.getOrNull()
        }
    }

    /** Google sign-in, the only way in (no guest accounts; an old guest session is replaced). */
    suspend fun signInWithGoogle(context: Context) {
        val idToken = GoogleSignIn.idToken(context, BuildConfig.FIREBASE_WEB_CLIENT_ID)
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth().signInWithCredential(credential).await()
        PushTokens.register()
        syncState()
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
        HomeCache.clear(context)
        syncState()
    }

    val isGoogle: Boolean get() = app?.let { auth().currentUser?.providerData?.any { it.providerId == GoogleAuthProvider.PROVIDER_ID } } ?: false
    val emailVerified: Boolean get() = app?.let { auth().currentUser?.let { u -> u.isEmailVerified || u.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID } } } ?: false

    /** Email and password: a new account. A confirmation link goes to the address straight away. */
    suspend fun createAccount(email: String, password: String) {
        val r = runCatching { auth().createUserWithEmailAndPassword(email.trim(), password).await() }
            .getOrElse { throw ApiError(0, authMessage(it)) }
        runCatching { r.user?.sendEmailVerification()?.await() }
        PushTokens.register()
        syncState()
    }

    /**
     * One way in by email: sign in when the address has an account, otherwise make one (and send the confirmation
     * link). Firebase gives the same answer for "no such account" and "wrong password", so a failed sign-in tries
     * to create the account; if the address is taken after all, the password was wrong. [newPasswordProblem] is why
     * this password can't start a new account (null when it can).
     */
    suspend fun continueWithEmail(email: String, password: String, newPasswordProblem: String?) {
        val signIn = runCatching { auth().signInWithEmailAndPassword(email.trim(), password).await() }
        if (signIn.isSuccess) { PushTokens.register(); syncState(); return }
        val e = signIn.exceptionOrNull()
        if (e !is com.google.firebase.auth.FirebaseAuthInvalidCredentialsException && e !is com.google.firebase.auth.FirebaseAuthInvalidUserException) {
            throw ApiError(0, authMessage(e ?: Exception()))
        }
        if (newPasswordProblem != null) throw ApiError(0, "That email or password isn't right. New to dore? $newPasswordProblem")
        val created = runCatching { auth().createUserWithEmailAndPassword(email.trim(), password).await() }
        created.exceptionOrNull()?.let { c ->
            throw ApiError(0, if (c is com.google.firebase.auth.FirebaseAuthUserCollisionException) "That password isn't right. Try again, or tap Forgot password." else authMessage(c))
        }
        runCatching { created.getOrNull()?.user?.sendEmailVerification()?.await() }
        PushTokens.register()
        syncState()
    }

    suspend fun signInWithEmail(email: String, password: String) {
        runCatching { auth().signInWithEmailAndPassword(email.trim(), password).await() }.getOrElse { throw ApiError(0, authMessage(it)) }
        PushTokens.register()
        syncState()
    }

    suspend fun sendPasswordReset(email: String) {
        runCatching { auth().sendPasswordResetEmail(email.trim()).await() }.getOrElse { throw ApiError(0, authMessage(it)) }
    }

    suspend fun resendVerification() { auth().currentUser?.sendEmailVerification()?.await() }

    /** Checks again whether the address was confirmed (after the person taps the link in their mail). */
    suspend fun refreshVerified(): Boolean {
        runCatching { auth().currentUser?.reload()?.await() }
        // A fresh token carries email_verified=true for the server.
        if (emailVerified) runCatching { auth().currentUser?.getIdToken(true)?.await() }
        syncState()
        return emailVerified
    }

    private fun authMessage(e: Throwable): String = when (e) {
        is com.google.firebase.auth.FirebaseAuthWeakPasswordException -> "Choose a stronger password."
        is com.google.firebase.auth.FirebaseAuthUserCollisionException -> "That email already has an account. Sign in instead."
        is com.google.firebase.auth.FirebaseAuthInvalidUserException -> "No account uses that email."
        is com.google.firebase.auth.FirebaseAuthInvalidCredentialsException -> "That email or password isn't right."
        is com.google.firebase.FirebaseNetworkException -> "No connection. Check the internet and try again."
        is com.google.firebase.FirebaseTooManyRequestsException -> "Too many tries. Wait a few minutes, then try again."
        else -> "Sign-in failed. Try again."
    }

    /**
     * Deletes the account: the server removes the profile, communities owned alone, publications, questions,
     * follows and stored files, then the sign-in itself; [wipe] removes this account's files and chats on the phone.
     */
    suspend fun deleteAccount(context: Context, wipe: () -> Unit = {}) {
        Api.deleteMe()
        wipe()
        runCatching { auth().currentUser?.delete()?.await() }
        signOut(context)
    }

    fun messaging(): FirebaseMessaging? = app?.let { it.get(FirebaseMessaging::class.java) }
}
