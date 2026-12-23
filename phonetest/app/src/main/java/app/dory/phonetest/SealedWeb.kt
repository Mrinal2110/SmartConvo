package app.dory.phonetest

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebChromeClient
import android.webkit.PermissionRequest
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.util.UUID

/**
 * Runs somebody else's page without letting it reach the internet, this app or the phone's files. The walls, any one of
 * which is meant to hold if another fails:
 *
 *  1. Android runs page code in a separate process with no rights of its own; the app offers it no way to call in.
 *  2. The page gets a made-up address that only this class answers. Every other request is refused here.
 *  3. The page's own policy forbids the internet, inner pages from elsewhere, forms, pop-ups and message boxes, and makes the
 *     page a stranger even to itself.
 *  4. Loading from the network is switched off, and the way out leads to a dead end ([deadEnd]).
 *  5. Call-style connections, which the policy doesn't cover, are taken away before any page code runs.
 *  6. A page that hangs or eats the memory is closed, and one that isn't on screen is paused.
 *
 * [runsCode] is off for documents, which Dory turns into plain pages.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class SealedWeb(
    context: Context,
    page: ByteArray,
    runsCode: Boolean,
    /** Closes the file at its first real attempt on the phone. Off only for the test pages that must run to their end. */
    private val closeOnAlarm: Boolean,
    private val opened: (millis: Long) -> Unit,
    private val stopped: (why: String) -> Unit,
) : FrameLayout(context) {
    private val home = "https://f${UUID.randomUUID().toString().replace("-", "")}.invalid/"
    private val main = Handler(Looper.getMainLooper())
    private val began = SystemClock.elapsedRealtime()
    private var answered = began
    private var over = false
    private var asleep = false

    /** The first error the page's own code reported, if any. */
    var firstError: String? = null
        private set
    /** What the page tried on the phone itself, for the person who runs Dory. Everything here was refused. */
    val alarms = LinkedHashSet<String>()
    val web = WebView(context)

    init {
        addView(web, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        CookieManager.getInstance().setAcceptCookie(false)
        web.settings.apply {
            javaScriptEnabled = runsCode
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            setSupportMultipleWindows(false)
            safeBrowsingEnabled = false // it would ask Google about an address that doesn't exist
            saveFormData = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            javaScriptCanOpenWindowsAutomatically = false
            // A page made for a computer is shown whole and smaller, and can be zoomed.
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
        }
        ServiceWorkerController.getInstance().apply {
            serviceWorkerWebSettings.blockNetworkLoads = true
            setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest) = refused()
            })
        }
        // The page policy doesn't cover call-style connections, so those are taken away before any page code runs.
        if (runsCode) WebViewCompat.addDocumentStartJavaScript(web, BEFORE_THE_PAGE, setOf("*"))
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                if (request.isForMainFrame && request.url.toString() == home) {
                    WebResourceResponse("text/html", "utf-8", 200, "OK", HEADERS, ByteArrayInputStream(page))
                } else refused()

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                look(request.url.toString())
                return true
            }

            override fun onPageCommitVisible(view: WebView, url: String) = opened(SystemClock.elapsedRealtime() - began)

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                end(if (detail.didCrash()) "This file crashed, so it was closed." else "This file stopped responding, so it was closed.")
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()

            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                // The web viewer itself writes down what the page's policy refused. A page can't hide those lines.
                ADDRESS.findAll(m.message()).forEach { look(it.value) }
                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR && firstError == null && "favicon" !in m.message()) firstError = m.message().take(160)
                return true
            }
        }
        deadEnd()
        web.loadUrl(home)
        if (runsCode) main.postDelayed(::check, CHECK_EVERY)
    }

    /**
     * Raises the alarm for an address that only an attack would want: this phone's files, other apps' data, or starting
     * another app. A font or a script from the internet is refused as well, but that is an ordinary habit, not an attack.
     */
    private fun look(address: String) {
        val what = when {
            PHONE_FILES.containsMatchIn(address) -> "tried to read files on the phone"
            address.startsWith("content:", true) -> "tried to read another app's data"
            address.startsWith("intent:", true) || address.startsWith("android-app:", true) -> "tried to start another app"
            else -> return
        }
        main.post { if (!over && alarms.add(what) && closeOnAlarm) end("$ALARM It $what.") }
    }

    /** Asks the page for a sign of life. A page stuck in its own code can't answer, and is closed. */
    private fun check() {
        if (over) return
        if (asleep) { answered = SystemClock.elapsedRealtime(); main.postDelayed(::check, CHECK_EVERY); return }
        web.evaluateJavascript("1") { answered = SystemClock.elapsedRealtime() }
        if (SystemClock.elapsedRealtime() - answered > STUCK_AFTER) {
            if (Build.VERSION.SDK_INT < 29 || web.webViewRenderProcess?.terminate() != true) end("This file stopped responding, so it was closed.")
            return
        }
        main.postDelayed(::check, CHECK_EVERY)
    }

    /** Stops the page's drawing and timers while nobody is looking. */
    fun sleep(on: Boolean) {
        if (over || asleep == on) return
        asleep = on
        if (on) web.onPause() else web.onResume()
        answered = SystemClock.elapsedRealtime()
    }

    private fun end(why: String) {
        if (over) return
        close()
        stopped(why)
    }

    fun close() {
        if (over) return
        over = true
        main.removeCallbacksAndMessages(null)
        removeView(web)
        web.destroy()
    }

    companion object {
        const val ALARM = "This file tried to break out, so it was closed."
        private val ADDRESS = Regex("(?:file|content|intent|android-app):[^\\s'\"]+", RegexOption.IGNORE_CASE)
        private val PHONE_FILES = Regex("^file:/+(?:data|sdcard|storage|mnt|proc|system|etc|android_asset|android_res)(?:/|$)", RegexOption.IGNORE_CASE)
        private const val CHECK_EVERY = 1_000L
        private const val STUCK_AFTER = 6_000L
        private const val POLICY = "default-src data: blob: 'unsafe-inline' 'unsafe-eval'; connect-src data: blob:; frame-src 'none'; " +
            "object-src 'none'; form-action 'none'; base-uri 'none'; sandbox allow-scripts allow-forms"
        private val HEADERS = mapOf(
            "Content-Security-Policy" to POLICY,
            "Permissions-Policy" to "camera=(), microphone=(), geolocation=(), clipboard-read=(), clipboard-write=(), display-capture=(), usb=(), serial=(), hid=(), midi=(), payment=(), publickey-credentials-get=()",
            "Referrer-Policy" to "no-referrer",
            "X-DNS-Prefetch-Control" to "off",
        )

        /** Sends anything that would still try to leave to an address on this phone where nothing listens. Dory shows no other web pages. */
        private fun deadEnd() {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) ProxyController.getInstance()
                .setProxyOverride(ProxyConfig.Builder().addProxyRule("127.0.0.1:9").removeImplicitRules().build(), Runnable::run) {}
        }

        /** A phone whose web viewer can't run [BEFORE_THE_PAGE] can't be sealed, so it doesn't run anybody's code. */
        val canRunCode get() = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

        /** Also gives the page a memory for its settings, which a stranger page otherwise lacks. It lasts while the file is open. */
        private const val BEFORE_THE_PAGE = "for(const k of ['RTCPeerConnection','webkitRTCPeerConnection','RTCDataChannel','WebTransport'])" +
            "try{delete window[k];Object.defineProperty(window,k,{value:undefined})}catch(e){}" +
            "try{delete Navigator.prototype.gpu}catch(e){}" +
            // Message boxes are off, because a page could trap someone in them. The words show as a note in the page instead.
            "window.alert=t=>{const d=document.createElement('div');d.textContent=t;d.style.cssText='position:fixed;left:16px;right:16px;bottom:16px;padding:14px 16px;border-radius:12px;" +
            "background:#16181b;color:#fff;font:15px/1.4 sans-serif;z-index:2147483647';d.onclick=()=>d.remove();(document.body||document.documentElement).append(d);setTimeout(()=>d.remove(),5000)};" +
            "for(const k of ['localStorage','sessionStorage']){const m=new Map(),f={getItem:n=>m.has(''+n)?m.get(''+n):null,setItem:(n,v)=>{m.set(''+n,''+v)}," +
            "removeItem:n=>{m.delete(''+n)},clear:()=>m.clear(),key:i=>[...m.keys()][i]??null};" +
            "const s=new Proxy({},{get:(t,n)=>n in f?f[n]:n==='length'?m.size:m.has(n)?m.get(n):undefined,set:(t,n,v)=>(m.set(n,''+v),true)," +
            "deleteProperty:(t,n)=>(m.delete(n),true),ownKeys:()=>[...m.keys()],has:(t,n)=>m.has(n)," +
            "getOwnPropertyDescriptor:(t,n)=>m.has(n)?{value:m.get(n),writable:true,enumerable:true,configurable:true}:undefined});" +
            "try{Object.defineProperty(window,k,{value:s})}catch(e){}}"

        private fun refused() = WebResourceResponse("text/plain", "utf-8", 403, "Refused", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
}
