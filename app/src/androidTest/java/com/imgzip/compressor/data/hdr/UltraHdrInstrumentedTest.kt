package com.imgzip.compressor.data.hdr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.imgzip.compressor.data.CompressAlgo
import com.imgzip.compressor.data.CompressSettings
import com.imgzip.compressor.data.CompressionEngine
import com.imgzip.compressor.data.DimAxis
import com.imgzip.compressor.data.HdrMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Android 14+ 实机/模拟器端到端验证：
 * 1) 直接验证本地 GMNet ONNX 模型推理（拒绝静默降级）
 * 2) 验证 CompressionEngine.compressOne() 接入 AI GMNet 与摄影算法两条 Ultra HDR 缩图链路
 * 3) 验证输出文件包含标准 Gainmap（ratioMax > 1.3x）且 EXIF Make/Model 经 MPF 补丁完整保留
 */
@RunWith(AndroidJUnit4::class)
class UltraHdrInstrumentedTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun createHighContrastTestJpegWithExif(): File {
        val w = 1600
        val h = 1200
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // 暗夜天际线 + 明亮日落高光，真实激发 GMNet 与摄影算法高光检测
        val skyPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, h * 0.65f,
                intArrayOf(Color.rgb(18, 26, 56), Color.rgb(110, 82, 130), Color.rgb(255, 224, 175)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h * 0.65f, skyPaint)
        val groundPaint = Paint().apply { color = Color.rgb(22, 24, 28) }
        canvas.drawRect(0f, h * 0.65f, w.toFloat(), h.toFloat(), groundPaint)
        val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 253, 245) }
        canvas.drawCircle(w * 0.62f, h * 0.42f, 140f, sunPaint)

        val file = File(context.cacheDir, "hdr_e2e_src.jpg")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bmp.recycle()

        val exif = ExifInterface(file.absolutePath)
        exif.setAttribute(ExifInterface.TAG_MAKE, "Nikon")
        exif.setAttribute(ExifInterface.TAG_MODEL, "Z 8")
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:08:27 18:30:00")
        exif.saveAttributes()
        return file
    }

    @Test
    fun gmnetAndAlgo_exportUltraHdrThroughCompressionEnginePreservingExif(): Unit = runBlocking {
        assumeTrue("Requires Android 14+ (API 34+)", Build.VERSION.SDK_INT >= 34)
        val srcFile = createHighContrastTestJpegWithExif()
        val srcUri = Uri.fromFile(srcFile)

        // 1) 直接验证 GMNet ONNX 模型推理（确认非静默降级）
        val engine = GmnetGainmapEngine.getInstance(context)
        val directBmp = BitmapFactory.decodeFile(srcFile.absolutePath)!!
        val gmnetDirect = engine.predictGainmap(directBmp)
        directBmp.recycle()
        assertTrue("GMNet ONNX inference must run natively (lastInferenceMs=${engine.lastInferenceMs})", engine.lastInferenceMs >= 0L)
        assertTrue("GMNet direct ratioMax expected > 1.3x, got ${gmnetDirect.ratioMax}", gmnetDirect.ratioMax > 1.3f)
        Log.i(TAG, "Direct GMNet ONNX ok: ${engine.lastInferenceMs}ms, ratioMax=${gmnetDirect.ratioMax}x")

        // 2) 通过 CompressionEngine 完整缩图管线测试 AI GMNet Ultra HDR（包含 1080px 短边缩放 + MPF EXIF）
        val aiCfg = CompressSettings(
            algo = CompressAlgo.QUALITY, // 即便选了 WebP，开启 Ultra HDR 后也应自动切换 JPEG MPF
            dimAxis = DimAxis.SHORT,
            dimTierShort = 1, // 短边 1080 -> 1440x1080
            quality = 85,
            hdrMode = HdrMode.AI_GMNET,
        )
        val aiRes = CompressionEngine.compressOne(context, srcUri, aiCfg)
        assertTrue("AI result should be marked isUltraHdr", aiRes.isUltraHdr)
        assertEquals(1440, aiRes.width)
        assertEquals(1080, aiRes.height)
        val aiBmp = BitmapFactory.decodeFile(aiRes.tempFile.absolutePath)
        assertNotNull("Decoded AI Ultra HDR bitmap should not be null", aiBmp)
        assertTrue("AI Ultra HDR JPEG must contain Gainmap after EXIF write", aiBmp!!.hasGainmap())
        val aiRatio = aiBmp.gainmap!!.ratioMax[0]
        aiBmp.recycle()
        assertTrue("AI output Gainmap ratioMax expected > 1.3x, got $aiRatio", aiRatio > 1.3f)

        val aiExif = ExifInterface(aiRes.tempFile.absolutePath)
        assertEquals("Nikon", aiExif.getAttribute(ExifInterface.TAG_MAKE))
        assertEquals("Z 8", aiExif.getAttribute(ExifInterface.TAG_MODEL))
        assertEquals("2026:08:27 18:30:00", aiExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        Log.i(TAG, "AI CompressionEngine Ultra HDR ok: ${aiRes.width}x${aiRes.height}, ratioMax=${aiRatio}x, bytes=${aiRes.bytes}")
        aiRes.tempFile.delete()

        // 3) 通过 CompressionEngine 完整缩图管线测试 摄影算法 Ultra HDR
        val algoCfg = aiCfg.copy(hdrMode = HdrMode.ALGO_FAST)
        val algoRes = CompressionEngine.compressOne(context, srcUri, algoCfg)
        assertTrue("Algo result should be marked isUltraHdr", algoRes.isUltraHdr)
        val algoBmp = BitmapFactory.decodeFile(algoRes.tempFile.absolutePath)!!
        assertTrue("Algo Ultra HDR JPEG must contain Gainmap after EXIF write", algoBmp.hasGainmap())
        val algoRatio = algoBmp.gainmap!!.ratioMax[0]
        algoBmp.recycle()
        assertTrue("Algo output Gainmap ratioMax expected > 1.3x, got $algoRatio", algoRatio > 1.3f)
        val algoExif = ExifInterface(algoRes.tempFile.absolutePath)
        assertEquals("Nikon", algoExif.getAttribute(ExifInterface.TAG_MAKE))
        assertEquals("Z 8", algoExif.getAttribute(ExifInterface.TAG_MODEL))
        Log.i(TAG, "Algo CompressionEngine Ultra HDR ok: ${algoRes.width}x${algoRes.height}, ratioMax=${algoRatio}x, bytes=${algoRes.bytes}")
        algoRes.tempFile.delete()

        srcFile.delete()
        Unit
    }

    companion object {
        private const val TAG = "UltraHdrE2E"
    }
}
