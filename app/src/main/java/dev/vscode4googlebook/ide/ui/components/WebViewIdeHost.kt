package dev.vscode4googlebook.ide.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Message
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon as AndroidPointerIcon
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.vscode4googlebook.ide.data.model.ConnectionProfile
import dev.vscode4googlebook.ide.data.model.ShortcutConfig
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Routes external OAuth (GitHub, Microsoft, etc.) and web links out to Android's
 * system browser while keeping local workbench traffic (127.0.0.1 / localhost) inside WebView.
 */
object ExternalUrlRouter {
    fun shouldOpenExternally(url: String): Boolean {
        val parsed = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = parsed.host?.lowercase() ?: return false
        return host != "127.0.0.1" && host != "localhost" && host != "::1"
    }
}

data class LocalWindowRequest(
    val folderPath: String? = null,
    val emptyWorkspace: Boolean = true
)

/**
 * Parses internal VS Code popup URLs (e.g. File -> New Window `/?ew=true` or
 * Open Folder in New Window `/?folder=/path`) so they launch a native authenticated
 * Android window instead of opening an unauthenticated browser tab.
 */
object LocalPopupRouter {
    fun parseLocalWindowRequest(url: String): LocalWindowRequest? {
        val parsed = runCatching { URI(url) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = parsed.host?.lowercase() ?: return null
        if (host != "127.0.0.1" && host != "localhost" && host != "::1") return null

        val query = parsed.rawQuery.orEmpty()
        val params = query.split("&")
            .filter { it.isNotBlank() }
            .associate { part ->
                val idx = part.indexOf('=')
                if (idx >= 0) {
                    val k = URLDecoder.decode(part.substring(0, idx), StandardCharsets.UTF_8.name())
                    val v = URLDecoder.decode(part.substring(idx + 1), StandardCharsets.UTF_8.name())
                    k to v
                } else {
                    URLDecoder.decode(part, StandardCharsets.UTF_8.name()) to ""
                }
            }

        val folder = params["folder"]?.takeIf { it.isNotBlank() }
        val isEmpty = folder == null
        return LocalWindowRequest(folderPath = folder, emptyWorkspace = isEmpty)
    }
}

/**
 * Maps CSS `cursor` values reported by VS Code / Monaco on hover to native Android
 * `PointerIcon` types so mouse cursors (I-beam, resize arrows, hand, etc.) update
 * immediately on hover without requiring a click.
 */
object CssCursorMapper {
    fun toAndroidPointerIconType(cssCursor: String?): Int {
        return when (cssCursor?.trim()?.lowercase()) {
            "text", "vertical-text" -> AndroidPointerIcon.TYPE_TEXT
            "ew-resize", "col-resize", "e-resize", "w-resize" -> AndroidPointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW
            "ns-resize", "row-resize", "n-resize", "s-resize" -> AndroidPointerIcon.TYPE_VERTICAL_DOUBLE_ARROW
            "nesw-resize", "ne-resize", "sw-resize" -> AndroidPointerIcon.TYPE_TOP_RIGHT_DIAGONAL_DOUBLE_ARROW
            "nwse-resize", "nw-resize", "se-resize" -> AndroidPointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW
            "pointer" -> AndroidPointerIcon.TYPE_HAND
            "grab" -> AndroidPointerIcon.TYPE_GRAB
            "grabbing" -> AndroidPointerIcon.TYPE_GRABBING
            "move", "all-scroll" -> AndroidPointerIcon.TYPE_ALL_SCROLL
            "not-allowed", "no-drop" -> AndroidPointerIcon.TYPE_NO_DROP
            "wait", "progress" -> AndroidPointerIcon.TYPE_WAIT
            "crosshair" -> AndroidPointerIcon.TYPE_CROSSHAIR
            "zoom-in" -> AndroidPointerIcon.TYPE_ZOOM_IN
            "zoom-out" -> AndroidPointerIcon.TYPE_ZOOM_OUT
            "help" -> AndroidPointerIcon.TYPE_HELP
            "copy" -> AndroidPointerIcon.TYPE_COPY
            "alias" -> AndroidPointerIcon.TYPE_ALIAS
            "cell" -> AndroidPointerIcon.TYPE_CELL
            else -> AndroidPointerIcon.TYPE_ARROW
        }
    }

