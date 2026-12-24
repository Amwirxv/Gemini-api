package com.example.bridge

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.R
import java.io.File
import java.io.FileOutputStream

object FileHelper {

    fun copyToClipboard(context: Context, text: String): Boolean {
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText(context.getString(R.string.app_name), text)
            clipboard.setPrimaryClip(clip)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openTelegramProfile(context: Context, rawUsername: String) {
        val username = rawUsername.trim().removePrefix("@").filter { it.isLetterOrDigit() || it == '_' }
        if (username.isEmpty()) return

        val appUri = Uri.parse("tg://resolve?domain=$username")
        val webUri = Uri.parse("https://t.me/$username")

        try {
            val tgIntent = Intent(Intent.ACTION_VIEW, appUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(tgIntent)
        } catch (_: ActivityNotFoundException) {
            openExternalUrl(context, webUri)
        } catch (_: Exception) {
            openExternalUrl(context, webUri)
        }
    }

    fun openTelegramUrl(context: Context, url: String) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        if (uri.scheme.equals("tg", ignoreCase = true)) {
            val domain = uri.getQueryParameter("domain")
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                return
            } catch (_: Exception) {
                if (!domain.isNullOrBlank()) {
                    openExternalUrl(context, Uri.parse("https://t.me/$domain"))
                    return
                }
            }
        } else {
            val host = uri.host?.lowercase().orEmpty()
            if (host == "t.me" || host == "www.t.me" || host == "telegram.me" || host == "telegram.dog") {
                val pathSegment = uri.pathSegments.firstOrNull()
                if (!pathSegment.isNullOrBlank() && pathSegment.matches(Regex("^[A-Za-z0-9_]{3,}$"))) {
                    openTelegramProfile(context, pathSegment)
                    return
                }
            }
        }
        openExternalUrl(context, uri)
    }

    fun openExternalUrl(context: Context, uri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                context.getString(R.string.telegram_open_error),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun sanitizeFileName(rawName: String): String {
        val cleaned = rawName.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim('.')
        return cleaned.ifEmpty { "download.txt" }
    }

    fun resolveMimeType(fileName: String, declaredMime: String?): String {
        if (!declaredMime.isNullOrBlank() && declaredMime != "application/octet-stream") {
            return declaredMime.substringBefore(';').trim()
        }
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
            when (ext) {
                "md" -> return "text/markdown"
                "json" -> return "application/json"
                "mp3" -> return "audio/mpeg"
                "html", "htm" -> return "text/html"
                "txt", "log", "csv" -> return "text/plain"
            }
        }
        return "application/octet-stream"
    }

    fun saveBase64File(
        context: Context,
        base64Data: String,
        rawFileName: String,
        rawMimeType: String?
    ): Boolean {
        val fileName = sanitizeFileName(rawFileName)
        val mimeType = resolveMimeType(fileName, rawMimeType)
        val bytes = try {
            Base64.decode(base64Data, Base64.DEFAULT)
        } catch (_: Exception) {
            Toast.makeText(context, context.getString(R.string.file_save_error), Toast.LENGTH_SHORT).show()
            return false
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore insert returned null")
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } ?: throw IllegalStateException("Unable to open output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Toast.makeText(
                    context,
                    context.getString(R.string.file_saved, fileName),
                    Toast.LENGTH_LONG
                ).show()
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.cacheDir, "shared").also { it.mkdirs() }
                if (!dir.exists()) dir.mkdirs()
                val file = uniqueFile(dir, fileName)
                FileOutputStream(file).use { it.write(bytes) }
                Toast.makeText(
                    context,
                    context.getString(R.string.file_saved, file.name),
                    Toast.LENGTH_LONG
                ).show()
                shareFile(context, file, mimeType)
            }
            true
        } catch (_: Exception) {
            Toast.makeText(context, context.getString(R.string.file_save_error), Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun uniqueFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($index)$ext")
            index++
        }
        return candidate
    }

    private fun shareFile(context: Context, file: File, mimeType: String) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, context.getString(R.string.download_share)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
            // File is already saved; ignore share errors
        }
    }
}
