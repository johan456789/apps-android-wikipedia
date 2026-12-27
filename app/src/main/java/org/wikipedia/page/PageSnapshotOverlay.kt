package org.wikipedia.page

import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import android.webkit.WebView
import android.widget.ImageView
import androidx.core.graphics.createBitmap
import androidx.core.view.isVisible

/**
 * Keeps a picture of the previous article on screen while the next one is loaded and scrolled to
 * its saved position underneath, so that the top of the article doesn't flash first.
 */
class PageSnapshotOverlay(private val window: Window, private val webView: WebView, private val snapshotView: ImageView) {
    private var requestId = 0
    private val clearRunnable = Runnable { clear() }

    fun show() {
        clear()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || webView.width <= 0 || webView.height <= 0) {
            return
        }
        val location = IntArray(2).also { webView.getLocationInWindow(it) }
        val bounds = Rect(location[0], location[1], location[0] + webView.width, location[1] + webView.height)
        val bitmap = createBitmap(webView.width, webView.height)
        val currentRequestId = requestId
        snapshotView.postDelayed(clearRunnable, MAX_SHOW_MS)
        PixelCopy.request(window, bounds, bitmap, { result ->
            if (result == PixelCopy.SUCCESS && currentRequestId == requestId) {
                snapshotView.setImageBitmap(bitmap)
                snapshotView.isVisible = true
            }
        }, Handler(Looper.getMainLooper()))
    }

    fun clearAfterTimeout() {
        snapshotView.removeCallbacks(clearRunnable)
        snapshotView.postDelayed(clearRunnable, MAX_SHOW_AFTER_PAGE_START_MS)
    }

    fun clearAfterNextDraw() {
        val currentRequestId = requestId
        webView.postVisualStateCallback(currentRequestId.toLong(), object : WebView.VisualStateCallback() {
            override fun onComplete(callbackRequestId: Long) {
                snapshotView.postOnAnimation {
                    if (currentRequestId == requestId) {
                        clear()
                    }
                }
            }
        })
    }

    fun clear() {
        requestId++
        snapshotView.removeCallbacks(clearRunnable)
        snapshotView.isVisible = false
        snapshotView.setImageDrawable(null)
    }

    companion object {
        private const val MAX_SHOW_MS = 5000L
        private const val MAX_SHOW_AFTER_PAGE_START_MS = 700L
    }
}
