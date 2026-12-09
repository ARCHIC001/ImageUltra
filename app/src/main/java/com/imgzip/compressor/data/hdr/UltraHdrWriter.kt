package com.imgzip.compressor.data.hdr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Gainmap
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.imgzip.compressor.data.HdrMode
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Android 14+ (API 34+) Ultra HDR Gainmap 封装与无损 EXIF 拼接工具。
 * 遵循 ISO 21496-1 / Google Ultra HDR MPF 规范：
 * - 支持本地 AI 模型（GMNet FP16 ONNX，异常自动降级到摄影算法保证零失败）与纯摄影算法两条通道
 * - 写入 EXIF 时通过 JpegMpfPatcher 拆分主图与 Gainmap、写入主图 EXIF 后修正 0xB002 Offset 再拼回，
 *   避免 ExifInterface.saveAttributes() 破坏尾部 Gainmap。
 */
object UltraHdrWriter {

    private const val TAG = "UltraHdrWriter"
    private const val MAX_ANALYTICAL_DIM = 1024

    fun isUltraHdrSupported(): Boolean = Build.VERSION.SDK_INT >= 34

    fun computeGainmap(
        ctx: Context,
        baseBitmap: Bitmap,
        mode: HdrMode,
    ): GainmapMath.GainmapResult = when (mode) {
        HdrMode.AI_GMNET -> runCatching {
            GmnetGainmapEngine.getInstance(ctx).predictGainmap(baseBitmap)
        }.getOrElse { err ->
            Log.e(TAG, "GMNet inference failed, falling back to analytical algorithm", err)
            computeAnalyticalForBitmap(baseBitmap)
        }
        HdrMode.ALGO_FAST -> computeAnalyticalForBitmap(baseBitmap)
        HdrMode.OFF -> GainmapMath.GainmapResult(ByteArray(1), 1, 1, 1.0f)
    }

    fun computeAnalyticalForBitmap(baseBitmap: Bitmap): GainmapMath.GainmapResult {
        val w = baseBitmap.width
        val h = baseBitmap.height
        val scale = min(1.0f, MAX_ANALYTICAL_DIM.toFloat() / max(w, h).toFloat())
        val ww = (w * scale).roundToInt().coerceAtLeast(64)
        val wh = (h * scale).roundToInt().coerceAtLeast(64)
        val workBitmap = if (ww != w || wh != h) {
            Bitmap.createScaledBitmap(baseBitmap, ww, wh, true)
        } else {
            baseBitmap
        }
        return try {
            val pixels = IntArray(ww * wh)
            workBitmap.getPixels(pixels, 0, ww, 0, 0, ww, wh)
            GainmapMath.computeAnalyticalGainmap(pixels, ww, wh)
        } finally {
            if (workBitmap !== baseBitmap) workBitmap.recycle()
        }
    }

    @RequiresApi(34)
    fun writeUltraHdrJpeg(
        baseBitmap: Bitmap,
        gainmapResult: GainmapMath.GainmapResult,
        quality: Int,
        outFile: File,
    ): Boolean {
        val ratioMax = gainmapResult.ratioMax.coerceIn(1.0f, 5.0f)
        if (ratioMax <= 1.02f) {
            return FileOutputStream(outFile).use { baseBitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        }
        val alphaBmp = Bitmap.createBitmap(gainmapResult.width, gainmapResult.height, Bitmap.Config.ALPHA_8)
        return try {
            alphaBmp.copyPixelsFromBuffer(ByteBuffer.wrap(gainmapResult.alphaBytes))
            val gainmap = Gainmap(alphaBmp).apply {
                setRatioMin(1.0f, 1.0f, 1.0f)
                setRatioMax(ratioMax, ratioMax, ratioMax)
                setGamma(1.0f, 1.0f, 1.0f)
                val eps = 1.0f / 64.0f
                setEpsilonSdr(eps, eps, eps)
                setEpsilonHdr(eps, eps, eps)
                setMinDisplayRatioForHdrTransition(1.0f)
                setDisplayRatioForFullHdr(ratioMax)
            }
            baseBitmap.setGainmap(gainmap)
            FileOutputStream(outFile).use { stream ->
                baseBitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            }
        } finally {
            alphaBmp.recycle()
        }
    }

    /**
     * 安全回写 EXIF 到 Ultra HDR MPF JPEG：
     * 先按 MPF 拆出主图与 Gainmap → 对主图执行 [writeExifBlock] → 修正 Entry-1 Offset 后无缝拼回。
     */
    fun patchExifPreservingGainmap(dstFile: File, writeExifBlock: (File) -> Unit) {
        val bytes = runCatching { dstFile.readBytes() }.getOrNull() ?: return
        val split = JpegMpfPatcher.splitPrimaryAndGainmap(bytes)
        if (split == null) {
            writeExifBlock(dstFile)
            return
        }
        val tmpPrimary = File(dstFile.parentFile, "${dstFile.name}.primary.tmp.jpg")
        try {
            tmpPrimary.writeBytes(split.primaryJpeg)
            writeExifBlock(tmpPrimary)
            val updatedPrimary = tmpPrimary.readBytes()
            val combined = JpegMpfPatcher.recombineWithGainmap(updatedPrimary, split.gainmapJpeg)
            dstFile.writeBytes(combined)
        } finally {
            tmpPrimary.delete()
        }
    }
}
