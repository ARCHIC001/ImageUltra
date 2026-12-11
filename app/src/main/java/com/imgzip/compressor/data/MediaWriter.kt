package com.imgzip.compressor.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import com.imgzip.compressor.data.hdr.UltraHdrWriter
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * 压缩结果的落盘策略（含三层时间无痕对齐）：
 *  - 覆盖原图：API 30+ 通过 MediaStore.createWriteRequest 系统授权后原位写入；
 *              API 29- 直接以写模式打开原 URI（需 WRITE_EXTERNAL_STORAGE）。
 *  - 保存副本：插入到与原图相同的 RELATIVE_PATH（相册），名称加 _compressed(_hdr) 后缀。
 *  - 写完关闭流后，强制对齐物理文件 mtime/atime，触发 MediaScannerConnection.scanFile 刷新索引，
 *    并同步 MediaStore DATE_TAKEN / DATE_MODIFIED / DATE_ADDED。
 */
object MediaWriter {

    suspend fun writeOverwrite(
        ctx: Context,
        item: PhotoItem,
        result: CompressionEngine.CompressResult,
    ): Boolean {
        val resolver = ctx.contentResolver
        val baseMillis = resolveBaseMillis(item, result)
        val baseSec = (baseMillis / 1000L).coerceAtLeast(0L)
        val mimeType = mimeTypeFor(result)

        return try {
            if (Build.VERSION.SDK_INT >= 30) {
                resolver.openFileDescriptor(item.uri, "rw")?.use { pfd ->
                    writeFd(pfd, result.tempFile)
                } ?: return false
            } else {
                resolver.openOutputStream(item.uri, "w")?.use { out ->
                    result.tempFile.inputStream().use { it.copyTo(out) }
                    out.flush()
                } ?: return false
            }

            // 文件流已关闭：更新物理文件 mtime/atime，再刷新媒体库并同步 MediaStore 时间索引
            val physicalPath = TimePreserve.queryMediaFilePath(ctx, item.uri) ?: item.dataPath
            TimePreserve.applyFileTimestamps(physicalPath, baseMillis)
            TimePreserve.scanFileAndAwait(ctx, physicalPath, mimeType)

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.SIZE, result.bytes)
                put(MediaStore.Images.Media.WIDTH, result.width)
                put(MediaStore.Images.Media.HEIGHT, result.height)
                if (result.format == Bitmap.CompressFormat.WEBP_LOSSY || result.isUltraHdr) {
                    put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                }
                if (baseMillis > 0L) {
                    put(MediaStore.Images.Media.DATE_TAKEN, baseMillis)
                    put(MediaStore.Images.Media.DATE_MODIFIED, baseSec)
                }
            }
            runCatching { resolver.update(item.uri, values, null, null) }
            if (baseSec > 0L) {
                syncDateAddedSafely(ctx, item.uri, baseSec)
            }
            // 二次兜底：防止 MediaProvider update 重写物理 mtime
            TimePreserve.applyFileTimestamps(physicalPath, baseMillis)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun writeCopy(
        ctx: Context,
        item: PhotoItem,
        result: CompressionEngine.CompressResult,
    ): Uri? {
        val resolver = ctx.contentResolver
        val ext = if (result.format == Bitmap.CompressFormat.WEBP_LOSSY) "webp" else "jpg"
        val mimeType = mimeTypeFor(result)
        val base = item.name.substringBeforeLast('.').ifBlank { "IMG_${item.id}" }
        val suffix = if (result.isUltraHdr) "_compressed_hdr" else "_compressed"
        val newName = "${base}${suffix}.$ext"

        val baseMillis = resolveBaseMillis(item, result)
        val baseSec = (baseMillis / 1000L).coerceAtLeast(0L)

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, newName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.WIDTH, result.width)
            put(MediaStore.Images.Media.HEIGHT, result.height)
            put(MediaStore.Images.Media.SIZE, result.bytes)
            if (baseMillis > 0L) {
                put(MediaStore.Images.Media.DATE_TAKEN, baseMillis)
                put(MediaStore.Images.Media.DATE_ADDED, baseSec)
                put(MediaStore.Images.Media.DATE_MODIFIED, baseSec)
            }
        }

        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.Images.Media.IS_PENDING, 1)
            values.put(MediaStore.Images.Media.RELATIVE_PATH, item.relativePath ?: "Pictures/IMGZIP/")
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            val written = try {
                resolver.openOutputStream(uri, "w")?.use { out ->
                    result.tempFile.inputStream().use { it.copyTo(out) }
                    out.flush()
                    true
                } ?: false
            } catch (_: Exception) {
                false
            }
            if (!written) {
                runCatching { resolver.delete(uri, null, null) }
                return null
            }

            // 解除 IS_PENDING 并同时带上目标时间戳
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            if (baseMillis > 0L) {
                values.put(MediaStore.Images.Media.DATE_TAKEN, baseMillis)
                values.put(MediaStore.Images.Media.DATE_MODIFIED, baseSec)
            }
            runCatching { resolver.update(uri, values, null, null) }

            // 对齐磁盘物理 mtime/atime -> 触发 MediaScannerConnection 刷新 -> 再次同步 MediaStore 索引
            val physicalPath = TimePreserve.queryMediaFilePath(ctx, uri)
            TimePreserve.applyFileTimestamps(physicalPath, baseMillis)
            TimePreserve.scanFileAndAwait(ctx, physicalPath, mimeType)
            syncMediaStoreTimestamps(ctx, uri, baseMillis, baseSec)
            TimePreserve.applyFileTimestamps(physicalPath, baseMillis)
            return uri
        } else {
            // API 26-28：直接写原相册目录（DATA 路径）
            val dir = item.dataPath?.substringBeforeLast('/') ?: return null
            val targetPath = "$dir/$newName"
            @Suppress("DEPRECATION")
            values.put(MediaStore.Images.Media.DATA, targetPath)
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            val written = try {
                resolver.openOutputStream(uri, "w")?.use { out ->
                    result.tempFile.inputStream().use { it.copyTo(out) }
                    out.flush()
                    true
                } ?: false
            } catch (_: Exception) {
                false
            }
            if (!written) {
                runCatching { resolver.delete(uri, null, null) }
                return null
            }
            TimePreserve.applyFileTimestamps(targetPath, baseMillis)
            TimePreserve.scanFileAndAwait(ctx, targetPath, mimeType)
            syncMediaStoreTimestamps(ctx, uri, baseMillis, baseSec)
            TimePreserve.applyFileTimestamps(targetPath, baseMillis)
            return uri
        }
    }

    /**
     * 批量时间还原（三层对齐）：
     * 1) 若 EXIF 存在缺失或 ModifyDate/DateTime 被改写、或缺少 OffsetTime，无损写回最原始 EXIF 时间（Ultra HDR 自动走 MPF 安全补丁）
     * 2) 写完闭流后强制对齐物理文件 mtime/atime
     * 3) 主动触发 MediaScannerConnection.scanFile 并同步 MediaStore DATE_TAKEN / DATE_MODIFIED / DATE_ADDED
     */
    suspend fun restoreTimestamps(ctx: Context, audit: TimeAuditItem): Boolean {
        val photo = audit.photo
        val resolver = ctx.contentResolver
        val baseMillis = audit.targetMillis
        val baseSec = (baseMillis / 1000L).coerceAtLeast(0L)
        if (baseMillis <= 0L) return false

        return try {
            val writableExt = when {
                photo.mimeType.equals("image/jpeg", ignoreCase = true) ||
                    photo.mimeType.equals("image/jpg", ignoreCase = true) -> ".jpg"
                photo.mimeType.equals("image/webp", ignoreCase = true) -> ".webp"
                photo.mimeType.equals("image/png", ignoreCase = true) -> ".png"
                else -> null
            }
            if (audit.needsExifFix && writableExt != null) {
                val tmp = File.createTempFile("restore_exif_", writableExt, ctx.cacheDir)
                try {
                    val copied = resolver.openInputStream(photo.uri)?.use { input ->
                        FileOutputStream(tmp).use { output ->
                            input.copyTo(output)
                            output.flush()
                        }
                        true
                    } ?: false
                    if (copied) {
                        val writeExifBlock: (File) -> Unit = { targetFile ->
                            val exif = ExifInterface(targetFile.absolutePath)
                            exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, audit.targetExifDateTime)
                            exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, audit.targetExifDateTime)
                            // 彻底消除其他修改时间：ModifyDate/DateTime 统一对齐到最原始 EXIF 时间
                            exif.setAttribute(ExifInterface.TAG_DATETIME, audit.targetExifDateTime)
                            exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, audit.targetOffset)
                            exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, audit.targetOffset)
                            exif.setAttribute(ExifInterface.TAG_OFFSET_TIME, audit.targetOffset)
                            val sub = audit.targetSubSec?.takeIf { it.isNotBlank() }
                            if (sub != null) {
                                exif.setAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, sub)
                                exif.setAttribute(ExifInterface.TAG_SUBSEC_TIME_DIGITIZED, sub)
                                exif.setAttribute(ExifInterface.TAG_SUBSEC_TIME, sub)
                            }
                            exif.saveAttributes()
                        }

                        val exifSaved = runCatching {
                            if (writableExt == ".jpg") {
                                UltraHdrWriter.patchExifPreservingGainmap(tmp, writeExifBlock)
                            } else {
                                writeExifBlock(tmp)
                            }
                            true
                        }.getOrDefault(false)

                        if (exifSaved) {
                            val wroteBack = if (Build.VERSION.SDK_INT >= 30) {
                                resolver.openFileDescriptor(photo.uri, "rw")?.use { pfd ->
                                    writeFd(pfd, tmp)
                                    true
                                } ?: false
                            } else {
                                resolver.openOutputStream(photo.uri, "w")?.use { out ->
                                    tmp.inputStream().use { it.copyTo(out) }
                                    out.flush()
                                    true
                                } ?: false
                            }
                            if (!wroteBack) return false
                        }
                    }
                } finally {
                    tmp.delete()
                }
            }

            val physicalPath = TimePreserve.queryMediaFilePath(ctx, photo.uri) ?: photo.dataPath
            TimePreserve.applyFileTimestamps(physicalPath, baseMillis)
            TimePreserve.scanFileAndAwait(ctx, physicalPath, photo.mimeType)
            syncMediaStoreTimestamps(ctx, photo.uri, baseMillis, baseSec)
            TimePreserve.applyFileTimestamps(physicalPath, baseMillis)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveBaseMillis(item: PhotoItem, result: CompressionEngine.CompressResult): Long =
        when {
            result.baseTimeMillis > 0L -> result.baseTimeMillis
            item.dateTaken > 0L -> item.dateTaken
            item.dateModified > 0L -> item.dateModified * 1000L
            item.dateAdded > 0L -> item.dateAdded * 1000L
            else -> System.currentTimeMillis()
        }

    private fun mimeTypeFor(result: CompressionEngine.CompressResult): String =
        if (result.format == Bitmap.CompressFormat.WEBP_LOSSY) "image/webp" else "image/jpeg"

    private fun syncMediaStoreTimestamps(ctx: Context, uri: Uri, baseMillis: Long, baseSec: Long) {
        if (baseMillis <= 0L) return
        val resolver = ctx.contentResolver
        val tv = ContentValues().apply {
            put(MediaStore.Images.Media.DATE_TAKEN, baseMillis)
            put(MediaStore.Images.Media.DATE_MODIFIED, baseSec)
        }
        runCatching { resolver.update(uri, tv, null, null) }
        syncDateAddedSafely(ctx, uri, baseSec)
    }

    private fun syncDateAddedSafely(ctx: Context, uri: Uri, baseSec: Long) {
        if (baseSec <= 0L) return
        val av = ContentValues().apply {
            put(MediaStore.Images.Media.DATE_ADDED, baseSec)
        }
        runCatching { ctx.contentResolver.update(uri, av, null, null) }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun writeFd(pfd: ParcelFileDescriptor, file: File) {
        val fos = FileOutputStream(pfd.fileDescriptor)
        val channel = fos.channel
        channel.truncate(0) // 新文件通常比原文件小，必须截断尾部
        val buf = ByteBuffer.allocate(1 shl 16)
        file.inputStream().use { input ->
            val bytes = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(bytes)
                if (n < 0) break
                buf.clear()
                buf.put(bytes, 0, n)
                buf.flip()
                while (buf.hasRemaining()) channel.write(buf)
            }
        }
        fos.flush()
        runCatching { channel.force(true) }
    }
}
