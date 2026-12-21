package com.example.data

import android.content.Context
import com.example.model.TrashItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 7-day soft-delete recycle bin for local workspace & internal storage files.
 * Files moved to trash are stored inside the app's private external files directory (or internal fallback)
 * alongside a JSON manifest, and automatically purged once older than 7 days.
 */
class TrashManager(private val context: Context) {

    private val retentionMs = 7L * 24L * 60L * 60L * 1000L

    private val trashRoot: File
        get() {
            val base = context.getExternalFilesDir(null) ?: context.filesDir
            return File(base, ".folio_trash").apply { mkdirs() }
        }

    private val manifestFile: File
        get() = File(trashRoot, "trash_manifest.json")

    private fun computeSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        file.walkTopDown().maxDepth(6).forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }

    private fun readManifestSync(): MutableList<TrashItem> {
        val file = manifestFile
        if (!file.exists()) return mutableListOf()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val out = mutableListOf<TrashItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val trashedPath = obj.optString("trashedPath")
                if (trashedPath.isBlank() || !File(trashedPath).exists()) continue
                out.add(
                    TrashItem(
                        id = obj.optString("id"),
                        originalPath = obj.optString("originalPath"),
                        originalName = obj.optString("originalName"),
                        isDirectory = obj.optBoolean("isDirectory", false),
                        sizeBytes = obj.optLong("sizeBytes", 0L),
                        deletedAtMs = obj.optLong("deletedAtMs", 0L),
                        trashedPath = trashedPath
                    )
                )
            }
            out
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    private fun writeManifestSync(items: List<TrashItem>) {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("originalPath", item.originalPath)
                    put("originalName", item.originalName)
                    put("isDirectory", item.isDirectory)
                    put("sizeBytes", item.sizeBytes)
                    put("deletedAtMs", item.deletedAtMs)
                    put("trashedPath", item.trashedPath)
                }
            )
        }
        manifestFile.writeText(arr.toString(), Charsets.UTF_8)
    }

    suspend fun purgeExpired(): Int = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val items = readManifestSync()
        val kept = mutableListOf<TrashItem>()
        var purged = 0
        for (item in items) {
            if (now - item.deletedAtMs > retentionMs) {
                File(item.trashedPath).deleteRecursively()
                purged++
            } else {
                kept.add(item)
            }
        }
        if (purged > 0) writeManifestSync(kept)
        purged
    }

    suspend fun listTrashItems(): List<TrashItem> = withContext(Dispatchers.IO) {
        purgeExpired()
        readManifestSync().sortedByDescending { it.deletedAtMs }
    }

    suspend fun moveToTrash(sourceFile: File): Result<TrashItem> = withContext(Dispatchers.IO) {
        try {
            if (!sourceFile.exists()) return@withContext Result.failure(IllegalStateException("文件不存在"))
            val id = UUID.randomUUID().toString().take(12)
            val isDir = sourceFile.isDirectory
            val sizeBytes = computeSize(sourceFile)
            val dest = File(trashRoot, "${id}_${sourceFile.name}")

            val moved = sourceFile.renameTo(dest)
            if (!moved) {
                if (isDir) {
                    sourceFile.copyRecursively(dest, overwrite = true)
                    if (!sourceFile.deleteRecursively()) {
                        dest.deleteRecursively()
                        return@withContext Result.failure(IllegalStateException("无法移入回收站"))
                    }
                } else {
                    sourceFile.copyTo(dest, overwrite = true)
                    if (!sourceFile.delete()) {
                        dest.delete()
                        return@withContext Result.failure(IllegalStateException("无法移入回收站"))
                    }
                }
            }

            val item = TrashItem(
                id = id,
                originalPath = sourceFile.absolutePath,
                originalName = sourceFile.name,
                isDirectory = isDir,
                sizeBytes = sizeBytes,
                deletedAtMs = System.currentTimeMillis(),
                trashedPath = dest.absolutePath
            )
            val current = readManifestSync()
            current.add(0, item)
            writeManifestSync(current)
            Result.success(item)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun restoreItem(itemId: String): Result<File> = withContext(Dispatchers.IO) {
        try {
            val current = readManifestSync()
            val target = current.firstOrNull { it.id == itemId }
                ?: return@withContext Result.failure(IllegalStateException("回收站中未找到该项"))
            val trashedFile = File(target.trashedPath)
            if (!trashedFile.exists()) {
                current.removeAll { it.id == itemId }
                writeManifestSync(current)
                return@withContext Result.failure(IllegalStateException("回收站文件已不存在"))
            }

            val origFile = File(target.originalPath)
            val parent = origFile.parentFile?.apply { mkdirs() }
                ?: return@withContext Result.failure(IllegalStateException("原目录不可访问"))

            var restoreDest = origFile
            if (restoreDest.exists()) {
                val name = target.originalName
                val stem = if (target.isDirectory || !name.contains('.')) name else name.substringBeforeLast('.')
                val ext = if (target.isDirectory || !name.contains('.')) "" else ".${name.substringAfterLast('.')}"
                var idx = 1
                while (restoreDest.exists()) {
                    restoreDest = File(parent, "${stem}_还原$idx$ext")
                    idx++
                }
            }

            val moved = trashedFile.renameTo(restoreDest)
            if (!moved) {
                if (target.isDirectory) {
                    trashedFile.copyRecursively(restoreDest, overwrite = false)
                    trashedFile.deleteRecursively()
                } else {
                    trashedFile.copyTo(restoreDest, overwrite = false)
                    trashedFile.delete()
                }
            }

            current.removeAll { it.id == itemId }
            writeManifestSync(current)
            Result.success(restoreDest)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deletePermanently(itemId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val current = readManifestSync()
            val target = current.firstOrNull { it.id == itemId }
            if (target != null) {
                File(target.trashedPath).deleteRecursively()
                current.removeAll { it.id == itemId }
                writeManifestSync(current)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun emptyTrash(): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val current = readManifestSync()
            var deleted = 0
            for (item in current) {
                if (File(item.trashedPath).deleteRecursively()) deleted++
            }
            writeManifestSync(emptyList())
            Result.success(deleted)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
