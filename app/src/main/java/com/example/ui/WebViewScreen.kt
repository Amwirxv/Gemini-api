package com.example.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.view.ViewGroup
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.bridge.AndroidBridge
import com.example.bridge.FileHelper
import java.io.ByteArrayInputStream

private const val APP_HOST = "app.local"
const val APP_START_URL = "https://$APP_HOST/index.html"

private data class JsDialogState(
    val message: String,
    val isConfirm: Boolean,
    val result: JsResult
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GeminiWebViewScreen(
    isDark: Boolean,
    onWebViewCreated: (WebView) -> Unit,
    onPageReady: () -> Unit,
    onThemeChanged: (Boolean) -> Unit,
    onPreviewHtml: (String) -> Unit,
    onKeepScreenOn: (Boolean) -> Unit,
    onRequestFileChooser: (
        callback: ValueCallback<Array<Uri>>,
        isMultiple: Boolean
    ) -> Unit
) {
    var jsDialog by remember { mutableStateOf<JsDialogState?>(null) }
    val bgColor = MaterialTheme.colorScheme.background
    val bgInt = android.graphics.Color.argb(
        (bgColor.alpha * 255).toInt(),
        (bgColor.red * 255).toInt(),
        (bgColor.green * 255).toInt(),
        (bgColor.blue * 255).toInt()
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .safeDrawingPadding()
            .imePadding()
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .testTag("main_webview"),
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    overScrollMode = WebView.OVER_SCROLL_NEVER
                    setBackgroundColor(bgInt)

                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                        mediaPlaybackRequiresUserGesture = false
                        allowFileAccess = false
                        allowContentAccess = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        setSupportMultipleWindows(false)
                        javaScriptCanOpenWindowsAutomatically = false
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        builtInZoomControls = false
                        displayZoomControls = false
                        textZoom = 100
                    }

                    val bridge = AndroidBridge(
                        context = context,
                        onThemeChanged = onThemeChanged,
                        onPreviewHtml = onPreviewHtml,
                        onKeepScreenOn = onKeepScreenOn
                    )
                    addJavascriptInterface(bridge, "AndroidBridge")

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val url = request?.url ?: return null
                            if (url.host.equals(APP_HOST, ignoreCase = true)) {
                                val path = url.path.orEmpty()
                                if (path.isEmpty() || path == "/" || path == "/index.html") {
                                    return try {
                                        val stream = context.assets.open("index.html")
                                        WebResourceResponse(
                                            "text/html",
                                            "UTF-8",
                                            200,
                                            "OK",
                                            mapOf("Cache-Control" to "no-store"),
                                            stream
                                        )
                                    } catch (_: Exception) {
                                        null
                                    }
                                }
                                if (path == "/mascot.png") {
                                    return try {
                                        val stream = context.assets.open("mascot.png")
                                        WebResourceResponse(
                                            "image/png",
                                            null,
                                            200,
                                            "OK",
                                            mapOf("Cache-Control" to "max-age=86400"),
                                            stream
                                        )
                                    } catch (_: Exception) {
                                        null
                                    }
                                }
                                if (path == "/favicon.ico") {
                                    return WebResourceResponse(
                                        "image/x-icon",
                                        "UTF-8",
                                        204,
                                        "No Content",
                                        emptyMap(),
                                        ByteArrayInputStream(ByteArray(0))
                                    )
                                }
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            onPageReady()
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val url = request?.url ?: return false
                            val host = url.host?.lowercase().orEmpty()
                            val scheme = url.scheme?.lowercase().orEmpty()
                            if (host == APP_HOST) return false

                            if (scheme == "tg" || host == "t.me" || host == "www.t.me" || host == "telegram.me" || host == "telegram.dog") {
                                FileHelper.openTelegramUrl(context, url.toString())
                                return true
                            }
                            if (scheme == "http" || scheme == "https" || scheme == "mailto") {
                                FileHelper.openExternalUrl(context, url)
                                return true
                            }
                            return true
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            if (filePathCallback == null) return false
                            val isMultiple =
                                fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                            onRequestFileChooser(filePathCallback, isMultiple)
                            return true
                        }

                        override fun onJsAlert(
                            view: WebView?,
                            url: String?,
                            message: String?,
                            result: JsResult?
                        ): Boolean {
                            if (result == null) return false
                            jsDialog = JsDialogState(
                                message = message.orEmpty(),
                                isConfirm = false,
                                result = result
                            )
                            return true
                        }

                        override fun onJsConfirm(
                            view: WebView?,
                            url: String?,
                            message: String?,
                            result: JsResult?
                        ): Boolean {
                            if (result == null) return false
                            jsDialog = JsDialogState(
                                message = message.orEmpty(),
                                isConfirm = true,
                                result = result
                            )
                            return true
                        }
                    }

                    onWebViewCreated(this)
                    loadUrl(APP_START_URL)
                }
            },
            update = { webView ->
                webView.setBackgroundColor(bgInt)
            }
        )
    }

    jsDialog?.let { dialog ->
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            AlertDialog(
                onDismissRequest = {
                    if (dialog.isConfirm) dialog.result.cancel() else dialog.result.confirm()
                    jsDialog = null
                },
                text = {
                    Text(
                        text = dialog.message,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            dialog.result.confirm()
                            jsDialog = null
                        },
                        modifier = Modifier.testTag("js_dialog_confirm")
                    ) {
                        Text(text = stringResource(R.string.ok))
                    }
                },
                dismissButton = if (dialog.isConfirm) {
                    {
                        TextButton(
                            onClick = {
                                dialog.result.cancel()
                                jsDialog = null
                            },
                            modifier = Modifier.testTag("js_dialog_cancel")
                        ) {
                            Text(text = stringResource(R.string.cancel))
                        }
                    }
                } else {
                    null
                }
            )
        }
    }
}