    /**
     * Injected once per page load; tracks pointer hover via rAF-throttled pointermove
     * and notifies AndroidCursorBridge only when the resolved CSS cursor actually changes.
     */
    val HOVER_TRACKER_JS: String = """
        (function() {
          if (window.__vscode4gbCursorTrackerInstalled) return;
          window.__vscode4gbCursorTrackerInstalled = true;
          var lastCursor = '';
          var rafPending = false;
          var lastX = 0, lastY = 0;

          function resolveCursor(x, y) {
            var el = document.elementFromPoint(x, y);
            if (!el) return 'default';
            if (el.classList) {
              if (el.classList.contains('monaco-sash')) {
                return el.classList.contains('horizontal') ? 'ns-resize' : 'ew-resize';
              }
            }
            var cur = window.getComputedStyle(el).cursor || 'default';
            if (cur === 'auto' && el.closest && el.closest('.monaco-editor .view-lines')) {
              return 'text';
            }
            return cur;
          }

          function flush() {
            rafPending = false;
            try {
              var c = resolveCursor(lastX, lastY);
              if (c !== lastCursor) {
                lastCursor = c;
                if (window.AndroidCursorBridge && window.AndroidCursorBridge.setCursor) {
                  window.AndroidCursorBridge.setCursor(c);
                }
              }
            } catch (e) {}
          }

          document.addEventListener('pointermove', function(e) {
            lastX = e.clientX;
            lastY = e.clientY;
            if (!rafPending) {
              rafPending = true;
              requestAnimationFrame(flush);
            }
          }, { passive: true, capture: true });

          document.addEventListener('pointerleave', function() {
            if (lastCursor !== 'default') {
              lastCursor = 'default';
              if (window.AndroidCursorBridge && window.AndroidCursorBridge.setCursor) {
                window.AndroidCursorBridge.setCursor('default');
              }
            }
          }, { passive: true });
        })();
    """.trimIndent()
}

/**
 * Chrome-free, native-feeling full-screen VS Code IDE host.
 * No extra top toolbar or floating buttons — behaves like a standalone native Android desktop app.
 */
@Composable
fun WebViewIdeHost(
    profile: ConnectionProfile,
    workspaceUrl: String,
    shortcutConfig: ShortcutConfig,
    onLaunchTerminal: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onOpenLocalWindowRequest: (LocalWindowRequest) -> Unit,
    onRequestFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Unit,
    onDownloadRequested: (url: String, userAgent: String, contentDisposition: String, mimeType: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loadError by rememberSaveable(workspaceUrl) { mutableStateOf<String?>(null) }
    var loadedUrl by rememberSaveable { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                IdeWebView(context, shortcutConfigProvider = { shortcutConfig }).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    configureIdeSettings(profile.zoomPercent)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val target = request?.url?.toString() ?: return false
                            if (ExternalUrlRouter.shouldOpenExternally(target)) {
                                onOpenExternalUrl(target)
                                return true
                            }
                            return false
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) {
                                loadError = error?.description?.toString()
                                    ?: "Lost connection to OpenVSCode Server."
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript(CssCursorMapper.HOVER_TRACKER_JS, null)
                            view?.requestFocus()
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: Message?
                        ): Boolean {
                            fun routePopupUrl(popupUrl: String) {
                                if (ExternalUrlRouter.shouldOpenExternally(popupUrl)) {
                                    onOpenExternalUrl(popupUrl)
                                } else {
                                    val localReq = LocalPopupRouter.parseLocalWindowRequest(popupUrl)
                                        ?: LocalWindowRequest(folderPath = null, emptyWorkspace = true)
                                    onOpenLocalWindowRequest(localReq)
                                }
                            }

                            val href = view?.hitTestResult?.extra
                            if (!href.isNullOrBlank()) {
                                routePopupUrl(href)
                                return false
                            }
                            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                            val tempView = WebView(context).apply {
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        w: WebView?,
                                        req: WebResourceRequest?
                                    ): Boolean {
                                        val popupUrl = req?.url?.toString()
                                        if (!popupUrl.isNullOrBlank()) {
                                            routePopupUrl(popupUrl)
                                        }
                                        w?.destroy()
                                        return true
                                    }

                                    override fun onPageStarted(
                                        w: WebView?,
                                        url: String?,
                                        favicon: android.graphics.Bitmap?
                                    ) {
                                        if (!url.isNullOrBlank() && url != "about:blank") {
                                            routePopupUrl(url)
                                            w?.stopLoading()
                                            w?.destroy()
                                        }
                                    }
                                }
                            }
                            transport.webView = tempView
                            resultMsg.sendToTarget()
                            return true
                        }

                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>,
                            fileChooserParams: FileChooserParams
                        ): Boolean {
                            onRequestFileChooser(filePathCallback, fileChooserParams)
                            return true
                        }
                    }
                    setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                        onDownloadRequested(url, userAgent, contentDisposition, mimeType)
                    })
                    webViewRef = this
                    loadedUrl = workspaceUrl
                    loadUrl(workspaceUrl)
                }
            },
            update = { view ->
                view.settings.textZoom = profile.zoomPercent
                if (loadedUrl != workspaceUrl) {
                    loadError = null
                    loadedUrl = workspaceUrl
                    view.loadUrl(workspaceUrl)
                }
            }
        )

        loadError?.let { errorMsg ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 480.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Disconnected from OpenVSCode Server",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = {
                                    loadError = null
                                    webViewRef?.loadUrl(workspaceUrl)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Reconnect", maxLines = 1, softWrap = false)
                            }
                            FilledTonalButton(
                                onClick = onLaunchTerminal,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            ) {
                                Icon(Icons.Default.Terminal, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Wake VM", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesktopIconTooltipButton(
    tooltip: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState()
    ) {
        IconButton(
            onClick = onClick,
            modifier = modifier
                .minimumInteractiveComponentSize()
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .pointerHoverIcon(PointerIcon.Hand)
        ) {
            content()
        }
    }
}

