package com.imgzip.compressor.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.imgzip.compressor.data.hdr.UltraHdrWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 压缩引擎。
 *
 * 算法选型（详见 README 的调研结论）：
 *  - 极致质量：WebP 有损 —— 同画质下比 JPEG 小 25%~35%（Google 官方 WebP 研究）
 *  - 均衡：JPEG（Android 平台为 libjpeg-turbo 加速实现）
 *  - 高效快速：JPEG，质量在滑块基础上再降 5 档，编码最快
 *
 * EXIF：压缩后通过 ExifInterface 将原图全部可读标签写回输出文件，
 * 方向(Orientation)、GPS、拍摄时间、厂商机型等完整保留。
 */
object CompressionEngine {

    data class CompressResult(
        val tempFile: File,
        val width: Int,
        val height: Int,
        val bytes: Long,
        val format: Bitmap.CompressFormat,
        val isUltraHdr: Boolean = false,
        val baseTimeMillis: Long = 0L,
    )

    /** 依据设置计算目标尺寸（默认只缩不放；关闭“不放大”时允许放大到档位；自动取偶） */
    fun computeTarget(boundsW: Int, boundsH: Int, cfg: CompressSettings): Pair<Int, Int> {
        val origLong = max(boundsW, boundsH).toFloat()
        val origShort = min(boundsW, boundsH).toFloat()
        var scale = 1f
        fun applyLimit(target: Int, orig: Float) {
            val need = target / orig
            if (cfg.noUpscale) {
                // 不放大：只缩小，目标大于原图时保持原尺寸（仅质量压缩）
                if (need < scale) scale = need
            } else {
                // 允许放大：取所需的最大缩放
                if (need > scale) scale = need
            }
        }
        // 以长边或短边为准：只有所选维度的档位限制生效
        cfg.targetLongEdge?.let { applyLimit(it, origLong) }
        cfg.targetShortEdge?.let { applyLimit(it, origShort) }
        // 超大图内存保护：解码长边不超过 8192（超过的按等比缩小）
        if (origLong > 8192f) scale = min(scale, 8192f / origLong)
        if (scale == 1f) return boundsW to boundsH
        val w = max(2, (boundsW * scale).roundToInt() and -2)
        val h = max(2, (boundsH * scale).roundToInt() and -2)
        return w to h
    }

    /** 高效模式在滑块基础上自动 -5 档（不低于 55） */
    fun effectiveQuality(cfg: CompressSettings): Int =
        if (cfg.algo == CompressAlgo.EFFICIENT) (cfg.quality - 5).coerceAtLeast(55) else cfg.quality

    /**
     * 实际输出格式：
     * - 启用 Ultra HDR（API 34+）时强制 JPEG（ISO 21496-1 MPF Gainmap 仅 JPEG 容器支持）
     * - WebP 的 EXIF 写入从 API 28 起支持，更早系统自动退回 JPEG
     */
    fun actualFormat(cfg: CompressSettings): Bitmap.CompressFormat = when {
        cfg.effectiveUltraHdr -> Bitmap.CompressFormat.JPEG
        cfg.algo.format == Bitmap.CompressFormat.WEBP_LOSSY && Build.VERSION.SDK_INT < 28 ->
            Bitmap.CompressFormat.JPEG
        else -> cfg.algo.format
    }

