package io.screenly.labs.anthias.player

import android.annotation.SuppressLint
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import io.screenly.labs.anthias.backend.database.AssetEntity
import io.screenly.labs.anthias.backend.models.allowedSites
import io.screenly.labs.anthias.backend.models.isAllowedNavigation
import io.screenly.labs.anthias.backend.models.originOf
import java.util.Collections
import java.util.WeakHashMap

/**
 * The screen's input gate, as in Anthias's webview: every touch, click and key press is dropped
 * unless an interactive web page is on screen. Closed until the scheduler opens it. A touch it drops
 * is touch to start ([onBlockedTouch]); it never reaches the page.
 *
 * On an interactive page it also keeps visitors on the page's own site (plus its allowed sites), and
 * leaves out the long-press menu, file pickers and pinch-zoom. All on the main thread.
 */
object TouchGate : PlaybackScheduler.TouchInput {
    private const val TAG = "TouchGate"

    /** The interactive page on screen, or null while the gate is closed. */
    @Volatile private var page: AssetEntity? = null

    /** When the page on screen last had input (elapsedRealtime), or null if it hasn't. */
    @Volatile private var lastInputAt: Long? = null

    /** The sites the page on screen counts as its own: its address, and where its own redirects led. */
    private var ownOrigins: Set<String> = emptySet()

    /** Called for a touch the closed gate dropped. */
    var onBlockedTouch: () -> Unit = {}

    private val webViews: MutableSet<WebView> = Collections.newSetFromMap(WeakHashMap())

    /** WebViews a visitor has touched since the page on screen came up. */
    private val touchedViews: MutableSet<WebView> = Collections.newSetFromMap(WeakHashMap())

    override fun setInteractive(asset: AssetEntity?) {
        page = asset
        lastInputAt = null
        touchedViews.clear()
        ownOrigins = asset?.let { a ->
            // The page's own redirects (http to https, a sign-in hop) took it where it is now.
            val landed = webViews.filter { it.originalUrl == a.uri }.mapNotNull { it.url?.let(::originOf) }
            (listOfNotNull(originOf(a.uri)) + landed).toSet()
        } ?: emptySet()
    }

    override fun msSinceInput(): Long? = lastInputAt?.let { SystemClock.elapsedRealtime() - it }

    override fun resetSession() {
        // Android's WebView has one cookie jar and one Web Storage for the whole app, so this clears
        // them for every page, not only the interactive one.
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        webViews.forEach {
            it.clearCache(true)
            it.clearFormData()
            it.clearHistory()
        }
        Log.i(TAG, "Web session reset")
    }

    /** From the activity: whether to pass [event] on. */
    fun allowTouch(event: MotionEvent): Boolean {
        // As on Anthias, only touchscreens: a mouse isn't passed on, so no pointer shows on the signage.
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) return false
        if (page != null) {
            lastInputAt = SystemClock.elapsedRealtime()
            return true
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) onBlockedTouch()
        return false
    }

    /** From the activity: whether to pass [event] on. System keys (volume, Back, Home) always are. */
    fun allowKey(event: KeyEvent): Boolean {
        if (event.isSystem) return true
        if (page == null) return false
        lastInputAt = SystemClock.elapsedRealtime()
        return true
    }

    /** gapless's `configureWebView`: called for every WebView the player makes. */
    @SuppressLint("ClickableViewAccessibility") // the listener only notes the touch and passes it on
    fun configure(view: WebView) {
        webViews += view
        view.settings.apply {
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            setSupportMultipleWindows(false) // target=_blank opens in place, through the check below
        }
        view.isLongClickable = false
        view.isHapticFeedbackEnabled = false
        view.setOnLongClickListener { true } // no long-press menu or text selection
        view.setDownloadListener { _, _, _, _, _ -> Log.i(TAG, "Blocked a download") }
        view.setOnTouchListener { v, _ ->
            touchedViews += v as WebView
            false
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams,
            ): Boolean {
                filePathCallback.onReceiveValue(null)
                return true
            }
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                !allowsNavigation(view, request)

            // The page's own redirects can still be landing after the gate opened; until a visitor
            // touches it, where it lands counts as its own site.
            override fun onPageFinished(view: WebView, url: String) {
                val asset = page ?: return
                if (view in touchedViews || view.originalUrl != asset.uri) return
                originOf(url)?.let { ownOrigins = ownOrigins + it }
            }

            // gapless replaces a WebView whose renderer is gone itself, and doesn't pass this on.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean = true
        }
    }

    private fun allowsNavigation(view: WebView, request: WebResourceRequest): Boolean {
        val asset = page
        // Only a page a visitor has touched is held to its site; until then it's the page's own doing.
        if (!request.isForMainFrame || asset == null || view !in touchedViews) return true
        val url = request.url.toString()
        val allowed = isAllowedNavigation(url, ownOrigins, asset.allowedSites())
        if (!allowed) Log.i(TAG, "Blocked a link to another site")
        return allowed
    }
}