@SuppressLint("ViewConstructor")
private class IdeWebView(
    context: android.content.Context,
    private val shortcutConfigProvider: () -> ShortcutConfig
) : WebView(context) {

    @Volatile
    private var currentPointerIconType: Int = AndroidPointerIcon.TYPE_ARROW

    private inner class CursorBridge {
        @JavascriptInterface
        fun setCursor(cssCursor: String?) {
            val nextType = CssCursorMapper.toAndroidPointerIconType(cssCursor)
            if (nextType != currentPointerIconType) {
                currentPointerIconType = nextType
                post {
                    pointerIcon = AndroidPointerIcon.getSystemIcon(context, nextType)
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    fun configureIdeSettings(zoomPercent: Int) {
        isFocusable = true
        isFocusableInTouchMode = true
        addJavascriptInterface(CursorBridge(), "AndroidCursorBridge")
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(this@IdeWebView, true)
        }
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            useWideViewPort = true
            loadWithOverviewMode = false
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = zoomPercent
        }
    }

    override fun onResolvePointerIcon(event: MotionEvent?, pointerIndex: Int): AndroidPointerIcon {
        return AndroidPointerIcon.getSystemIcon(context, currentPointerIconType)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val mapped = DesktopKeyBridge.mapKeyEvent(
                androidKeyCode = event.keyCode,
                isCtrlPressed = event.isCtrlPressed,
                isShiftPressed = event.isShiftPressed,
                isAltPressed = event.isAltPressed,
                config = shortcutConfigProvider()
            )
            if (mapped != null) {
                evaluateJavascript(mapped.toJavascript(), null)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
