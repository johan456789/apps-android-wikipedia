package org.wikipedia.bridge

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import org.wikipedia.bridge.JavaScriptActionHandler.setUp
import org.wikipedia.dataclient.RestService
import org.wikipedia.dataclient.ServiceFactory
import org.wikipedia.json.JsonUtil
import org.wikipedia.page.PageTitle
import org.wikipedia.page.PageViewModel
import org.wikipedia.util.UriUtil
import org.wikipedia.util.log.L

/**
 * Two-way communications bridge between JS in a WebView and Java.
 *
 * Messages TO the WebView are sent by calling evaluateJavascript() with the Javascript payload.
 *
 * Messages FROM the WebView are received by leveraging @JavascriptInterface methods.
 */
@SuppressLint("AddJavascriptInterface", "SetJavaScriptEnabled")
class CommunicationBridge(private val communicationBridgeListener: CommunicationBridgeListener) {
    private val eventListeners = HashMap<String, MutableList<JSEventListener>>()
    private var isMetadataReady = false
    private var isPcsReady = false
    private val pendingJSMessages = ArrayList<String>()
    private val pendingEvals = HashMap<String, ValueCallback<String>>()
    private val fullscreenHandler = WebViewFullscreenHandler(this, communicationBridgeListener.webView) { communicationBridgeListener.model.title?.wikiSite }

    // Set by the page so that each JS event can be tagged with the load
    // generation of the document that emitted it. Snapshotted when the event
    // is received (on the JS thread) rather than when it is delivered, since
    // delivery is deferred to the main thread and a superseded document's
    // events may be delivered after a newer load has already been tagged.
    var eventGenerationSupplier: (() -> Long)? = null

    // Generation of the message currently being dispatched to listeners;
    // only valid during synchronous listener invocation.
    var currentMessageGeneration = -1L
        private set

    // URL of the mobile-html document the WebView was last pointed at, used
    // to tell whether a WebView navigation commit belongs to the current load
    // or to a superseded one.
    var lastHtmlUrl: String? = null
        private set

    fun interface JSEventListener {
        fun onMessage(messageType: String, messagePayload: JsonObject?)
    }

    interface CommunicationBridgeListener {
        val webView: WebView
        val model: PageViewModel
        val isPreview: Boolean
        val toolbarMargin: Int
        val messageCardHeight: Float
    }

    init {
        communicationBridgeListener.webView.settings.javaScriptEnabled = true
        communicationBridgeListener.webView.settings.allowUniversalAccessFromFileURLs = true
        communicationBridgeListener.webView.settings.mediaPlaybackRequiresUserGesture = false
        communicationBridgeListener.webView.webChromeClient = CommunicatingChrome()
        communicationBridgeListener.webView.setDownloadListener(WebViewDownloadHandler(communicationBridgeListener.webView))
        communicationBridgeListener.webView.addJavascriptInterface(PcsClientJavascriptInterface(), "pcsClient")
    }

    fun onPcsReady() {
        isPcsReady = true
        flushMessages()
    }

    fun loadBlankPage() {
        communicationBridgeListener.webView.loadUrl("about:blank")
    }

    fun onMetadataReady() {
        isMetadataReady = true
        flushMessages()
    }

    val isLoading: Boolean
        get() = !(isMetadataReady && isPcsReady)

    fun resetHtml(pageTitle: PageTitle, loadGeneration: Long) {
        isPcsReady = false
        isMetadataReady = false
        pendingJSMessages.clear()
        pendingEvals.clear()
        lastHtmlUrl = if (communicationBridgeListener.model.shouldLoadAsMobileWeb) {
            pageTitle.uri.toString()
        } else {
            ServiceFactory.getRestBasePath(pageTitle.wikiSite) +
                    RestService.PAGE_HTML_ENDPOINT + UriUtil.encodeURL(pageTitle.prefixedText)
        }
        // Tag the request with its load generation so that WebView errors can be
        // attributed to the request that produced them, even when several requests
        // for the same URL are issued in quick succession.
        communicationBridgeListener.webView.loadUrl(
            lastHtmlUrl!!, mapOf(LOAD_GENERATION_HEADER to loadGeneration.toString())
        )
    }

