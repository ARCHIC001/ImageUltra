package com.imgzip.compressor.data

import android.content.ContentUris
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

/** 相册（MediaStore 按 BUCKET_ID 聚合） */
data class Album(
    val bucketId: Long,
    val name: String,
    val coverUri: Uri,
    val count: Int,
)

/** 相册内的单张照片 */
data class PhotoItem(
    val id: Long,
    val bucketId: Long,
    val name: String,
    val size: Long,
    val width: Int,
    val height: Int,
    val dateTaken: Long,
    val mimeType: String,
    val relativePath: String?, // API 29+ 才有
    val dataPath: String?,     // API 28 及以下才有
    val orientation: Int,
    val dateAdded: Long = 0L,     // 秒，源文件加入媒体库时间（压缩副本需忠实保留）
    val dateModified: Long = 0L,  // 秒，源文件最后修改时间
    val isCompressedCopy: Boolean = false,   // 本身是 _compressed 副本
    val hasCompressedCopy: Boolean = false,  // 存在对应压缩副本的原图（供已压缩/未压缩筛选）
) {
    // lazy：网格滚动时 AsyncImage 会频繁访问 uri，避免每次组合都新建 Uri 对象
    val uri: Uri by lazy { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id) }
    val longEdge: Int get() = maxOf(width, height)
    val shortEdge: Int get() = minOf(width, height)
}

/* ---------------- 筛选器 ---------------- */

enum class ThresholdMode(val label: String) {
    AT_MOST("不大于"),
    AT_LEAST("不小于"),
    RANGE("区间"),
}

enum class DimAxis(val label: String) {
    LONG("长边"),
    SHORT("短边"),
}

enum class CompressedFilter(val label: String) {
    ALL("全部"),
    COMPRESSED("已压缩"),
    UNCOMPRESSED("未压缩"),
}

data class FilterState(
    val dateFrom: Long? = null,                 // 起（当天 00:00）
    val dateTo: Long? = null,                   // 止（当天 23:59:59.999）
    val sizeMode: ThresholdMode = ThresholdMode.AT_MOST,
    val sizeThreshold: Long? = null,            // null = 不限
    val sizeMin: Long = 0L,
    val sizeMax: Long = Long.MAX_VALUE,
    val dimAxis: DimAxis = DimAxis.LONG,
    val dimMode: ThresholdMode = ThresholdMode.AT_MOST,
    val dimThreshold: Int? = null,              // null = 不限
    val dimMin: Int = 0,
    val dimMax: Int = Int.MAX_VALUE,
    val compressedFilter: CompressedFilter = CompressedFilter.ALL,
) {
    val isActive: Boolean
        get() = dateFrom != null || dateTo != null || sizeThreshold != null ||
                sizeMin > 0 || sizeMax != Long.MAX_VALUE ||
                dimThreshold != null || dimMin > 0 || dimMax != Int.MAX_VALUE ||
                compressedFilter != CompressedFilter.ALL

    fun matches(p: PhotoItem): Boolean {
        if (dateFrom != null && p.dateTaken < dateFrom) return false
        if (dateTo != null && p.dateTaken > dateTo) return false

        when (sizeMode) {
            ThresholdMode.AT_MOST -> if (sizeThreshold != null && p.size > sizeThreshold) return false
            ThresholdMode.AT_LEAST -> if (sizeThreshold != null && p.size < sizeThreshold) return false
            ThresholdMode.RANGE -> if (p.size < sizeMin || p.size > sizeMax) return false
        }

        val dim = if (dimAxis == DimAxis.LONG) p.longEdge else p.shortEdge
        when (dimMode) {
            ThresholdMode.AT_MOST -> if (dimThreshold != null && dim > dimThreshold) return false
            ThresholdMode.AT_LEAST -> if (dimThreshold != null && dim < dimThreshold) return false
            ThresholdMode.RANGE -> if (dim < dimMin || dim > dimMax) return false
        }

        // 压缩状态：两个选项筛出的都是原图（副本本身不参与）
        when (compressedFilter) {
            CompressedFilter.ALL -> {}
            CompressedFilter.COMPRESSED -> if (p.isCompressedCopy || !p.hasCompressedCopy) return false
            CompressedFilter.UNCOMPRESSED -> if (p.isCompressedCopy || p.hasCompressedCopy) return false
        }
        return true
    }
}

/* ---------------- 压缩设置 ---------------- */

enum class CompressAlgo(
    val label: String,
    val desc: String,
    val badge: String,
    val format: Bitmap.CompressFormat,
) {
    /** 偏质量：WebP 有损编码，同画质下体积比 JPEG 小 25%~35%（Google 官方数据） */
    QUALITY("极致质量", "WebP 编码 · 同画质下体积最小", "WebP", Bitmap.CompressFormat.WEBP_LOSSY),
    /** 平衡：JPEG 编码，兼容性最好，速度与体积均衡 */
    BALANCED("均衡", "JPEG 编码 · 兼容性最好，速度体积均衡", "JPEG", Bitmap.CompressFormat.JPEG),
    /** 偏效率：JPEG 快速编码，速度最快、内存占用小（质量自动 -5 档） */
    EFFICIENT("高效快速", "JPEG 快速编码 · 压缩速度最快", "JPEG", Bitmap.CompressFormat.JPEG),
}

