package com.imgzip.compressor.util

import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

/** 把字节数格式化成可读文本，例如 1.24 GB / 3.5 MB / 800 KB */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    return when {
        bytes >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        bytes >= 1L shl 10 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

// SimpleDateFormat 创建开销大且拖动气泡/筛选日期在主线程高频调用，
// 复用单例（SimpleDateFormat 非线程安全，但本应用只在主线程使用）
private val dateFormat by lazy { SimpleDateFormat("yyyy年M月d日", Locale.CHINA) }
private val dateTimeFormatter by lazy {
    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
}

fun formatDate(millis: Long): String = dateFormat.format(Date(millis))

/** 将毫秒时间戳格式化为标准可读日期时间（yyyy-MM-dd HH:mm:ss，绝不使用 EXIF 冒号分隔年月日） */
fun formatDateTime(millis: Long, offsetStr: String? = null): String {
    if (millis <= 0L) return "--"
    val zone = offsetStr?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
        runCatching {
            if (raw.equals("Z", ignoreCase = true)) ZoneOffset.UTC else ZoneOffset.of(raw)
        }.getOrNull()
    } ?: ZoneId.systemDefault()
    return dateTimeFormatter.withZone(zone).format(Instant.ofEpochMilli(millis))
}

/** 解析 "500K" / "1.5MB" / "2GB" 等用户输入，返回字节数；解析失败返回 null */
fun parseSize(input: String): Long? {
    val s = input.trim().replace(" ", "").uppercase()
    val m = Regex("""([0-9]*.?[0-9]+)(B|KB|MB|GB)?""").find(s) ?: return null
    val v = m.groupValues[1].toDoubleOrNull() ?: return null
    val unit = m.groupValues[2]
    val factor = when (unit) {
        "B" -> 1.0
        "KB" -> 1024.0
        "GB" -> 1073741824.0
        else -> 1048576.0 // MB 或未写单位
    }
    return (v * factor).toLong()
}

/** 某毫秒时间戳所在“本地自然日”的 00:00:00.000 */
fun localDayStartMillis(millis: Long): Long =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** 某毫秒时间戳所在“本地自然日”的 23:59:59.999 */
fun localDayEndMillis(millis: Long): Long = localDayStartMillis(millis) + 86_400_000L - 1

/** Material3 DatePicker 返回的是 UTC 零点毫秒，转换为本地自然日零点 */
fun utcPickerToLocalDayStart(utcMillis: Long): Long =
    Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
