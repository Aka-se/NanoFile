package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object ThumbnailCache {
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cacheSizeKb = (maxMemoryKb / 8).coerceAtLeast(8 * 1024)

    private val bitmapCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int {
            return bitmap.byteCount / 1024
        }
    }

    private val renderMutex = Mutex()

    suspend fun loadPdfPageBitmap(
        context: Context,
        localPath: String?,
        contentUri: Uri?,
        pageIndex: Int = 0,
        targetWidthPx: Int = 520
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "pdf:${localPath ?: contentUri?.toString()}:$pageIndex:$targetWidthPx"
        bitmapCache.get(key)?.let { return@withContext it }

        renderMutex.withLock {
            bitmapCache.get(key)?.let { return@withLock it }
            val pfd = openParcelFileDescriptor(context, localPath, contentUri) ?: return@withLock null
            try {
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@withLock null
                    renderer.openPage(pageIndex).use { page ->
                        val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val width = targetWidthPx.coerceAtLeast(120)
                        val height = (width * aspect).toInt().coerceIn(120, 2200)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmapCache.put(key, bitmap)
                        bitmap
                    }
                }
            } catch (_: Exception) {
                null
            } finally {
                try {
                    pfd.close()
                } catch (_: Exception) {
                }
            }
        }
    }

    suspend fun getPdfPageCount(
        context: Context,
        localPath: String?,
        contentUri: Uri?
    ): Int = withContext(Dispatchers.IO) {
        val pfd = openParcelFileDescriptor(context, localPath, contentUri) ?: return@withContext 0
        try {
            PdfRenderer(pfd).use { it.pageCount }
        } catch (_: Exception) {
            0
        } finally {
            try {
                pfd.close()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun getImageDimensions(
        context: Context,
        localPath: String?,
        contentUri: Uri?
    ): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (localPath != null) {
                BitmapFactory.decodeFile(localPath, opts)
            } else if (contentUri != null) {
                context.contentResolver.openInputStream(contentUri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, opts)
                }
            }
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                opts.outWidth to opts.outHeight
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadOfficeThumbnailBitmap(
        context: Context,
        localPath: String?,
        contentUri: Uri?,
        targetWidthPx: Int = 360
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "office:${localPath ?: contentUri?.toString()}:$targetWidthPx"
        bitmapCache.get(key)?.let { return@withContext it }
        val bmp = OfficeAndCadParser.extractOfficeThumbnail(context, localPath, contentUri, targetWidthPx)
        if (bmp != null) bitmapCache.put(key, bmp)
        bmp
    }

    suspend fun loadDwgThumbnailBitmap(
        context: Context,
        localPath: String?,
        contentUri: Uri?,
        targetWidthPx: Int = 420
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "dwg:${localPath ?: contentUri?.toString()}:$targetWidthPx"
        bitmapCache.get(key)?.let { return@withContext it }
        val (bmp, _) = OfficeAndCadParser.extractDwgEmbeddedPreview(context, localPath, contentUri, targetWidthPx)
        if (bmp != null) bitmapCache.put(key, bmp)
        bmp
    }

    fun evictAll() {
        bitmapCache.evictAll()
    }

    private fun openParcelFileDescriptor(
        context: Context,
        localPath: String?,
        contentUri: Uri?
    ): ParcelFileDescriptor? {
        return try {
            when {
                localPath != null -> ParcelFileDescriptor.open(File(localPath), ParcelFileDescriptor.MODE_READ_ONLY)
                contentUri != null -> context.contentResolver.openFileDescriptor(contentUri, "r")
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}
