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
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.util.UUID

/**
 * Runs somebody else's page without letting it reach the internet, this app or the phone's files.
 *
 * The page gets a made-up address that only this class answers; everything else is refused twice, by the page's policy and
 * here. It runs as a stranger even to itself (the "sandbox" policy), so a page it opens inside can't hand it back anything
 * that was taken away. [runsCode] is off for documents, which Dory turns into plain pages.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class SealedWeb(
    context: Context,
    page: ByteArray,
    runsCode: Boolean,
    private val opened: (millis: Long) -> Unit,
    private val stopped: (why: String) -> Unit,
) : FrameLayout(context) {
    private val home = "https://f${UUID.randomUUID().toString().replace("-", "")}.invalid/"
    private val main = Handler(Looper.getMainLooper())
    private val began = SystemClock.elapsedRealtime()
    private var answered = began
    private var over = false

    /** The first error the page's own code reported, if any. */
    var firstError: String? = null
        private set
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
                    WebResourceResponse("text/html", "utf-8", 200, "OK", mapOf("Content-Security-Policy" to POLICY), ByteArrayInputStream(page))
                } else refused()

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun onPageCommitVisible(view: WebView, url: String) = opened(SystemClock.elapsedRealtime() - began)

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                end(if (detail.didCrash()) "This file crashed, so it was closed." else "This file stopped responding, so it was closed.")
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR && firstError == null && "favicon" !in m.message()) firstError = m.message().take(160)
                return true
            }
        }
        web.loadUrl(home)
        if (runsCode) main.postDelayed(::check, CHECK_EVERY)
    }

    /** Asks the page for a sign of life. A page stuck in its own code can't answer, and is closed. */
    private fun check() {
        if (over) return
        web.evaluateJavascript("1") { answered = SystemClock.elapsedRealtime() }
        if (SystemClock.elapsedRealtime() - answered > STUCK_AFTER) {
            if (Build.VERSION.SDK_INT < 29 || web.webViewRenderProcess?.terminate() != true) end("This file stopped responding, so it was closed.")
            return
        }
        main.postDelayed(::check, CHECK_EVERY)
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
        private const val CHECK_EVERY = 1_000L
        private const val STUCK_AFTER = 6_000L
        private const val POLICY = "default-src data: blob: 'unsafe-inline' 'unsafe-eval'; connect-src data: blob:; " +
            "object-src 'none'; form-action 'none'; base-uri 'none'; sandbox allow-scripts allow-modals allow-forms"
        /** A phone whose web viewer can't run [BEFORE_THE_PAGE] can't be sealed, so it doesn't run anybody's code. */
        val canRunCode get() = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

        /** Also gives the page a memory for its settings, which a stranger page otherwise lacks. It lasts while the file is open. */
        private const val BEFORE_THE_PAGE = "for(const k of ['RTCPeerConnection','webkitRTCPeerConnection','RTCDataChannel','WebTransport'])" +
            "try{delete window[k];Object.defineProperty(window,k,{value:undefined})}catch(e){}" +
            "for(const k of ['localStorage','sessionStorage']){const m=new Map(),f={getItem:n=>m.has(''+n)?m.get(''+n):null,setItem:(n,v)=>{m.set(''+n,''+v)}," +
            "removeItem:n=>{m.delete(''+n)},clear:()=>m.clear(),key:i=>[...m.keys()][i]??null};" +
            "const s=new Proxy({},{get:(t,n)=>n in f?f[n]:n==='length'?m.size:m.has(n)?m.get(n):undefined,set:(t,n,v)=>(m.set(n,''+v),true)," +
            "deleteProperty:(t,n)=>(m.delete(n),true),ownKeys:()=>[...m.keys()],has:(t,n)=>m.has(n)," +
            "getOwnPropertyDescriptor:(t,n)=>m.has(n)?{value:m.get(n),writable:true,enumerable:true,configurable:true}:undefined});" +
            "try{Object.defineProperty(window,k,{value:s})}catch(e){}}"

        private fun refused() = WebResourceResponse("text/plain", "utf-8", 403, "Refused", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
}