    fun cleanup() {
        pendingJSMessages.clear()
        pendingEvals.clear()
        eventListeners.clear()
        incomingMessageHandler?.removeCallbacksAndMessages(null)
        incomingMessageHandler = null
        fullscreenHandler.exit()
        communicationBridgeListener.webView.webViewClient = WebViewClient()
        communicationBridgeListener.webView.setDownloadListener(null)
        communicationBridgeListener.webView.removeJavascriptInterface("pcsClient")
        // Explicitly load a blank page into the WebView, to stop playback of any media.
        loadBlankPage()
    }

    fun addListener(type: String, listener: JSEventListener) {
        eventListeners.getOrPut(type) { ArrayList() }.add(listener)
    }

    fun execute(js: String) {
        pendingJSMessages.add(js)
        flushMessages()
    }

    fun evaluate(js: String, callback: ValueCallback<String>) {
        pendingEvals[js] = callback
        flushMessages()
    }

    fun evaluateImmediate(js: String, callback: ValueCallback<String?>?) {
        communicationBridgeListener.webView.evaluateJavascript(js, callback)
    }

    private fun flushMessages() {
        if (!isPcsReady || !isMetadataReady) {
            return
        }
        for (jsString in pendingJSMessages) {
            communicationBridgeListener.webView.evaluateJavascript(jsString, null)
        }
        pendingJSMessages.clear()
        for ((key, callback) in pendingEvals) {
            communicationBridgeListener.webView.evaluateJavascript(key, callback)
        }
        pendingEvals.clear()
    }

    private var incomingMessageHandler: Handler? = Handler(Looper.getMainLooper(), Handler.Callback { msg ->
        val queued = msg.obj as QueuedBridgeMessage
        val message = queued.message
        if (!eventListeners.containsKey(message.action)) {
            L.e("No such message type registered: " + message.action)
            return@Callback false
        }
        currentMessageGeneration = queued.generation
        try {
            val listeners: List<JSEventListener> = eventListeners[message.action]!!
            for (listener in listeners) {
                listener.onMessage(message.action, message.data)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            L.logRemoteError(e)
        }
        false
    })

    private inner class CommunicatingChrome : WebChromeClient() {
        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
            L.d(consoleMessage.sourceId() + ":" + consoleMessage.lineNumber() + " - " + consoleMessage.message())
            return true
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            fullscreenHandler.show(view, callback)
        }

        override fun onHideCustomView() {
            fullscreenHandler.hide()
        }
    }

    private inner class PcsClientJavascriptInterface {
        /**
         * Called from Javascript to send a message packet to the Java layer. The message must be
         * formatted in JSON, and URL-encoded.
         *
         * @param message JSON structured message received from the WebView.
         */
        @JavascriptInterface
        @Synchronized
        fun onReceiveMessage(message: String?) {
            if (incomingMessageHandler != null) {
                val bridgeMessage: BridgeMessage? = JsonUtil.decodeFromString(message.orEmpty())
                if (bridgeMessage != null) {
                    val queued = QueuedBridgeMessage(bridgeMessage, eventGenerationSupplier?.invoke() ?: -1L)
                    val msg = Message.obtain(incomingMessageHandler, MESSAGE_HANDLE_MESSAGE_FROM_JS, queued)
                    incomingMessageHandler!!.sendMessage(msg)
                } else {
                    L.w("Received malformed message: $message")
                }
            }
        }

        @get:Synchronized
        @get:JavascriptInterface
        val setupSettings: String
            get() = setUp(communicationBridgeListener.webView.context,
                    communicationBridgeListener.model.title!!, communicationBridgeListener.isPreview,
                    communicationBridgeListener.toolbarMargin, communicationBridgeListener.messageCardHeight)
    }

    @Serializable
    private class BridgeMessage {
        val action: String = ""
        val data: JsonObject? = null
    }

    private class QueuedBridgeMessage(val message: BridgeMessage, val generation: Long)

    companion object {
        private const val MESSAGE_HANDLE_MESSAGE_FROM_JS = 1
        const val LOAD_GENERATION_HEADER = "X-Wikipedia-Load-Generation"
    }
}