enum class SaveMode(val label: String, val desc: String) {
    OVERWRITE("覆盖原图", "直接替换原文件，相册中不新增照片（需系统授权）"),
    COPY("保存副本", "保留原图，在原相册内生成压缩副本"),
}

/** 端侧 Ultra HDR（ISO 21496-1 / Android 14+ Gainmap）增强模式 */
enum class HdrMode(
    val label: String,
    val desc: String,
    val badge: String,
) {
    OFF("关闭", "标准 SDR 导出，文件体积更轻", "SDR"),
    AI_GMNET("本地 AI 模型", "GMNet 端侧语义高光建模 · 导向滤波无光晕", "AI HDR"),
    ALGO_FAST("摄影算法", "高光感知与肤色保护 · 极速计算", "算法 HDR"),
}

data class CompressSettings(
    val algo: CompressAlgo = CompressAlgo.BALANCED,
    // 尺寸：以长边或短边为准（只能选一种），滑块档位随所选维度切换
    val dimAxis: DimAxis = DimAxis.SHORT,
    val dimTier: Int = 2,          // 长边档位索引：LONG_TIERS（2560）
    val dimTierShort: Int = 4,     // 短边档位索引：SHORT_TIERS（2560）
    val quality: Int = 85,         // 60..95
    val saveMode: SaveMode = SaveMode.COPY,
    val noUpscale: Boolean = true, // 不放大压缩：原图小于设定档位时保持原尺寸，仅质量压缩
    val hdrMode: HdrMode = HdrMode.OFF,
) {
    /** 当前设备与设置下是否实际输出 Android 14+ Ultra HDR MPF JPEG */
    val effectiveUltraHdr: Boolean
        get() = hdrMode != HdrMode.OFF && Build.VERSION.SDK_INT >= 34
    /** 当前生效的长边上限（以短边为准或原尺寸时为 null） */
    val targetLongEdge: Int?
        get() = if (dimAxis == DimAxis.LONG) LONG_TIERS[dimTier].takeIf { it > 0 } else null

    /** 当前生效的短边上限（以长边为准或原尺寸时为 null） */
    val targetShortEdge: Int?
        get() = if (dimAxis == DimAxis.SHORT) SHORT_TIERS[dimTierShort].takeIf { it > 0 } else null

    companion object {
        /** 长边档位（0 = 原尺寸/不限制） */
        val LONG_TIERS = listOf(0, 1920, 2560, 3200, 3840, 5300, 6000, 7680)
        val LONG_TIER_LABELS = listOf("原尺寸", "1920", "2560", "3200", "3840", "5300", "6000", "7680")

        /** 短边档位（0 = 原尺寸/不限制） */
        val SHORT_TIERS = listOf(0, 1080, 1440, 2160, 2560, 2880, 3000, 3200, 4096, 5000, 5300, 6000, 7680)
        val SHORT_TIER_LABELS = listOf("原尺寸", "1080", "1440", "2160", "2560", "2880", "3000", "3200", "4096", "5000", "5300", "6000", "7680")
    }
}

/* ---------------- 选中统计 ---------------- */

data class SelectionInfo(val count: Int, val bytes: Long)

/* ---------------- 压缩流程 UI 状态 ---------------- */

sealed interface CompressUiState {
    data object Idle : CompressUiState
    data class Confirm(val count: Int, val originalBytes: Long, val estTotal: Long) : CompressUiState
    data class Running(val done: Int, val total: Int) : CompressUiState
    data class Done(val success: Int, val failed: Int, val savedBytes: Long) : CompressUiState
}

/* ---------------- 批量时间检测与还原 ---------------- */

enum class TimeRestoreScope(val label: String, val desc: String) {
    PROCESSED_ONLY("仅已处理图片", "精准检测 *_compressed(_hdr) 副本的 EXIF 与系统时间一致性"),
    ALL_WITH_EXIF("全量 EXIF 异常检测", "检查所有含拍摄时间照片的 ModifyDate 改写与排序偏差"),
}

data class TimeAuditItem(
    val photo: PhotoItem,
    val targetMillis: Long,
    val targetExifDateTime: String,
    val targetOffset: String,
    val targetSubSec: String?,
    val currentExifDateTime: String?,
    val currentDiskMtimeMillis: Long,
    val currentMediaTakenMillis: Long,
    val currentMediaModSec: Long,
    val needsExifFix: Boolean,
    val needsPhysicalFix: Boolean,
    val needsMediaStoreFix: Boolean,
    val fromSiblingOriginal: Boolean = false,
) {
    val needsAnyFix: Boolean
        get() = needsExifFix || needsPhysicalFix || needsMediaStoreFix
}

data class TimeScanSummary(
    val totalCandidates: Int = 0,
    val cleanCount: Int = 0,
    val noOriginalExifCount: Int = 0,
    val exifMismatchCount: Int = 0,
    val physicalMismatchCount: Int = 0,
    val mediaStoreMismatchCount: Int = 0,
    val issueItems: List<TimeAuditItem> = emptyList(),
)

sealed interface TimeScanUiState {
    data object Idle : TimeScanUiState
    data class Scanning(val done: Int, val total: Int, val issuesFound: Int) : TimeScanUiState
    data class Ready(val summary: TimeScanSummary) : TimeScanUiState
}

sealed interface TimeRestoreUiState {
    data object Idle : TimeRestoreUiState
    data class Running(val done: Int, val total: Int) : TimeRestoreUiState
    data class Done(val success: Int, val failed: Int) : TimeRestoreUiState
}
