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

    fun normalizeExifOffset(rawOffset: String?, millis: Long): String {
        val trimmed = rawOffset?.trim().orEmpty()
        return when {
            trimmed.equals("Z", ignoreCase = true) -> "+00:00"
            OFFSET_REGEX.matches(trimmed) -> trimmed
            else -> formatExifOffset(millis)
        }
    }

    private fun readExifAndStat(
        ctx: Context,
        uri: Uri,
        fallbackPath: String?,
    ): Pair<ExifSnapshot, Long> {
        var exifOrigRaw: String? = null
        var exifDigRaw: String? = null
        var exifDtRaw: String? = null
        var offOrig: String? = null
        var offDig: String? = null
        var offDt: String? = null
        var subOrig: String? = null
        var subDig: String? = null
        var subDt: String? = null
        var diskMtimeMillis = 0L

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
                subOrig = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL)?.trim()?.takeIf { it.isNotEmpty() }
                subDig = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_DIGITIZED)?.trim()?.takeIf { it.isNotEmpty() }
                subDt = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME)?.trim()?.takeIf { it.isNotEmpty() }
            }
            diskMtimeMillis = readPathMtimeMillis(f.absolutePath)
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
                        subOrig = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL)?.trim()?.takeIf { it.isNotEmpty() }
                        subDig = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_DIGITIZED)?.trim()?.takeIf { it.isNotEmpty() }
                        subDt = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME)?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    runCatching {
                        val st = Os.fstat(pfd.fileDescriptor)
                        diskMtimeMillis = if (Build.VERSION.SDK_INT >= 27) {
                            st.st_mtim.tv_sec * 1000L + st.st_mtim.tv_nsec / 1_000_000L
                        } else {
                            st.st_mtime * 1000L
                        }
                    }
                }
            }
            if (diskMtimeMillis <= 0L) {
                val path = fallbackPath ?: queryMediaFilePath(ctx, uri)
                if (!path.isNullOrBlank()) diskMtimeMillis = readPathMtimeMillis(path)
            }
        }
        return ExifSnapshot(
            origRaw = exifOrigRaw,
            digRaw = exifDigRaw,
            dtRaw = exifDtRaw,
            offOrig = offOrig,
            offDig = offDig,
            offDt = offDt,
            subOrig = subOrig,
            subDig = subDig,
            subDt = subDt,
        ) to diskMtimeMillis
    }

    private fun readPathMtimeMillis(path: String): Long {
        val stMillis = runCatching {
            val st = Os.stat(path)
            if (Build.VERSION.SDK_INT >= 27) {
                st.st_mtim.tv_sec * 1000L + st.st_mtim.tv_nsec / 1_000_000L
            } else {
                st.st_mtime * 1000L
            }
        }.getOrDefault(0L)
        return if (stMillis > 0L) stMillis else File(path).lastModified()
    }

    private data class ExifSnapshot(
        val origRaw: String?,
        val digRaw: String?,
        val dtRaw: String?,
        val offOrig: String?,
        val offDig: String?,
        val offDt: String?,
        val subOrig: String?,
        val subDig: String?,
        val subDt: String?,
    )

    /**
     * 查询 MediaStore 原始 DATE_TAKEN / DATE_MODIFIED 列值（不做任何兜底转换，供精准比对异常）。
     */
    fun queryRawMediaStoreTimes(ctx: Context, uri: Uri): Pair<Long, Long>? {
        if (uri.scheme != "content") return null
        return runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_MODIFIED),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) c.getLong(0) to c.getLong(1) else null
            }
        }.getOrNull()
    }

    /** 三层时间一致性容差（60 秒）：过滤相机 HDR+/夜景合成导致的正常落盘延迟，避免误判正常照片 */
    const val TIME_TOLERANCE_MS: Long = 60_000L
    const val TIME_TOLERANCE_SEC: Long = 60L

    /** 仅 JPEG / WebP / PNG 支持通过 ExifInterface 安全回写 EXIF，避免 HEIC/DNG 等格式产生无法修复的假阳性 */
    fun canWriteExif(mimeType: String): Boolean =
        mimeType.equals("image/jpeg", ignoreCase = true) ||
            mimeType.equals("image/jpg", ignoreCase = true) ||
            mimeType.equals("image/webp", ignoreCase = true) ||
            mimeType.equals("image/png", ignoreCase = true)

    private fun isExifDateMismatched(
        rawTag: String?,
        tagOffset: String?,
        targetMillis: Long,
        fallbackOffset: String,
    ): Boolean {
        val trimmed = rawTag?.trim()
        if (trimmed.isNullOrEmpty()) return false
        val parsed = parseExifTimestampMillis(trimmed, tagOffset ?: fallbackOffset) ?: return true
        return kotlin.math.abs(parsed - targetMillis) > TIME_TOLERANCE_MS
    }

    private fun isExplicitOffsetMismatched(rawOffset: String?, resolvedOffset: String): Boolean {
        val trimmed = rawOffset?.trim()
        if (trimmed.isNullOrEmpty()) return false
        val normalized = if (trimmed.equals("Z", ignoreCase = true)) "+00:00" else trimmed
        return normalized != resolvedOffset
    }

    /**
     * 检测单张照片的三层时间一致性，返回包含修复方案的 [TimeAuditItem]。
     * 若照片及同目录原图均无可用原始 EXIF 拍摄时间，返回 null（不凭空篡改时间戳）。
     */
    fun inspectTimeState(
        ctx: Context,
        photo: PhotoItem,
        siblingOriginal: PhotoItem? = null,
    ): TimeAuditItem? {
        val (snap, diskMtimeMillis) = readExifAndStat(ctx, photo.uri, photo.dataPath)

        // 按“最原始拍摄时间”优先级提取权威基准时间
        var targetMillis: Long? = null
        var targetExifStr: String? = null
        var targetOffset: String? = null
        var targetSubSec: String? = snap.subOrig ?: snap.subDig
        var fromSibling = false

        val origParsed = snap.origRaw?.let {
            parseExifTimestampMillis(it, snap.offOrig ?: snap.offDig ?: snap.offDt, snap.subOrig)
        }
        val digParsed = snap.digRaw?.let {
            parseExifTimestampMillis(it, snap.offDig ?: snap.offDt, snap.subDig)
        }

        when {
            origParsed != null && origParsed > 0L -> {
                targetMillis = origParsed
                val off = normalizeExifOffset(snap.offOrig ?: snap.offDig ?: snap.offDt, origParsed)
                targetOffset = off
                targetExifStr = formatExifDateTime(origParsed, ZoneOffset.of(off))
            }
            digParsed != null && digParsed > 0L -> {
                targetMillis = digParsed
                val off = normalizeExifOffset(snap.offDig ?: snap.offDt, digParsed)
                targetOffset = off
                targetExifStr = formatExifDateTime(digParsed, ZoneOffset.of(off))
            }
            siblingOriginal != null -> {
                val sibMeta = resolveSourceTime(
                    ctx = ctx,
                    uri = siblingOriginal.uri,
                    fallbackDateTaken = siblingOriginal.dateTaken,
                    fallbackModifiedSec = siblingOriginal.dateModified,
                    fallbackAddedSec = siblingOriginal.dateAdded,
                )
                if (sibMeta.hasExifOriginal || sibMeta.baseMillis > 0L) {
                    fromSibling = true
                    targetMillis = sibMeta.baseMillis
                    val off = normalizeExifOffset(
                        sibMeta.offsetOriginal ?: sibMeta.offsetDigitized ?: sibMeta.offsetDateTime,
                        sibMeta.baseMillis,
                    )
                    targetOffset = off
                    targetExifStr = formatExifDateTime(sibMeta.baseMillis, ZoneOffset.of(off))
                    targetSubSec = sibMeta.subSecOriginal
                }
            }
        }

        val resolvedMillis = targetMillis ?: return null
        val resolvedExifStr = targetExifStr ?: return null
        val resolvedOffset = targetOffset ?: formatExifOffset(resolvedMillis)
        val resolvedSec = resolvedMillis / 1000L

        // 仅在格式可写且存在实质 EXIF 时间冲突/缺失拍摄时间时标记异常；
        // 不再因相机未写入可选 OffsetTime* / SubSecTime* / ModifyDate 而误杀正常原图
        val needsExifFix = canWriteExif(photo.mimeType) && (
            snap.origRaw.isNullOrBlank() ||
                isExifDateMismatched(snap.dtRaw, snap.offDt, resolvedMillis, resolvedOffset) ||
                isExifDateMismatched(snap.digRaw, snap.offDig, resolvedMillis, resolvedOffset) ||
                isExplicitOffsetMismatched(snap.offOrig, resolvedOffset) ||
                isExplicitOffsetMismatched(snap.offDt, resolvedOffset)
            )

        val needsPhysicalFix = diskMtimeMillis > 0L &&
            kotlin.math.abs(diskMtimeMillis - resolvedMillis) > TIME_TOLERANCE_MS

        val rawMs = queryRawMediaStoreTimes(ctx, photo.uri)
        val currentTaken = rawMs?.first ?: photo.dateTaken
        val currentModSec = rawMs?.second ?: photo.dateModified
        val needsMediaStoreFix = rawMs != null && (
            currentTaken <= 0L || kotlin.math.abs(currentTaken - resolvedMillis) > TIME_TOLERANCE_MS ||
                currentModSec <= 0L || kotlin.math.abs(currentModSec - resolvedSec) > TIME_TOLERANCE_SEC
            )

        return TimeAuditItem(
            photo = photo,
            targetMillis = resolvedMillis,
            targetExifDateTime = resolvedExifStr,
            targetOffset = resolvedOffset,
            targetSubSec = targetSubSec,
            currentExifDateTime = snap.dtRaw ?: snap.origRaw,
            currentDiskMtimeMillis = diskMtimeMillis,
            currentMediaTakenMillis = currentTaken,
            currentMediaModSec = currentModSec,
            needsExifFix = needsExifFix,
            needsPhysicalFix = needsPhysicalFix,
            needsMediaStoreFix = needsMediaStoreFix,
            fromSiblingOriginal = fromSibling,
        )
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
