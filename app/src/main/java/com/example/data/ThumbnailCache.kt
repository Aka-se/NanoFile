package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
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

    /**
     * Reliably decodes first frame of GIF, animated WebP, HEIC, AVIF, PNG, JPEG, BMP
     * using platform ImageDecoder (API 28+) with scaled BitmapFactory fallback.
     */
    suspend fun loadImageFrameBitmap(
        context: Context,
        localPath: String?,
        contentUri: Uri?,
        targetWidthPx: Int = 220
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "imgframe:${localPath ?: contentUri?.toString()}:$targetWidthPx"
        bitmapCache.get(key)?.let { return@withContext it }

        val decoded: Bitmap? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = when {
                    localPath != null -> {
                        val file = File(localPath)
                        if (!file.exists()) null else ImageDecoder.createSource(file)
                    }
                    contentUri != null -> ImageDecoder.createSource(context.contentResolver, contentUri)
                    else -> null
                }
                if (source != null) {
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val w = info.size.width.coerceAtLeast(1)
                        val h = info.size.height.coerceAtLeast(1)
                        val maxSide = targetWidthPx.coerceAtLeast(100)
                        if (w > maxSide || h > maxSide) {
                            val scale = maxSide.toFloat() / maxOf(w, h).toFloat()
                            decoder.setTargetSize(
                                (w * scale).toInt().coerceAtLeast(1),
                                (h * scale).toInt().coerceAtLeast(1)
                            )
                        }
                    }
                } else null
            } else {
                decodeScaledBitmapLegacy(context, localPath, contentUri, targetWidthPx)
            }
        } catch (_: Exception) {
            decodeScaledBitmapLegacy(context, localPath, contentUri, targetWidthPx)
        }

        if (decoded != null) {
            bitmapCache.put(key, decoded)
        }
        decoded
    }

    /**
     * Extracts a real cover frame from MP4/MOV/MKV/WEBM/AVI videos using MediaMetadataRetriever.
     */
    suspend fun loadVideoThumbnailBitmap(
        context: Context,
        localPath: String?,
        contentUri: Uri?,
        targetWidthPx: Int = 260
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "vid:${localPath ?: contentUri?.toString()}:$targetWidthPx"
        bitmapCache.get(key)?.let { return@withContext it }

        val retriever = MediaMetadataRetriever()
        val frame: Bitmap? = try {
            when {
                localPath != null -> {
                    val file = File(localPath)
                    if (!file.exists()) return@withContext null
                    retriever.setDataSource(localPath)
                }
                contentUri != null -> retriever.setDataSource(context, contentUri)
                else -> return@withContext null
            }
            val maxDim = targetWidthPx.coerceAtLeast(120)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxDim,
                    maxDim
                ) ?: retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxDim,
                    maxDim
                )
            } else {
                val raw = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
                raw?.let { scaleDownBitmap(it, maxDim) }
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        if (frame != null) {
            bitmapCache.put(key, frame)
        }
        frame
    }

    private fun decodeScaledBitmapLegacy(
        context: Context,
        localPath: String?,
        contentUri: Uri?,
        targetWidthPx: Int
    ): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (localPath != null) {
                BitmapFactory.decodeFile(localPath, bounds)
            } else if (contentUri != null) {
                context.contentResolver.openInputStream(contentUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            }
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxSide / sample > targetWidthPx * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            if (localPath != null) {
                BitmapFactory.decodeFile(localPath, opts)
            } else if (contentUri != null) {
                context.contentResolver.openInputStream(contentUri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleDownBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxDim && h <= maxDim) return src
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        val scaled = Bitmap.createScaledBitmap(
            src,
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
            true
        )
        if (scaled != src) src.recycle()
        return scaled
    }

    suspend fun loadZipEntryBitmap(
        context: Context,
        localPath: String?,
        contentUri: Uri?,
        entryPath: String,
        targetWidthPx: Int = 960
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "zipimg:${localPath ?: contentUri?.toString()}:$entryPath:$targetWidthPx"
        bitmapCache.get(key)?.let { return@withContext it }
        val bmp = OfficeAndCadParser.loadZipEntryBitmap(context, localPath, contentUri, entryPath, targetWidthPx)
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