    /**
     * 体积预估：对第一张选中图做真实编码采样（解码到长边 ≤1024 后按目标参数完整编码），
     * 得到每像素比特数，再按目标分辨率外推。比纯经验公式准确得多。
     * 返回单张预估字节数；失败返回 -1。
     */
    suspend fun probeEstimate(ctx: Context, uri: Uri, cfg: CompressSettings): Long =
        withContext(Dispatchers.IO) {
            try {
                val bounds = MediaRepository.decodeBounds(ctx, uri)
                    ?: return@withContext -1L
                val (tW, tH) = computeTarget(bounds.first, bounds.second, cfg)
                val probeLong = 1024
                val probeScale = probeLong.toFloat() / max(bounds.first, bounds.second)
                val pw = max(2, (bounds.first * probeScale).roundToInt())
                val ph = max(2, (bounds.second * probeScale).roundToInt())
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleFor(bounds.first, bounds.second, pw, ph)
                }
                val bmp = ctx.contentResolver.openFileDescriptor(uri, "r")?.use {
                    BitmapFactory.decodeFileDescriptor(it.fileDescriptor, null, opts)
                } ?: return@withContext -1L
                val scaled = scaleExact(bmp, pw, ph)
                if (scaled !== bmp) bmp.recycle()
                val bos = ByteArrayOutputStream()
                val ok = scaled.compress(actualFormat(cfg), effectiveQuality(cfg), bos)
                scaled.recycle()
                if (!ok) return@withContext -1L
                val bpp = bos.size() * 8.0 / (pw * ph)
                // 1.08 为 EXIF/容器开销；启用 Ultra HDR 时额外预留约 8% 给 1/4 分辨率 Gainmap 副图
                val overhead = if (cfg.effectiveUltraHdr) 1.16 else 1.08
                ((bpp * tW * tH / 8.0) * overhead).toLong()
            } catch (_: Exception) {
                -1L
            }
        }

    /** 压缩单张图片到缓存临时文件（含 EXIF 全量回写与三层时间对齐），返回结果 */
    suspend fun compressOne(
        ctx: Context,
        uri: Uri,
        cfg: CompressSettings,
        fallbackDateTaken: Long = 0L,
        fallbackModifiedSec: Long = 0L,
        fallbackAddedSec: Long = 0L,
    ): CompressResult = withContext(Dispatchers.IO) {
            // 优先锁定原图统一时间基准（EXIF DateTimeOriginal > mtime > ctime > 兜底）
            val timeMeta = TimePreserve.resolveSourceTime(
                ctx = ctx,
                uri = uri,
                fallbackDateTaken = fallbackDateTaken,
                fallbackModifiedSec = fallbackModifiedSec,
                fallbackAddedSec = fallbackAddedSec,
            )

            val bounds = MediaRepository.decodeBounds(ctx, uri)
                ?: throw IOException("无法读取图片信息")
            val (tW, tH) = computeTarget(bounds.first, bounds.second, cfg)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleFor(bounds.first, bounds.second, tW, tH)
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = true
            }
            var bmp = ctx.contentResolver.openFileDescriptor(uri, "r")?.use {
                BitmapFactory.decodeFileDescriptor(it.fileDescriptor, null, opts)
            } ?: throw IOException("图片解码失败")
            val scaled = scaleExact(bmp, tW, tH)
            if (scaled !== bmp) bmp.recycle()
            bmp = scaled
            if (cfg.effectiveUltraHdr && (!bmp.isMutable || bmp.config != Bitmap.Config.ARGB_8888)) {
                val mutableCopy = bmp.copy(Bitmap.Config.ARGB_8888, true)
                bmp.recycle()
                bmp = mutableCopy
            }

            val useUltraHdr = cfg.effectiveUltraHdr && Build.VERSION.SDK_INT >= 34
            val format = actualFormat(cfg)
            val ext = if (format == Bitmap.CompressFormat.WEBP_LOSSY) ".webp" else ".jpg"
            val temp = File.createTempFile("imgzip_", ext, ctx.cacheDir)
            val ok = try {
                if (useUltraHdr && Build.VERSION.SDK_INT >= 34) {
                    val gainmapResult = UltraHdrWriter.computeGainmap(ctx, bmp, cfg.hdrMode)
                    UltraHdrWriter.writeUltraHdrJpeg(bmp, gainmapResult, effectiveQuality(cfg), temp)
                } else {
                    FileOutputStream(temp).use { out ->
                        bmp.compress(format, effectiveQuality(cfg), out)
                    }
                }
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
            if (!ok) {
                temp.delete()
                throw IOException("图片编码失败")
            }
            // —— EXIF 完整保留（Ultra HDR 走 MPF 拆图补丁，防止 ExifInterface 破坏尾部 Gainmap） ——
            try {
                if (useUltraHdr) {
                    UltraHdrWriter.patchExifPreservingGainmap(temp) { primaryFile ->
                        writeExifToFile(ctx, uri, primaryFile, timeMeta)
                    }
                } else {
                    writeExifToFile(ctx, uri, temp, timeMeta)
                }
            } catch (_: Exception) {
                // EXIF 写入失败不中断压缩流程
            }
            // 对齐缓存文件物理 mtime / atime
            TimePreserve.applyFileTimestamps(temp.absolutePath, timeMeta.baseMillis)
            CompressResult(
                tempFile = temp,
                width = tW,
                height = tH,
                bytes = temp.length(),
                format = format,
                isUltraHdr = useUltraHdr,
                baseTimeMillis = timeMeta.baseMillis,
            )
        }

    private fun writeExifToFile(
        ctx: Context,
        srcUri: Uri,
        targetFile: File,
        timeMeta: TimePreserve.TimeMeta,
    ) {
        val outExif = ExifInterface(targetFile.absolutePath)
        copyExifAttributesOnly(ctx, srcUri, outExif)

        if (timeMeta.hasExifOriginal && !timeMeta.exifOriginalRaw.isNullOrBlank()) {
            // 原图已有拍摄时间：无损继承原拍摄时间、数字化时间与时区偏移
            outExif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, timeMeta.exifOriginalRaw)
            val digitized = timeMeta.exifDigitizedRaw ?: timeMeta.exifOriginalRaw
            outExif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, digitized)
            // 严禁将 ModifyDate (DateTime) 覆写为当前系统时间：有原值保原值，无原值与 DateTimeOriginal 对齐
            val modifyDate = timeMeta.exifDateTimeRaw ?: timeMeta.exifOriginalRaw
            outExif.setAttribute(ExifInterface.TAG_DATETIME, modifyDate)
            timeMeta.offsetOriginal?.let { outExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, it) }
            (timeMeta.offsetDigitized ?: timeMeta.offsetOriginal)?.let {
                outExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, it)
            }
            (timeMeta.offsetDateTime ?: timeMeta.offsetOriginal)?.let {
                outExif.setAttribute(ExifInterface.TAG_OFFSET_TIME, it)
            }
        } else if (timeMeta.baseMillis > 0L) {
            // 边界兜底（纯截图 / 无 EXIF 下载图）：以原文件 mtime 为基准补全 EXIF 时间与时区
            val ts = TimePreserve.formatExifDateTime(timeMeta.baseMillis)
            val offset = TimePreserve.formatExifOffset(timeMeta.baseMillis)
            outExif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, ts)
            outExif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, timeMeta.exifDigitizedRaw ?: ts)
            outExif.setAttribute(ExifInterface.TAG_DATETIME, timeMeta.exifDateTimeRaw ?: ts)
            outExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, timeMeta.offsetOriginal ?: offset)
            outExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, timeMeta.offsetDigitized ?: offset)
            outExif.setAttribute(ExifInterface.TAG_OFFSET_TIME, timeMeta.offsetDateTime ?: offset)
        }
        outExif.saveAttributes()
    }

    /** 把原图全部可读 EXIF 标签复制到目标 ExifInterface（由调用方统一 saveAttributes） */
    private fun copyExifAttributesOnly(ctx: Context, uri: Uri, out: ExifInterface) {
        val src = try {
            if (uri.scheme == "file" && uri.path != null) {
                ExifInterface(uri.path!!)
            } else {
                ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    ExifInterface(pfd.fileDescriptor)
                }
            }
        } catch (_: Exception) {
            null
        } ?: return

        for (tag in EXIF_TAGS) {
            val v = src.getAttribute(tag) ?: continue
            try {
                out.setAttribute(tag, v)
            } catch (_: Exception) {
                // 个别标签写不进去不影响整体
            }
        }
    }

    /** 把原图全部可读 EXIF 标签复制到输出文件 */
    fun copyExif(ctx: Context, uri: Uri, out: ExifInterface) {
        copyExifAttributesOnly(ctx, uri, out)
        try {
            out.saveAttributes()
        } catch (_: Exception) {
        }
    }

    private fun sampleFor(ow: Int, oh: Int, tw: Int, th: Int): Int {
        var sample = 1
        while (ow / (sample * 2) >= tw && oh / (sample * 2) >= th) sample *= 2
        return sample
    }

    private fun scaleExact(bmp: Bitmap, w: Int, h: Int): Bitmap =
        if (bmp.width == w && bmp.height == h) bmp
        else Bitmap.createScaledBitmap(bmp, w, h, true)

    /** 需要完整保留的 EXIF 标签（排除 JPEG 结构类标签，避免损坏输出文件） */
    private val EXIF_TAGS = listOf(
        ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_ARTIST,
        ExifInterface.TAG_BODY_SERIAL_NUMBER,
        ExifInterface.TAG_BRIGHTNESS_VALUE,
        ExifInterface.TAG_CFA_PATTERN,
        ExifInterface.TAG_COLOR_SPACE,
        ExifInterface.TAG_COMPONENTS_CONFIGURATION,
        ExifInterface.TAG_COMPRESSED_BITS_PER_PIXEL,
        ExifInterface.TAG_CONTRAST,
        ExifInterface.TAG_COPYRIGHT,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DEVICE_SETTING_DESCRIPTION,
        ExifInterface.TAG_DIGITAL_ZOOM_RATIO,
        ExifInterface.TAG_EXIF_VERSION,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_EXPOSURE_INDEX,
        ExifInterface.TAG_EXPOSURE_MODE,
        ExifInterface.TAG_EXPOSURE_PROGRAM,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_FILE_SOURCE,
        ExifInterface.TAG_FLASH,
        ExifInterface.TAG_FLASH_ENERGY,
        ExifInterface.TAG_FLASHPIX_VERSION,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_FOCAL_PLANE_RESOLUTION_UNIT,
        ExifInterface.TAG_FOCAL_PLANE_X_RESOLUTION,
        ExifInterface.TAG_FOCAL_PLANE_Y_RESOLUTION,
        ExifInterface.TAG_GAIN_CONTROL,
        ExifInterface.TAG_GAMMA,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_AREA_INFORMATION,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_DEST_BEARING,
        ExifInterface.TAG_GPS_DEST_BEARING_REF,
        ExifInterface.TAG_GPS_DEST_DISTANCE,
        ExifInterface.TAG_GPS_DEST_DISTANCE_REF,
        ExifInterface.TAG_GPS_DEST_LATITUDE,
        ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LONGITUDE,
        ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
        ExifInterface.TAG_GPS_DIFFERENTIAL,
        ExifInterface.TAG_GPS_DOP,
        ExifInterface.TAG_GPS_IMG_DIRECTION,
        ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_MAP_DATUM,
        ExifInterface.TAG_GPS_MEASURE_MODE,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
        ExifInterface.TAG_GPS_SATELLITES,
        ExifInterface.TAG_GPS_SPEED,
        ExifInterface.TAG_GPS_SPEED_REF,
        ExifInterface.TAG_GPS_STATUS,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_TRACK,
        ExifInterface.TAG_GPS_TRACK_REF,
        ExifInterface.TAG_GPS_VERSION_ID,
        ExifInterface.TAG_IMAGE_DESCRIPTION,
        ExifInterface.TAG_IMAGE_UNIQUE_ID,
        ExifInterface.TAG_INTEROPERABILITY_INDEX,
        ExifInterface.TAG_ISO_SPEED_RATINGS,
        ExifInterface.TAG_LIGHT_SOURCE,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MAX_APERTURE_VALUE,
        ExifInterface.TAG_METERING_MODE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_NEW_SUBFILE_TYPE,
        ExifInterface.TAG_OECF,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.TAG_PIXEL_X_DIMENSION,
        ExifInterface.TAG_PIXEL_Y_DIMENSION,
        ExifInterface.TAG_PRIMARY_CHROMATICITIES,
        ExifInterface.TAG_REFERENCE_BLACK_WHITE,
        ExifInterface.TAG_RELATED_SOUND_FILE,
        ExifInterface.TAG_RESOLUTION_UNIT,
        ExifInterface.TAG_SAMPLES_PER_PIXEL,
        ExifInterface.TAG_SATURATION,
        ExifInterface.TAG_SCENE_CAPTURE_TYPE,
        ExifInterface.TAG_SCENE_TYPE,
        ExifInterface.TAG_SENSING_METHOD,
        ExifInterface.TAG_SHARPNESS,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE,
        ExifInterface.TAG_SOFTWARE,
        ExifInterface.TAG_SPATIAL_FREQUENCY_RESPONSE,
        ExifInterface.TAG_SPECTRAL_SENSITIVITY,
        ExifInterface.TAG_SUBJECT_AREA,
        ExifInterface.TAG_SUBJECT_DISTANCE,
        ExifInterface.TAG_SUBJECT_DISTANCE_RANGE,
        ExifInterface.TAG_SUBJECT_LOCATION,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_TRANSFER_FUNCTION,
        ExifInterface.TAG_USER_COMMENT,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_WHITE_POINT,
        ExifInterface.TAG_X_RESOLUTION,
        ExifInterface.TAG_Y_CB_CR_COEFFICIENTS,
        ExifInterface.TAG_Y_CB_CR_POSITIONING,
        ExifInterface.TAG_Y_CB_CR_SUB_SAMPLING,
        ExifInterface.TAG_Y_RESOLUTION,
    )
}
