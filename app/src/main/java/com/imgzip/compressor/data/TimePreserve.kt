package com.imgzip.compressor.data

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.system.Os
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.FileTime
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume

/**
 * 三层时间同步工具（实现导出图片在时间维度上“完全无痕”）：
 * 1) 解析原图唯一时间基准（优先级：EXIF DateTimeOriginal > 原文件物理 mtime > 原文件 ctime > MediaStore 兜底）
 * 2) 格式化/校验 EXIF 时间与时区偏移标签（禁止 DateTime/ModifyDate 被改写为当前系统时间）
 * 3) 对齐输出文件磁盘物理 mtime/atime，并触发 MediaScannerConnection 刷新系统媒体库索引
 */
object TimePreserve {

    private val EXIF_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    private val EXIF_FORMATTER_DASH: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private val OFFSET_REGEX = Regex("""^[+-]\d{2}:\d{2}$""")

    data class TimeMeta(
        val baseMillis: Long,
        val hasExifOriginal: Boolean,
        val exifOriginalRaw: String?,
        val exifDigitizedRaw: String?,
        val exifDateTimeRaw: String?,
        val offsetOriginal: String?,
        val offsetDigitized: String?,
        val offsetDateTime: String?,
        val subSecOriginal: String?,
    )

    /**
     * 按优先级提取原图时间基准：
     * EXIF DateTimeOriginal > 原文件物理 mtime > 原文件 ctime > MediaStore DATE_MODIFIED > DATE_TAKEN > DATE_ADDED。
     */
    fun resolveSourceTime(
        ctx: Context,
        uri: Uri,
        fallbackDateTaken: Long = 0L,
        fallbackModifiedSec: Long = 0L,
        fallbackAddedSec: Long = 0L,
    ): TimeMeta {
        var exifOrigRaw: String? = null
        var exifDigRaw: String? = null
        var exifDtRaw: String? = null
        var offOrig: String? = null
        var offDig: String? = null
        var offDt: String? = null
        var subSecOrig: String? = null
        var statMtimeMillis = 0L
        var statCtimeMillis = 0L

        if (uri.scheme == "file" && uri.path != null) {
            val f = File(uri.path!!)
            runCatching {
                val exif = ExifInterface(f.absolutePath)
                exifOrigRaw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.trim()?.takeIf { it.isNotEmpty() }
                exifDigRaw = exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)?.trim()?.takeIf { it.isNotEmpty() }
                exifDtRaw = exif.getAttribute(ExifInterface.TAG_DATETIME)?.trim()?.takeIf { it.isNotEmpty() }
                offOrig = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)?.trim()?.takeIf { it.isNotEmpty() }
                offDig = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED)?.trim()?.takeIf { it.isNotEmpty() }
                offDt = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME)?.trim()?.takeIf { it.isNotEmpty() }
                subSecOrig = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL)?.trim()?.takeIf { it.isNotEmpty() }
            }
            runCatching {
                val st = Os.stat(f.absolutePath)
                statMtimeMillis = if (Build.VERSION.SDK_INT >= 27) {
                    st.st_mtim.tv_sec * 1000L + st.st_mtim.tv_nsec / 1_000_000L
                } else {
                    st.st_mtime * 1000L
                }
                statCtimeMillis = if (Build.VERSION.SDK_INT >= 27) {
                    st.st_ctim.tv_sec * 1000L + st.st_ctim.tv_nsec / 1_000_000L
                } else {
                    st.st_ctime * 1000L
                }
            }
            if (statMtimeMillis <= 0L) {
                statMtimeMillis = f.lastModified()
            }
        } else {
            runCatching {
                ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    runCatching {
                        val exif = ExifInterface(pfd.fileDescriptor)
                        exifOrigRaw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.trim()?.takeIf { it.isNotEmpty() }
                        exifDigRaw = exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)?.trim()?.takeIf { it.isNotEmpty() }
                        exifDtRaw = exif.getAttribute(ExifInterface.TAG_DATETIME)?.trim()?.takeIf { it.isNotEmpty() }
                        offOrig = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)?.trim()?.takeIf { it.isNotEmpty() }
                        offDig = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED)?.trim()?.takeIf { it.isNotEmpty() }
                        offDt = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME)?.trim()?.takeIf { it.isNotEmpty() }
                        subSecOrig = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL)?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    runCatching {
                        val st = Os.fstat(pfd.fileDescriptor)
                        statMtimeMillis = if (Build.VERSION.SDK_INT >= 27) {
                            st.st_mtim.tv_sec * 1000L + st.st_mtim.tv_nsec / 1_000_000L
                        } else {
                            st.st_mtime * 1000L
                        }
                        statCtimeMillis = if (Build.VERSION.SDK_INT >= 27) {
                            st.st_ctim.tv_sec * 1000L + st.st_ctim.tv_nsec / 1_000_000L
                        } else {
                            st.st_ctime * 1000L
                        }
                    }
                }
            }
        }

        // 若 fstat 受限未能读取有效 mtime，尝试从 MediaStore DATA 路径补充
        if (statMtimeMillis <= 0L && uri.scheme == "content") {
            val path = queryMediaFilePath(ctx, uri)
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.exists()) statMtimeMillis = f.lastModified()
            }
        }

        val exifOrigMillis = exifOrigRaw?.let {
            parseExifTimestampMillis(it, offOrig ?: offDig ?: offDt, subSecOrig)
        }
        val mediaModMillis = if (fallbackModifiedSec > 0L) fallbackModifiedSec * 1000L else 0L
        val mediaAddedMillis = if (fallbackAddedSec > 0L) fallbackAddedSec * 1000L else 0L

        val baseMillis = when {
            exifOrigMillis != null && exifOrigMillis > 0L -> exifOrigMillis
            statMtimeMillis > 0L -> statMtimeMillis
            mediaModMillis > 0L -> mediaModMillis
            statCtimeMillis > 0L -> statCtimeMillis
            fallbackDateTaken > 0L -> fallbackDateTaken
            mediaAddedMillis > 0L -> mediaAddedMillis
            else -> System.currentTimeMillis()
        }

        return TimeMeta(
            baseMillis = baseMillis,
            hasExifOriginal = exifOrigRaw != null,
            exifOriginalRaw = exifOrigRaw,
            exifDigitizedRaw = exifDigRaw,
            exifDateTimeRaw = exifDtRaw,
            offsetOriginal = offOrig,
            offsetDigitized = offDig,
            offsetDateTime = offDt,
            subSecOriginal = subSecOrig,
        )
    }

    /** 解析 EXIF 日期时间字符串（如 "2024:05:01 14:22:08"）与可选时区偏移（如 "+08:00"）为毫秒 */
    fun parseExifTimestampMillis(
        dateTimeStr: String,
        offsetStr: String? = null,
        subSecStr: String? = null,
    ): Long? {
        val trimmed = dateTimeStr.trim()
        if (trimmed.isEmpty()) return null
        val local = runCatching {
            LocalDateTime.parse(trimmed, EXIF_FORMATTER)
        }.recoverCatching {
            LocalDateTime.parse(trimmed, EXIF_FORMATTER_DASH)
        }.getOrNull() ?: return null

        val zone = parseZoneOrDefault(offsetStr)
        var millis = local.atZone(zone).toInstant().toEpochMilli()
        val subDigits = subSecStr?.trim()?.takeWhile { it.isDigit() }?.take(3)
        if (!subDigits.isNullOrEmpty()) {
            val padded = subDigits.padEnd(3, '0').toLongOrNull() ?: 0L
            millis += padded
        }
        return millis
    }

    private fun parseZoneOrDefault(offsetStr: String?): ZoneId {
        val raw = offsetStr?.trim().orEmpty()
        if (raw.equals("Z", ignoreCase = true)) return ZoneOffset.UTC
        if (OFFSET_REGEX.matches(raw)) {
            return runCatching { ZoneOffset.of(raw) }.getOrDefault(ZoneId.systemDefault())
        }
        return ZoneId.systemDefault()
    }

    fun formatExifDateTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        EXIF_FORMATTER.withZone(zone).format(Instant.ofEpochMilli(millis))

    fun formatExifOffset(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val id = zone.rules.getOffset(Instant.ofEpochMilli(millis)).id
        return if (id == "Z") "+00:00" else id
    }

    /**
     * 强制将目标文件磁盘物理时间戳（mtime 与 atime）对齐到 [millis]。
     * 必须在文件流关闭（Close/Flush）之后调用。
     */
    fun applyFileTimestamps(path: String?, millis: Long): Boolean {
        if (path.isNullOrBlank() || millis <= 0L) return false
        val file = File(path)
        if (!file.exists()) return false
        val nioOk = runCatching {
            val nioPath = Paths.get(path)
            val view = Files.getFileAttributeView(nioPath, BasicFileAttributeView::class.java)
            if (view != null) {
                val ft = FileTime.fromMillis(millis)
                view.setTimes(ft, ft, null)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        val ioOk = runCatching { file.setLastModified(millis) }.getOrDefault(false)
        return nioOk || ioOk
    }

    /** 从 MediaStore 查询物理文件路径（供 mtime 对齐与 MediaScanner 刷新使用） */
    @Suppress("DEPRECATION")
    fun queryMediaFilePath(ctx: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.path
        return runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media.DATA),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(MediaStore.Images.Media.DATA)
                    if (idx >= 0) c.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }

    /** 主动触发系统媒体库扫描刷新，防止第三方 App 读取到缓存的入库时间 */
    suspend fun scanFileAndAwait(ctx: Context, path: String?, mimeType: String?) {
        if (path.isNullOrBlank()) return
        withTimeoutOrNull(3000L) {
            suspendCancellableCoroutine<Unit> { cont ->
                MediaScannerConnection.scanFile(
                    ctx.applicationContext,
                    arrayOf(path),
                    mimeType?.let { arrayOf(it) },
                ) { _, _ ->
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }
}
