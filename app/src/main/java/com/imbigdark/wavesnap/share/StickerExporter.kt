package com.imbigdark.wavesnap.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * Handles saving transparent PNG stickers to MediaStore, sharing via Android Sharesheet,
 * copying text/image to the clipboard, opening links, and starting cross-app drag-and-drop.
 */
object StickerExporter {

    private fun authority(context: Context): String = "${context.packageName}.fileprovider"

    fun writeTempStickerUri(context: Context, bitmap: Bitmap): Uri? {
        return try {
            val dir = File(context.cacheDir, "shared_stickers").apply { mkdirs() }
            // Keep cache lean by pruning old temp stickers
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(8)?.forEach { it.delete() }
            val file = File(dir, "wavesnap_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            FileProvider.getUriForFile(context, authority(context), file)
        } catch (_: Throwable) {
            null
        }
    }

    fun saveStickerToMediaStore(context: Context, bitmap: Bitmap): Uri? {
        val fileName = "WaveSnap_Sticker_${System.currentTimeMillis()}.png"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/WaveSnap/Stickers",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            Toast.makeText(context, "Sticker saved to Pictures/WaveSnap/Stickers", Toast.LENGTH_SHORT).show()
            uri
        } catch (_: Throwable) {
            resolver.delete(uri, null, null)
            null
        }
    }

    fun shareSticker(context: Context, bitmap: Bitmap) {
        val uri = writeTempStickerUri(context, bitmap) ?: return
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Share sticker").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun copyStickerToClipboard(context: Context, bitmap: Bitmap): Boolean {
        val uri = writeTempStickerUri(context, bitmap) ?: return false
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        cm.setPrimaryClip(ClipData.newUri(context.contentResolver, "WaveSnap Sticker", uri))
        Toast.makeText(context, "Sticker copied", Toast.LENGTH_SHORT).show()
        return true
    }

    fun copyText(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("WaveSnap Text", text))
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }

    fun shareText(context: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, "Share text").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun openUri(context: Context, uriString: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "No app available to open link", Toast.LENGTH_SHORT).show()
        }
    }

    fun startStickerDrag(view: View, bitmap: Bitmap): Boolean {
        val uri = writeTempStickerUri(view.context, bitmap) ?: return false
        val clip = ClipData.newUri(view.context.contentResolver, "WaveSnap Sticker", uri)
        val shadow = View.DragShadowBuilder(view)
        val flags = View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            view.startDragAndDrop(clip, shadow, bitmap, flags)
        } else {
            @Suppress("DEPRECATION")
            view.startDrag(clip, shadow, bitmap, 0)
        }
    }
}
