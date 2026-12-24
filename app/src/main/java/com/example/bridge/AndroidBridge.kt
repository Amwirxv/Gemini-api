package com.example.bridge

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

class AndroidBridge(
    private val context: Context,
    private val onThemeChanged: (Boolean) -> Unit,
    private val onPreviewHtml: (String) -> Unit,
    private val onKeepScreenOn: (Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun openTelegram(username: String) {
        mainHandler.post {
            FileHelper.openTelegramProfile(context, username)
        }
    }

    @JavascriptInterface
    fun saveFileBase64(base64Data: String, fileName: String, mimeType: String) {
        mainHandler.post {
            FileHelper.saveBase64File(context, base64Data, fileName, mimeType)
        }
    }

    @JavascriptInterface
    fun copyText(text: String): Boolean {
        return FileHelper.copyToClipboard(context, text)
    }

    @JavascriptInterface
    fun previewHtml(html: String) {
        mainHandler.post {
            onPreviewHtml(html)
        }
    }

    @JavascriptInterface
    fun setTheme(isDark: Boolean) {
        mainHandler.post {
            onThemeChanged(isDark)
        }
    }

    @JavascriptInterface
    fun setKeepScreenOn(keepOn: Boolean) {
        mainHandler.post {
            onKeepScreenOn(keepOn)
        }
    }
}
