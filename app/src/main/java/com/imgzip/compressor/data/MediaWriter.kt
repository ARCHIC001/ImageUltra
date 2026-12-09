package com.imgzip.compressor.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * 压缩结果的落盘策略：
 *  - 覆盖原图：API 30+ 通过 MediaStore.createWriteRequest 系统授权后原位写入并更新元数据；
 *              API 29- 直接以写模式打开原 URI（需 WRITE_EXTERNAL_STORAGE）。
 *  - 保存副本：插入到与原图相同的 RELATIVE_PATH（相册），保留拍摄时间，名称加 _compressed 后缀。
 */
object MediaWriter {

    suspend fun writeOverwrite(ctx: Context, item: PhotoItem, result: CompressionEngine.CompressResult): Boolean {
        val resolver = ctx.contentResolver
        return try {
            if (Build.VERSION.SDK_INT >= 30) {
                resolver.openFileDescriptor(item.uri, "rw")?.use { pfd ->
                    writeFd(pfd, result.tempFile)
                } ?: return false
            } else {
                resolver.openOutputStream(item.uri, "w")?.use { out ->
                    result.tempFile.inputStream().use { it.copyTo(out) }
                } ?: return false
            }
            // 更新媒体库元数据（SIZE/WIDTH/HEIGHT/MIME），画廊即可无感刷新
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.SIZE, result.bytes)
                put(MediaStore.Images.Media.WIDTH, result.width)
                put(MediaStore.Images.Media.HEIGHT, result.height)
                if (result.format == android.graphics.Bitmap.CompressFormat.WEBP_LOSSY) {
                    put(MediaStore.Images.Media.MIME_TYPE, "image/webp")
                } else if (result.isUltraHdr) {
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                }
                // 不改写 DATE_TAKEN/DATE_ADDED/DATE_MODIFIED：时间戳保持与源文件一致
            }
            try {
                resolver.update(item.uri, values, null, null)
            } catch (_: Exception) {
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun writeCopy(ctx: Context, item: PhotoItem, result: CompressionEngine.CompressResult): Uri? {
        val resolver = ctx.contentResolver
        val ext = if (result.format == android.graphics.Bitmap.CompressFormat.WEBP_LOSSY) "webp" else "jpg"
        val base = item.name.substringBeforeLast('.').ifBlank { "IMG_${item.id}" }
        val suffix = if (result.isUltraHdr) "_compressed_hdr" else "_compressed"
        val newName = "${base}${suffix}.$ext"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, newName)
            put(MediaStore.Images.Media.MIME_TYPE,
                if (result.format == android.graphics.Bitmap.CompressFormat.WEBP_LOSSY) "image/webp" else "image/jpeg")
            put(MediaStore.Images.Media.WIDTH, result.width)
            put(MediaStore.Images.Media.HEIGHT, result.height)
            put(MediaStore.Images.Media.SIZE, result.bytes)
            put(MediaStore.Images.Media.DATE_TAKEN, item.dateTaken)
            // 时间戳忠实于源文件：DATE_ADDED/DATE_MODIFIED 一律沿用原图，
            // 避免 PS 导出等无 EXIF 的图压缩后被排到“现在”
            put(
                MediaStore.Images.Media.DATE_ADDED,
                item.dateAdded.takeIf { it > 0 } ?: (item.dateTaken / 1000L),
            )
            put(
                MediaStore.Images.Media.DATE_MODIFIED,
                item.dateModified.takeIf { it > 0 } ?: (item.dateAdded.takeIf { it > 0 } ?: (item.dateTaken / 1000L)),
            )
        }

        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.Images.Media.IS_PENDING, 1)
            values.put(MediaStore.Images.Media.RELATIVE_PATH, item.relativePath ?: "Pictures/IMGZIP/")
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            val written = try {
                resolver.openOutputStream(uri, "w")?.use { out ->
                    result.tempFile.inputStream().use { it.copyTo(out) }
                } != null
            } catch (_: Exception) {
                false
            }
            if (!written) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Exception) {
                }
                return null
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            try {
                resolver.update(uri, values, null, null)
            } catch (_: Exception) {
            }
            return uri
        } else {
            // API 26-28：直接写原相册目录（DATA 路径）
            val dir = item.dataPath?.substringBeforeLast('/') ?: return null
            values.put(MediaStore.Images.Media.DATA, "$dir/$newName")
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            val written = try {
                resolver.openOutputStream(uri, "w")?.use { out ->
                    result.tempFile.inputStream().use { it.copyTo(out) }
                } != null
            } catch (_: Exception) {
                false
            }
            if (!written) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Exception) {
                }
                return null
            }
            return uri
        }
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
    }
}
