package com.example

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import com.example.ui.GeminiWebViewScreen
import com.example.ui.HtmlPreviewDialog
import com.example.ui.SplashOverlay
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private var webView: WebView? = null
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private var isDarkTheme by mutableStateOf<Boolean?>(null)
    private var previewHtmlContent by mutableStateOf<String?>(null)
    private var showExitConfirm by mutableStateOf(false)
    private var showSplash by mutableStateOf(true)
    private var isPageLoaded by mutableStateOf(false)

    private val openSingleDocument =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            val result = if (uri != null) arrayOf(uri) else null
            filePathCallback?.onReceiveValue(result)
            filePathCallback = null
        }

    private val openMultipleDocuments =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
            val result = if (uris.isNotEmpty()) uris.toTypedArray() else null
            filePathCallback?.onReceiveValue(result)
            filePathCallback = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = isDarkTheme ?: systemDark

            LaunchedEffect(Unit) {
                delay(1150)
                if (isPageLoaded) {
                    showSplash = false
                }
            }
            LaunchedEffect(isPageLoaded) {
                if (isPageLoaded) {
                    delay(850)
                    showSplash = false
                }
            }
            // Safety cap so splash never hangs indefinitely on slow networks
            LaunchedEffect(Unit) {
                delay(2400)
                showSplash = false
            }

            LaunchedEffect(effectiveDark, showSplash) {
                val barColor = when {
                    showSplash -> 0xFF00040F.toInt()
                    effectiveDark -> 0xFF0E1729.toInt()
                    else -> 0xFFFFFFFF.toInt()
                }
                val useLightIcons = showSplash || effectiveDark
                enableEdgeToEdge(
                    statusBarStyle = if (useLightIcons) {
                        SystemBarStyle.dark(barColor)
                    } else {
                        SystemBarStyle.light(barColor, barColor)
                    },
                    navigationBarStyle = if (useLightIcons) {
                        SystemBarStyle.dark(barColor)
                    } else {
                        SystemBarStyle.light(barColor, barColor)
                    }
                )
            }

            BackHandler(enabled = true) {
                when {
                    previewHtmlContent != null -> previewHtmlContent = null
                    showExitConfirm -> showExitConfirm = false
                    else -> handleBackNavigation()
                }
            }

            MyApplicationTheme(darkTheme = effectiveDark) {
                Box(modifier = Modifier.fillMaxSize()) {
                    GeminiWebViewScreen(
                        isDark = effectiveDark,
                        onWebViewCreated = { wv -> webView = wv },
                        onPageReady = { isPageLoaded = true },
                        onThemeChanged = { dark -> isDarkTheme = dark },
                        onPreviewHtml = { html -> previewHtmlContent = html },
                        onKeepScreenOn = { keepOn ->
                            if (keepOn) {
                                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            } else {
                                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            }
                        },
                        onRequestFileChooser = { callback, isMultiple ->
                            filePathCallback?.onReceiveValue(null)
                            filePathCallback = callback
                            try {
                                if (isMultiple) {
                                    openMultipleDocuments.launch(arrayOf("*/*"))
                                } else {
                                    openSingleDocument.launch(arrayOf("*/*"))
                                }
                            } catch (_: Exception) {
                                filePathCallback?.onReceiveValue(null)
                                filePathCallback = null
                            }
                        }
                    )

                    SplashOverlay(visible = showSplash)
                }

                previewHtmlContent?.let { html ->
                    HtmlPreviewDialog(
                        htmlContent = html,
                        isDark = effectiveDark,
                        onDismiss = { previewHtmlContent = null }
                    )
                }

                if (showExitConfirm) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        AlertDialog(
                            onDismissRequest = { showExitConfirm = false },
                            title = {
                                Text(
                                    text = stringResource(R.string.confirm_exit_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            },
                            text = {
                                Text(
                                    text = stringResource(R.string.confirm_exit_busy),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        showExitConfirm = false
                                        finish()
                                    },
                                    modifier = Modifier.testTag("exit_confirm_button")
                                ) {
                                    Text(text = stringResource(R.string.exit))
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { showExitConfirm = false },
                                    modifier = Modifier.testTag("exit_cancel_button")
                                ) {
                                    Text(text = stringResource(R.string.cancel))
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    private fun handleBackNavigation() {
        val wv = webView ?: run {
            finish()
            return
        }
        wv.evaluateJavascript("(window.__handleAndroidBack ? window.__handleAndroidBack() : 'exit')") { raw ->
            val result = raw?.trim()?.trim('"') ?: "exit"
            when (result) {
                "handled" -> Unit
                "busy" -> showExitConfirm = true
                else -> {
                    if (wv.canGoBack()) {
                        wv.goBack()
                    } else {
                        finish()
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        webView?.apply {
            stopLoading()
            removeJavascriptInterface("AndroidBridge")
            destroy()
        }
        webView = null
        super.onDestroy()
    }
}
