package com.folenzo.app.communities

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
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewMediaIntegrityApiStatusConfig
import java.io.ByteArrayInputStream
import java.util.UUID
import org.json.JSONObject

/**
 * Runs somebody else's page without letting it reach the internet, this app or the phone's files. The walls, any one of
 * which is meant to hold if another fails:
 *
 *  1. Android runs page code in a separate process with no rights of its own; the app offers it no way to call in.
 *  2. The page gets a made-up address that only this class answers. Requests for the exact addresses in its [supplies] are
 *     answered from that copy, and every other request is refused here. Nothing is ever fetched while a page runs.
 *  3. The page's own policy forbids the internet apart from the names of its supplies, inner pages from elsewhere, forms, pop-ups and message boxes, and makes the
 *     page a stranger even to itself.
 *  4. Loading from the network is switched off, and the way out leads to a dead end ([deadEnd]).
 *  5. Call-style connections, which the policy doesn't cover, are taken away before any page code runs.
 *  6. A page can't make "link" tags, the one thing seen to make the web viewer look up an outside address by itself
 *     ([withoutLinks] for what the maker wrote, [BEFORE_THE_PAGE] for what the page writes while it runs).
 *  7. A page that hangs or eats the memory is closed, and one that isn't on screen is paused.
 *
 * The view has two sizes: [big] fills its space and takes touches; small shows the page whole, scaled down, and takes none.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
internal class SealedWeb(
    context: Context,
    made: ByteArray,
    /** What the page names from the internet, fetched by its maker's phone when it was posted. */
    private val supplies: Supplies = Supplies.NONE,
    /** What the page saved before, and where it goes when it saves more. Without one the page forgets when it is closed. */
    private val memory: AppMemory? = null,
    private val opened: () -> Unit,
    /** The page was closed. [attempt] is what it tried on the phone, as the server names it, or null when it only hung. */
    private val stopped: (why: String, attempt: String?) -> Unit,
) : FrameLayout(context) {
    private val home = "https://f${UUID.randomUUID().toString().replace("-", "")}.invalid/"
    /** The page itself, and its other files, which it asks for at its own address. */
    private val split = OwnFiles.split(made)
    private val own = split.second
    private val page = withoutLinks(split.first, supplies, own)
    private val main: Handler = Handler(Looper.getMainLooper())
    /** The start script that hands the page what it saved. It is made anew before another page starts in this box. */
    private var handed: ScriptHandler? = null
    /** What the page saved last, as it gave it, and that text's own mark, so nothing is fetched twice. */
    private var saved = memory?.start
    private var mark = ""
    private var readFrom = 0L

    private var answered = SystemClock.elapsedRealtime()
    private var over = false
    private var gone = false
    private var asleep = false

    /** The first error the page's own code reported, for its maker's preview. */
    var onError: ((String) -> Unit)? = null
    /** An outside address the page asked for and didn't get, for its maker's preview. */
    var onRefused: ((String) -> Unit)? = null
    private val web = WebView(context)

    /** Python says so in the page's title once its code has ended. */
    val finished: Boolean get() = !over && web.title == "Python done"

    /**
     * A touch on the page is the page's from the first moment, so nothing around it takes a swipe away from a game. A page that
     * has no use for swipes ([quiet]) lets them go. On Home this is on only on the full screen: there the feed always scrolls.
     */
    var holds = false
    /** Told once when the page turns out to use swipes. */
    var onSwipes: (() -> Unit)? = null
    private var quiet = false
    var big = false
        set(value) { if (field != value) { field = value; requestLayout() } }
    /** How tall the page wants to be, in pixels of this view. It only grows, so the preview doesn't jump. */
    private var tall = 0
    /** How much smaller than the full screen the small view draws the page, so growing starts from what is on show. */
    val smallScale: Float get() = if (smallWide == 0) 1f else pageScale(smallWide, smallHigh, tall)
    private var smallWide = 0
    private var smallHigh = 0

    init {
        addView(web, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        CookieManager.getInstance().setAcceptCookie(false)
        web.settings.apply {
            javaScriptEnabled = true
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
        // Newer web viewers hand every page a way to ask Google about the app it runs in.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEBVIEW_MEDIA_INTEGRITY_API_STATUS)) WebSettingsCompat.setWebViewMediaIntegrityApiStatus(
            web.settings, WebViewMediaIntegrityApiStatusConfig.Builder(WebViewMediaIntegrityApiStatusConfig.WEBVIEW_MEDIA_INTEGRITY_API_DISABLED).build())
        ServiceWorkerController.getInstance().apply {
            serviceWorkerWebSettings.blockNetworkLoads = true
            setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest) = refused()
            })
        }
        // The page policy doesn't cover call-style connections, so those are taken away before any page code runs.
        handBack()
        memory?.ask = ::readOut
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                if (request.isForMainFrame && request.url.toString().substringBefore('#') == home) whole(page)
                else if (request.url.toString().startsWith(home)) ownFile(request)
                else supplies.takeIf { request.method == "GET" }?.answer(request.url.toString())?.let(::given) ?: refused()

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                look(request.url.toString())
                // Another page of the same site, or this one again, opens in the same box, behind the same walls.
                if (request.isForMainFrame && leadsHome(request.url)) main.post { goTo(request.url.toString()) }
                return true
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                if (onSwipes == null) opened() else askQuiet { opened() }
                measurePage()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                end(if (detail.didCrash()) "This file crashed, so it was closed." else STUCK)
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()

            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                // The web viewer itself writes down what the page's policy refused. A page can't hide those lines.
                ADDRESS.findAll(m.message()).forEach { look(it.value) }
                if ("Content Security Policy" in m.message()) onRefused?.let { tell -> OUTSIDE.find(m.message())?.let { tell(it.groupValues[1]) } }
                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR && "favicon" !in m.message()) onError?.let { onError = null; it(m.message().take(160)) }
                return true
            }
        }
        deadEnd()
        web.loadUrl(home)
        main.postDelayed(::check, CHECK_EVERY)
    }

    private fun whole(page: ByteArray) =
        WebResourceResponse("text/html", "utf-8", 200, "OK", HEADERS + ("Content-Security-Policy" to policy(supplies, home.takeIf { !own.isEmpty })), ByteArrayInputStream(page))

    private fun pathOf(url: android.net.Uri) = url.path.orEmpty()
    private fun ownPage(url: android.net.Uri): Supply? =
        if (own.isEmpty || !url.toString().startsWith(home)) null
        else (own.answer(pathOf(url)) ?: own.answer(pathOf(url).trimEnd('/') + "/index.html"))?.takeIf { it.type == "text/html" }

    /** The page starting again, a link to another page of the same folder, or back to the first one. */
    private fun leadsHome(url: android.net.Uri) = url.toString().substringBefore('#').substringBefore('?') == home || !own.isEmpty && url.toString().startsWith(home) &&
        (ownPage(url) != null || pathOf(url).let { it == "/" || it.endsWith(".html", true) || it.endsWith(".htm", true) })

    /** One of the page's own files. Another whole page gets everything the first one gets: the policy, and no "link" tags. */
    private fun ownFile(request: WebResourceRequest): WebResourceResponse {
        if (request.method != "GET") return refused()
        if (request.isForMainFrame) return ownPage(request.url)?.let { whole(withoutLinks(it.bytes, supplies, own)) } ?: whole(page)
        return own.answer(pathOf(request.url))?.let(::given) ?: refused()
    }

    /**
     * Raises the alarm for an address that only an attack would want: this phone's files, other apps' data, or starting
     * another app. A font or a script from the internet is refused as well, but that is an ordinary habit, not an attack.
     */
    private fun look(address: String) {
        val what = when {
            PHONE_FILES.containsMatchIn(address) -> "phone_files"
            address.startsWith("content:", true) -> "other_app_data"
            address.startsWith("intent:", true) || address.startsWith("android-app:", true) -> "start_app"
            else -> return
        }
        main.post { end(ALARM, what) }
    }

    /** Asks the page for a sign of life. A page stuck in its own code can't answer, and is closed. */
    private fun check() {
        if (over) return
        if (!asleep && memory?.outdated == true) memory.onOutdated?.let { memory.onOutdated = null; it() }
        if (asleep) { answered = SystemClock.elapsedRealtime(); main.postDelayed(::check, CHECK_EVERY); return }
        if (holds || onSwipes != null) askQuiet {} else web.evaluateJavascript("1") { answered = SystemClock.elapsedRealtime() }
        if (SystemClock.elapsedRealtime() - answered > STUCK_AFTER) {
            if (Build.VERSION.SDK_INT < 29 || web.webViewRenderProcess?.terminate() != true) end(STUCK)
            return
        }
        if (SystemClock.elapsedRealtime() >= readFrom && memory?.on == true) readOut()
        main.postDelayed(::check, CHECK_EVERY)
    }

    private fun askQuiet(then: () -> Unit) = web.evaluateJavascript(QUIET) {
        answered = SystemClock.elapsedRealtime(); quiet = it == "true"
        // A page still being laid out can look too tall for a moment, so a yes is asked for twice before it fills the screen.
        if (quiet || onSwipes == null) then()
        else main.postDelayed({ if (!gone) web.evaluateJavascript(QUIET) { again ->
            quiet = again == "true"
            if (!quiet) onSwipes?.let { tell -> onSwipes = null; tell() }
            then()
        } }, SURE_AFTER)
    }

    /** Fetches what the page saved, if it saved anything since the last time. The page is asked; it can't call the app. */
    private fun readOut(then: () -> Unit = {}) {
        if (memory == null || gone) return then()
        // The mark comes from an answer of the page itself, so it is put in as a quoted text.
        web.evaluateJavascript("(()=>{const t=window.__kept&&__kept(${JSONObject.quote(mark)});return typeof t==='string'&&t.length<=$MOST_KEPT?t:null})()") {
            if (it != null && it.length > 2 && it.startsWith('"') && '|' in it) {
                // A lot of text is asked for less often: writing it takes the phone longer.
                readFrom = SystemClock.elapsedRealtime() + it.length / 100
                saved = it
                if (memory.on) { mark = it.substring(1, it.indexOf('|')); memory.keep(it) }
            }
            then()
        }
    }

    /** The next page that starts in this box finds what was saved. The text is one quoted word, as the web viewer wrote it. */
    private fun handBack() {
        handed?.remove()
        handed = WebViewCompat.addDocumentStartJavaScript(web, "{const SAVED=${saved ?: "''"};$BEFORE_THE_PAGE}", setOf("*"))
    }

    /** Before a page goes, it is asked for what it saved, so the next one in this box starts with all of it. */
    private fun goTo(url: String) {
        if (over) return
        readOut { if (!over) { if (memory != null) handBack(); if (url == web.url) web.reload() else web.loadUrl(url) } }
    }

    /** Stops the page's drawing and timers while nobody is looking. */
    fun sleep(on: Boolean) {
        if (over || asleep == on) return
        asleep = on
        if (on) readOut()
        if (on) web.onPause() else web.onResume()
        answered = SystemClock.elapsedRealtime()
    }

    private fun end(why: String, attempt: String? = null) {
        if (over) return
        close(hung = true)
        stopped(why, attempt)
    }

    // ---- the two sizes

    /** Asks how tall the page became, a few times, because pages draw themselves in steps. */
    private fun measurePage() {
        for (wait in longArrayOf(100, 700, 2_000)) main.postDelayed({
            if (over || big) return@postDelayed
            @Suppress("DEPRECATION") val now = (web.contentHeight * web.scale).toInt()
            if (now > tall) { tall = now; requestLayout() }
        }, wait)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        if (!big) { smallWide = w; smallHigh = h }
        val high = if (big) h else pageHeight(w, h, tall)
        web.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(high, MeasureSpec.EXACTLY))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val w = right - left
        val scale = if (big) 1f else pageScale(w, bottom - top, tall)
        web.layout(0, 0, w, web.measuredHeight)
        web.pivotX = 0f; web.pivotY = 0f
        web.scaleX = scale; web.scaleY = scale
        web.translationX = w * (1 - scale) / 2
    }

    override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean {
        if (holds && !quiet && e.actionMasked == android.view.MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
        return !big
    }

    /** How far down the view the field being typed in ends, 0 to 1, or null when nothing is being typed in. */
    fun fieldEnd(tell: (Float?) -> Unit) {
        if (over) return tell(null)
        web.evaluateJavascript("(()=>{const e=document.activeElement,v=visualViewport;if(!e||e===document.body||!v)return null;return (e.getBoundingClientRect().bottom-v.offsetTop)/v.height})()") { tell(it.toFloatOrNull()) }
    }

    /** A page that still answers is asked for its last words first. Nobody sees or hears it meanwhile. */
    fun close(hung: Boolean = false) {
        if (over) return
        over = true
        main.removeCallbacksAndMessages(null)
        removeView(web)
        if (memory == null || hung) return destroy()
        web.onPause()
        main.postDelayed(::destroy, LAST_WORDS)
        readOut(::destroy)
    }

    private fun destroy() {
        if (gone) return
        gone = true
        memory?.ask = null
        main.removeCallbacksAndMessages(null)
        web.destroy()
    }

    companion object {
        /** The small view: a tall page is laid out up to [MOST_TALL] times its width and scaled until all of that shows, but never below [LEAST]. */
        fun pageHeight(w: Int, h: Int, tall: Int): Int = maxOf(minOf(tall, (w * MOST_TALL).toInt()), h)
        fun pageScale(w: Int, h: Int, tall: Int): Float = (h.toFloat() / pageHeight(w, h, tall).coerceAtLeast(1)).coerceIn(LEAST, 1f)
        private const val MOST_TALL = 2.1f
        private const val LEAST = 0.42f
        private const val STUCK = "This file stopped responding, so it was closed."
        const val ALARM = "This file tried to break out, so it was closed."
        private val ADDRESS = Regex("(?:file|content|intent|android-app):[^\\s'\"]+", RegexOption.IGNORE_CASE)
        private val PHONE_FILES = Regex("^file:/+(?:data|sdcard|storage|mnt|proc|system|etc|android_asset|android_res)(?:/|$)", RegexOption.IGNORE_CASE)
        private const val CHECK_EVERY = 1_000L
        private const val STUCK_AFTER = 6_000L
        private const val LAST_WORDS = 1_000L
        /** The page's own limit is 5 million letters, like a browser's; the marks around them make the text longer. */
        private const val MOST_KEPT = 12_000_000
        private val OUTSIDE = Regex("'((?:https?|wss?)://[^'\\s]+)'")
        /**
         * The page may name its supplies, whole addresses only. Calls of its own (connect-src) stay shut also for those; they
         * reach only [home], the made-up address where this class hands out the page's own files.
         */
        internal fun policy(s: Supplies, home: String? = null) = "default-src data: blob: 'unsafe-inline' 'unsafe-eval'${home?.let { " $it" }.orEmpty()}${s.policy}; connect-src data: blob:${home?.let { " $it" }.orEmpty()}; frame-src 'none'; " +
            "object-src 'none'; form-action 'none'; base-uri 'none'; require-trusted-types-for 'script'; trusted-types default; sandbox allow-scripts allow-forms"
        private val HEADERS = mapOf(
            "Permissions-Policy" to "camera=(), microphone=(), geolocation=(), clipboard-read=(), clipboard-write=(), display-capture=(), usb=(), serial=(), hid=(), midi=(), payment=(), publickey-credentials-get=()",
            "Referrer-Policy" to "no-referrer",
            "X-DNS-Prefetch-Control" to "off",
        )

        /** Sends anything that would still try to leave to an address on this phone where nothing listens. folenzo shows no other web pages. */
        private fun deadEnd() {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) ProxyController.getInstance()
                .setProxyOverride(ProxyConfig.Builder().addProxyRule("127.0.0.1:9").removeImplicitRules().build(), Runnable::run) {}
        }

        /**
         * A web viewer that can't run [BEFORE_THE_PAGE] can't be sealed, and one that is years behind has known holes.
         * Neither runs anybody's code.
         */
        fun canRunCode(context: Context): Boolean {
            val version = WebViewCompat.getCurrentWebViewPackage(context)?.versionName?.substringBefore('.')?.toIntOrNull() ?: return false
            return version >= OLDEST && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        }
        /** Chrome 120 is from December 2023. Phones that still get updates are far past it. */
        private const val OLDEST = 120
        const val TOO_OLD = "This phone's web viewer is too old to run this safely. Update \"Android System WebView\" in the Play Store, then try again."

        private const val SURE_AFTER = 300L
        /** Whether swipes mean nothing to the page: it listens for none, and has nothing to scroll, slide or draw on. A page too big to look through counts as using them. */
        private const val QUIET = "(()=>{try{const D=document,on=['ontouchstart','ontouchmove','onpointerdown','onpointermove','onmousedown','onmousemove'],used=o=>o&&on.some(k=>o[k]);" +
            "if(window.__swipes!==0||used(window)||used(D)||D.querySelector('canvas,video,iframe,object,input[type=range],[draggable=true]'))return false;" +
            "const r=D.scrollingElement;if(!r||r.scrollHeight>innerHeight+2||r.scrollWidth>innerWidth+2)return false;" +
            "const all=D.body.getElementsByTagName('*');if(all.length>400)return false;" +
            "for(const e of [D.body,...all]){if(used(e))return false;const s=getComputedStyle(e);if(s.touchAction!=='auto'&&s.touchAction!=='manipulation')return false;" +
            "if(e!==D.body&&(/auto|scroll/.test(s.overflowY)&&e.scrollHeight>e.clientHeight+1||/auto|scroll/.test(s.overflowX)&&e.scrollWidth>e.clientWidth+1))return false}return true}catch(e){return false}})()"

        /** Also gives the page a memory (localStorage), which a stranger page otherwise lacks. It starts with SAVED, and __kept
         * tells what is in it when that changed; [AppMemory] keeps it. sessionStorage lasts while the file is open. */
        private const val BEFORE_THE_PAGE =
            // Remembers whether the page listens for swipes, for QUIET.
            "(()=>{window.__swipes=0;const P=EventTarget.prototype,a=P.addEventListener;P.addEventListener=function(t){if(/^(touchstart|touchmove|pointerdown|pointermove|mousedown|mousemove|drag)/.test(t))window.__swipes=1;return a.apply(this,arguments)}})();" +
            "(()=>{" +
            // Every way of turning text into page parts goes through this one rule, which the browser itself enforces.
            "const no=t=>(''+t).replace(/<([\\w.-]+:)?link(?![\\w-])/gi,'<meta');" +
            "try{trustedTypes.createPolicy('default',{createHTML:no,createScript:s=>s,createScriptURL:s=>s})}catch(e){}" +
            "const D=Document.prototype,mk=D.createElement,mkNS=D.createElementNS,isLink=n=>/(^|:)link$/i.test(''+n);" +
            // A sheet the page adds while it runs comes in through a "style" tag. The policy still decides which ones.
            "const sheet=d=>{const e=mk.call(d,'style'),v={href:'',rel:''},up=()=>{e.textContent=/stylesheet/i.test(v.rel)&&(/^(https:)?\\/\\//.test(v.href)||v.href&&!/^[\\w+.-]*:/.test(v.href))?'@import url('+v.href.replace(/[\\\\()'\"\\s<]/g,encodeURIComponent).replace(/[()']/g,c=>'%'+c.charCodeAt(0).toString(16))+');':''};" +
            "for(const k of ['href','rel'])Object.defineProperty(e,k,{get:()=>v[k],set:x=>{v[k]=''+x;up()}});" +
            "const sa=e.setAttribute;e.setAttribute=function(k,x){k=(''+k).toLowerCase();if(k in v){v[k]=''+x;up()}else sa.call(this,k,x)};return e};" +
            "D.createElement=function(n,o){n=''+n;return isLink(n)?sheet(this):mk.call(this,n,o)};" +
            "D.createElementNS=function(u,n,o){n=''+n;return mkNS.call(this,u,isLink(n)?'meta':n,o)};" +
            "const CE=self.CustomElementRegistry&&CustomElementRegistry.prototype;if(CE){const d=CE.define;CE.define=function(n,c,o){if(o&&o.extends!==undefined)throw new TypeError('Not available here');return d.call(this,n,c)}}" +
            "try{delete self.XSLTProcessor}catch(e){}" +
            "const X=XMLHttpRequest.prototype,rd=Object.getOwnPropertyDescriptor(X,'response').get;Object.defineProperty(X,'responseXML',{get:()=>null});" +
            "Object.defineProperty(X,'response',{get(){return this.responseType==='document'?null:rd.call(this)}});" +
            "const pf=DOMParser.prototype.parseFromString;DOMParser.prototype.parseFromString=function(t,k){return pf.call(this,/<!ENTITY/i.test(''+t)?'':t,k)};" +
            "try{delete self.android}catch(e){}})();" +
            "for(const k of ['RTCPeerConnection','webkitRTCPeerConnection','RTCDataChannel','WebTransport'])" +
            "try{delete window[k];Object.defineProperty(window,k,{value:undefined})}catch(e){}" +
            "try{delete Navigator.prototype.gpu}catch(e){}" +
            // Message boxes are off, because a page could trap someone in them. The words show as a note in the page instead.
            "window.alert=t=>{const d=document.createElement('div');d.textContent=t;d.style.cssText='position:fixed;left:16px;right:16px;bottom:16px;padding:14px 16px;border-radius:12px;" +
            "background:#16181b;color:#fff;font:15px/1.4 sans-serif;z-index:2147483647';d.onclick=()=>d.remove();(document.body||document.documentElement).append(d);setTimeout(()=>d.remove(),5000)};" +
            // "Are you sure?" can't wait for an answer either, so without this every such button would be dead: the same button pressed again means yes.
            "{const say=window.alert;let asked='',at=0;window.confirm=t=>{t=''+(t??'');const n=Date.now();if(t===asked&&n-at<5000){asked='';return true}asked=t;at=n;say(t+'\\nTap again to confirm.');return false}}" +
            // Reading cookies fails for a stranger page, which would stop its code. It gets a memory of its own instead.
            "{const c=new Map();try{Object.defineProperty(Document.prototype,'cookie',{get:()=>[...c].map(x=>x.join('=')).join('; '),set:t=>{const p=(''+t).split(';')[0],i=p.indexOf('=');if(i>0)c.set(p.slice(0,i).trim(),p.slice(i+1).trim())}})}catch(e){}}" +
            "for(const k of ['localStorage','sessionStorage']){const m=new Map();let size=0,turns=0;const local=k[0]==='l',len=(n,v)=>n.length+v.length," +
            "del=n=>{if(m.has(n)){size-=len(n,m.get(n));m.delete(n);turns++}}," +
            "put=(n,v)=>{const old=m.has(n)?m.get(n):null,now=size-(old===null?0:len(n,old))+len(n,v);if(old===v)return;if(now>5e6)throw new DOMException('The quota has been exceeded.','QuotaExceededError');size=now;m.set(n,v);turns++}," +
            "f={getItem:n=>m.has(''+n)?m.get(''+n):null,setItem:(n,v)=>put(''+n,''+v)," +
            "removeItem:n=>del(''+n),clear:()=>{if(m.size){m.clear();size=0;turns++}},key:i=>[...m.keys()][i]??null};" +
            "if(local){try{if(SAVED)for(const [n,v] of JSON.parse(SAVED.slice(SAVED.indexOf('|')+1)))put(''+n,''+v)}catch(e){}turns=0;" +
            // The mark is this page's own, so what another page saved is never taken for this one's.
            "const me=Math.random().toString(36).slice(2),text=JSON.stringify;Object.defineProperty(window,'__kept',{value:was=>{const now=me+':'+turns;return turns===0||was===now?null:now+'|'+text([...m])}})}" +
            "const s=new Proxy({},{get:(t,n)=>n in f?f[n]:n==='length'?m.size:m.has(n)?m.get(n):undefined,set:(t,n,v)=>(typeof n==='string'&&put(n,''+v),true)," +
            "deleteProperty:(t,n)=>(del(n),true),ownKeys:()=>[...m.keys()],has:(t,n)=>m.has(n)," +
            "getOwnPropertyDescriptor:(t,n)=>m.has(n)?{value:m.get(n),writable:true,enumerable:true,configurable:true}:undefined});" +
            "try{Object.defineProperty(window,k,{value:s})}catch(e){}}"

        /**
         * The maker's page with every "link" tag turned into one that does nothing. The things such tags bring in, like styles
         * and icons from the internet, are refused anyway. Read and sent as plain UTF-8, so another encoding can't hide a tag.
         */
        fun withoutLinks(made: ByteArray, supplies: Supplies = Supplies.NONE, own: OwnFiles = OwnFiles.NONE): ByteArray {
            val text = when {
                made.size > 1 && made[0] == 0xFF.toByte() && made[1] == 0xFE.toByte() -> String(made, Charsets.UTF_16LE)
                made.size > 1 && made[0] == 0xFE.toByte() && made[1] == 0xFF.toByte() -> String(made, Charsets.UTF_16BE)
                else -> made.decodeToString()
            }
            val whole = if (supplies.isEmpty && own.isEmpty) text else STYLE_LINK.replace(text) { styled(it.value, supplies, own) ?: it.value }
            return whole.removePrefix("\uFEFF").replace(LINK, "<meta").toByteArray()
        }

        private val LINK = Regex("<(?:[\\w.-]+:)?link(?![\\w-])", RegexOption.IGNORE_CASE)

        private val STYLE_LINK = Regex("<link\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*>", RegexOption.IGNORE_CASE)

        /** A style sheet the box holds comes in another way than by a "link" tag, at the same place, so it looks the same. */
        private fun styled(tag: String, supplies: Supplies, own: OwnFiles): String? {
            if (!Gatherer.isStyle(tag)) return null
            val link = Gatherer.attribute(tag, "href")?.trim()?.replace("&amp;", "&")?.let { if (it.startsWith("//")) "https:$it" else it } ?: return null
            if (if (SCHEME.containsMatchIn(link)) supplies.answer(link) == null else own.find(link.substringBefore('?').substringBefore('#')) == null) return null
            // Some pages load a sheet "for print" and turn it on once it is there. Here it is there at once.
            val media = Gatherer.attribute(tag, "media")?.takeIf { Gatherer.attribute(tag, "onload") == null && MEDIA.matches(it) }.orEmpty()
            val address = link.replace("\\", "%5C").replace("(", "%28").replace(")", "%29").replace("'", "%27").replace("\"", "%22").replace(" ", "%20").replace("<", "%3C")
            return "<style>@import url($address) $media;</style>"
        }
        private val SCHEME = Regex("^[\\w+.-]*:")
        private val MEDIA = Regex("[\\w\\s():.,-]{1,120}")

        private fun given(s: Supply) = WebResourceResponse(s.type, if (s.type.startsWith("text/") || "javascript" in s.type) "utf-8" else null, 200, "OK", GIVEN, ByteArrayInputStream(s.bytes))
        /** The page is a stranger even to itself, so fonts and modules need this to be let in. */
        private val GIVEN = mapOf("Access-Control-Allow-Origin" to "*", "X-Content-Type-Options" to "nosniff")

        private fun refused() = WebResourceResponse("text/plain", "utf-8", 403, "Refused", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
}
