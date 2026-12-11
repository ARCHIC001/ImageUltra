package com.imgzip.compressor.data

import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.imgzip.compressor.service.BatchKeepAliveService
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * 在 Android 模拟器/真机上端到端验证三层“时间全无痕”导出：
 * 1) 含完整 EXIF（DateTimeOriginal + OffsetTimeOriginal + ModifyDate）的照片：
 *    - 普通 JPEG / WebP 与 Ultra HDR MPF 导出后 EXIF 拍摄时间、时区、ModifyDate 保持原值（绝非当前系统时间）
 *    - 写入 MediaStore 后磁盘物理 mtime、MediaStore DATE_TAKEN / DATE_MODIFIED 均对齐到原拍摄时间
 * 2) 无 EXIF 的纯截图/下载图（仅有历史物理 mtime）：
 *    - 导出后自动以原图物理 mtime 回填 EXIF DateTimeOriginal / DateTimeDigitized / DateTime
 *    - 写入 MediaStore 后磁盘物理 mtime 与 MediaStore DATE_TAKEN / DATE_MODIFIED 均与原图一致
 */
@RunWith(AndroidJUnit4::class)
class TimePreserveInstrumentedTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun createBitmapJpeg(file: File, width: Int = 800, height: Int = 600) {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.rgb(90, 120, 180))
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        bmp.recycle()
    }

    @Test
    fun exportWithExif_preservesExifPhysicalMtimeAndMediaStoreColumns(): Unit = runBlocking {
        val resolver = context.contentResolver
        val srcFile = File(context.cacheDir, "tp_exif_src.jpg")
        createBitmapJpeg(srcFile)

        val expectedOrig = "2021:06:15 09:30:45"
        val expectedOffset = "+09:00"
        val expectedMillis = TimePreserve.parseExifTimestampMillis(expectedOrig, expectedOffset)!!

        val exif = ExifInterface(srcFile.absolutePath)
        exif.setAttribute(ExifInterface.TAG_MAKE, "Nikon")
        exif.setAttribute(ExifInterface.TAG_MODEL, "Z 6III")
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, expectedOrig)
        exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, expectedOrig)
        exif.setAttribute(ExifInterface.TAG_DATETIME, expectedOrig)
        exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, expectedOffset)
        exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, expectedOffset)
        exif.setAttribute(ExifInterface.TAG_OFFSET_TIME, expectedOffset)
        exif.saveAttributes()
        TimePreserve.applyFileTimestamps(srcFile.absolutePath, expectedMillis)

        // 插入 MediaStore 模拟真实系统相册源图，随后清理
        var insertedSrcUri: Uri? = null
        var exportedCopyUri: Uri? = null
        try {
            val srcValues = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "tp_src_${System.currentTimeMillis()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TimePreserveTest")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                put(MediaStore.Images.Media.DATE_TAKEN, expectedMillis)
            }
            insertedSrcUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, srcValues)
            assertNotNull("Failed to insert test image into MediaStore", insertedSrcUri)

            resolver.openOutputStream(insertedSrcUri!!, "w")!!.use { out ->
                srcFile.inputStream().use { it.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= 29) {
                resolver.update(
                    insertedSrcUri,
                    ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
            }

            val cfg = CompressSettings(
                algo = CompressAlgo.BALANCED,
                dimAxis = DimAxis.LONG,
                dimTier = 0,
                quality = 85,
                hdrMode = HdrMode.OFF,
            )
            val res = CompressionEngine.compressOne(context, insertedSrcUri, cfg)
            try {
                // 1. 临时压缩文件验证 EXIF & 物理 mtime
                val outExif = ExifInterface(res.tempFile.absolutePath)
                assertEquals(expectedOrig, outExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
                assertEquals(expectedOrig, outExif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED))
                assertEquals(expectedOrig, outExif.getAttribute(ExifInterface.TAG_DATETIME))
                assertEquals(expectedOffset, outExif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
                assertTrue(
                    "Temp file physical mtime should match $expectedMillis, got ${res.tempFile.lastModified()}",
                    abs(res.tempFile.lastModified() - expectedMillis) <= 2000L,
                )

                // 2. MediaWriter 写入系统相册副本并验证三层同步结果
                val fakeItem = PhotoItem(
                    id = ContentUris.parseId(insertedSrcUri),
                    bucketId = 0L,
                    name = "tp_src.jpg",
                    size = srcFile.length(),
                    width = 800,
                    height = 600,
                    dateTaken = expectedMillis,
                    mimeType = "image/jpeg",
                    relativePath = "${Environment.DIRECTORY_PICTURES}/TimePreserveTest/",
                    dataPath = null,
                    orientation = 0,
                    dateAdded = expectedMillis / 1000L,
                    dateModified = expectedMillis / 1000L,
                    isCompressedCopy = false,
                )
                exportedCopyUri = MediaWriter.writeCopy(context, fakeItem, res)
                assertNotNull("writeCopy returned null", exportedCopyUri)

                // 验证物理文件路径 mtime
                val outPath = TimePreserve.queryMediaFilePath(context, exportedCopyUri!!)
                assertNotNull("Exported MediaStore path should be queryable", outPath)
                val outDiskFile = File(outPath!!)
                assertTrue(
                    "Exported disk file mtime (${outDiskFile.lastModified()}) should align with $expectedMillis",
                    abs(outDiskFile.lastModified() - expectedMillis) <= 2000L,
                )

                // 验证导出文件 EXIF
                val diskExif = ExifInterface(outDiskFile.absolutePath)
                assertEquals(expectedOrig, diskExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
                assertEquals(expectedOrig, diskExif.getAttribute(ExifInterface.TAG_DATETIME))
                assertEquals(expectedOffset, diskExif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))

                // 验证 MediaStore 列
                resolver.query(
                    exportedCopyUri,
                    arrayOf(MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_MODIFIED),
                    null,
                    null,
                )?.use { c ->
                    assertTrue(c.moveToFirst())
                    val msTaken = c.getLong(0)
                    val msModSec = c.getLong(1)
                    assertTrue("MediaStore DATE_TAKEN ($msTaken) should match $expectedMillis", abs(msTaken - expectedMillis) <= 2000L)
                    assertTrue(
                        "MediaStore DATE_MODIFIED ($msModSec) should match ${expectedMillis / 1000L}",
                        abs(msModSec - expectedMillis / 1000L) <= 2L,
                    )
                }
            } finally {
                res.tempFile.delete()
            }
        } finally {
            exportedCopyUri?.let { runCatching { resolver.delete(it, null, null) } }
            insertedSrcUri?.let { runCatching { resolver.delete(it, null, null) } }
            srcFile.delete()
        }
    }

    @Test
    fun exportWithoutExif_fallsBackToPhysicalMtimeAndBackfillsAllLayers(): Unit = runBlocking {
        val resolver = context.contentResolver
        val srcFile = File(context.cacheDir, "tp_no_exif_screenshot.jpg")
        createBitmapJpeg(srcFile)

        val historicalMillis = 1646893200000L // 2022-03-10 06:20:00Z
        assertTrue(TimePreserve.applyFileTimestamps(srcFile.absolutePath, historicalMillis))

        val cfg = CompressSettings(
            algo = CompressAlgo.BALANCED,
            dimAxis = DimAxis.LONG,
            dimTier = 0,
            quality = 80,
            hdrMode = HdrMode.OFF,
        )
        val res = CompressionEngine.compressOne(context, Uri.fromFile(srcFile), cfg)
        var exportedUri: Uri? = null
        try {
            val expectedDt = TimePreserve.formatExifDateTime(historicalMillis)
            val expectedOffset = TimePreserve.formatExifOffset(historicalMillis)
            val outExif = ExifInterface(res.tempFile.absolutePath)
            assertEquals(expectedDt, outExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
            assertEquals(expectedDt, outExif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED))
            assertEquals(expectedDt, outExif.getAttribute(ExifInterface.TAG_DATETIME))
            assertEquals(expectedOffset, outExif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
            assertTrue(abs(res.tempFile.lastModified() - historicalMillis) <= 2000L)

            // 3. 验证写入 MediaStore 副本同样同步 mtime 与 MediaStore 时间戳
            val item = PhotoItem(
                id = 0L,
                bucketId = 0L,
                name = "screenshot_2022.jpg",
                size = srcFile.length(),
                width = 800,
                height = 600,
                dateTaken = 0L,
                mimeType = "image/jpeg",
                relativePath = "${Environment.DIRECTORY_PICTURES}/TimePreserveTest/",
                dataPath = srcFile.absolutePath,
                orientation = 0,
                dateAdded = 0L,
                dateModified = historicalMillis / 1000L,
                isCompressedCopy = false,
            )
            exportedUri = MediaWriter.writeCopy(context, item, res)
            assertNotNull(exportedUri)

            val outPath = TimePreserve.queryMediaFilePath(context, exportedUri!!)!!
            val outDisk = File(outPath)
            assertTrue(abs(outDisk.lastModified() - historicalMillis) <= 2000L)
            assertEquals(expectedDt, ExifInterface(outDisk.absolutePath).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))

            resolver.query(
                exportedUri,
                arrayOf(MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_MODIFIED),
                null,
                null,
            )?.use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(abs(c.getLong(0) - historicalMillis) <= 2000L)
                assertTrue(abs(c.getLong(1) - historicalMillis / 1000L) <= 2L)
            }
        } finally {
            exportedUri?.let { runCatching { resolver.delete(it, null, null) } }
            res.tempFile.delete()
            srcFile.delete()
        }
    }

    @Test
    fun exportUltraHdr_preservesModifyDateAndPhysicalMtime(): Unit = runBlocking {
        assumeTrue("Requires Android 14+ (API 34+)", Build.VERSION.SDK_INT >= 34)
        val srcFile = File(context.cacheDir, "tp_hdr_src.jpg")
        createBitmapJpeg(srcFile, 1200, 900)
        val expectedOrig = "2020:10:03 16:45:12"
        val expectedMillis = TimePreserve.parseExifTimestampMillis(expectedOrig, "+08:00")!!
        val exif = ExifInterface(srcFile.absolutePath)
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, expectedOrig)
        exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, expectedOrig)
        exif.setAttribute(ExifInterface.TAG_DATETIME, expectedOrig)
        exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, "+08:00")
        exif.saveAttributes()

        val cfg = CompressSettings(
            algo = CompressAlgo.BALANCED,
            dimAxis = DimAxis.LONG,
            dimTier = 0,
            quality = 85,
            hdrMode = HdrMode.ALGO_FAST,
        )
        val res = CompressionEngine.compressOne(context, Uri.fromFile(srcFile), cfg)
        try {
            assertTrue(res.isUltraHdr)
            val outExif = ExifInterface(res.tempFile.absolutePath)
            assertEquals(expectedOrig, outExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
            assertEquals(expectedOrig, outExif.getAttribute(ExifInterface.TAG_DATETIME))
            assertEquals("+08:00", outExif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
            assertTrue(abs(res.tempFile.lastModified() - expectedMillis) <= 2000L)
        } finally {
            res.tempFile.delete()
            srcFile.delete()
        }
    }

    @Test
    fun batchTimeDetectAndRestore_fixesModifyDateMtimeMediaStoreAndPreservesHdrGainmap(): Unit = runBlocking {
        assumeTrue("Requires Android 14+ (API 34+)", Build.VERSION.SDK_INT >= 34)
        val resolver = context.contentResolver
        val srcFile = File(context.cacheDir, "tp_restore_src.jpg")
        createBitmapJpeg(srcFile, 1000, 750)

        val expectedOrig = "2021:06:15 09:30:45"
        val offset = TimePreserve.formatExifOffset(
            TimePreserve.parseExifTimestampMillis(expectedOrig)!!,
        )
        val expectedMillis = TimePreserve.parseExifTimestampMillis(expectedOrig, offset)!!
        val srcExif = ExifInterface(srcFile.absolutePath)
        srcExif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, expectedOrig)
        srcExif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, offset)
        srcExif.saveAttributes()

        // 1) 生成带 Gainmap 的 Ultra HDR 压缩文件，然后故意把 ModifyDate/mtime/MediaStore 破坏为“当前时间”
        val cfg = CompressSettings(
            algo = CompressAlgo.BALANCED,
            dimAxis = DimAxis.LONG,
            dimTier = 0,
            quality = 85,
            hdrMode = HdrMode.ALGO_FAST,
        )
        val hdrRes = CompressionEngine.compressOne(context, Uri.fromFile(srcFile), cfg)
        val corruptedFile = File(context.cacheDir, "tp_corrupted_hdr.jpg")
        hdrRes.tempFile.copyTo(corruptedFile, overwrite = true)
        hdrRes.tempFile.delete()

        val wrongNow = System.currentTimeMillis()
        val wrongExifStr = TimePreserve.formatExifDateTime(wrongNow)
        com.imgzip.compressor.data.hdr.UltraHdrWriter.patchExifPreservingGainmap(corruptedFile) { f ->
            val e = ExifInterface(f.absolutePath)
            e.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, expectedOrig)
            // 模拟旧版本导出污染：ModifyDate 被覆写成当前系统时间，且缺少 DateTimeDigitized / OffsetTime
            e.setAttribute(ExifInterface.TAG_DATETIME, wrongExifStr)
            e.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, offset)
            e.saveAttributes()
        }

        var insertedCopyUri: Uri? = null
        try {
            val baseName = "tp_restore_sample_${System.currentTimeMillis()}"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "${baseName}_compressed_hdr.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TimePreserveTest")
                put(MediaStore.Images.Media.IS_PENDING, 1)
                // 故意写入错误的媒体库入库时间
                put(MediaStore.Images.Media.DATE_TAKEN, wrongNow)
            }
            insertedCopyUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            resolver.openOutputStream(insertedCopyUri, "w")!!.use { out ->
                corruptedFile.inputStream().use { it.copyTo(out) }
            }
            resolver.update(
                insertedCopyUri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null,
            )

            // 2) 通过批量检测通道发现问题（PROCESSED_ONLY 只扫描 _compressed* 图片）
            val (candidates, siblings) = MediaRepository.loadTimeRestoreCandidates(
                ctx = context,
                bucketIds = null,
                processedOnly = true,
            )
            val targetPhoto = candidates.firstOrNull { it.uri == insertedCopyUri }
            assertNotNull("Processed copy should be detected by loadTimeRestoreCandidates", targetPhoto)

            val audit = TimePreserve.inspectTimeState(
                ctx = context,
                photo = targetPhoto!!,
                siblingOriginal = siblings[targetPhoto.bucketId to baseName],
            )
            assertNotNull(audit)
            assertTrue("Should flag EXIF ModifyDate mismatch", audit!!.needsExifFix)
            assertTrue("Should flag physical mtime drift", audit.needsPhysicalFix)
            assertTrue("Should flag MediaStore DATE_TAKEN/MODIFIED drift", audit.needsMediaStoreFix)

            // 3) 执行三层时间还原并测试后台保活 Service 启停
            BatchKeepAliveService.startOrUpdate(context, "Testing KeepAlive", "1/1", 1, 1)
            val restored = MediaWriter.restoreTimestamps(context, audit)
            assertTrue("restoreTimestamps should succeed", restored)
            delay(250)
            BatchKeepAliveService.stop(context)

            // 4) 校验三层时间彻底还原 + Ultra HDR Gainmap 未破坏
            val diskPath = TimePreserve.queryMediaFilePath(context, insertedCopyUri)!!
            val diskFile = File(diskPath)
            assertTrue(
                "Disk mtime (${diskFile.lastModified()}) must match $expectedMillis",
                abs(diskFile.lastModified() - expectedMillis) <= 2000L,
            )
            val fixedExif = ExifInterface(diskPath)
            assertEquals(expectedOrig, fixedExif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
            assertEquals(expectedOrig, fixedExif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED))
            assertEquals(expectedOrig, fixedExif.getAttribute(ExifInterface.TAG_DATETIME))
            assertEquals(offset, fixedExif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL))
            assertEquals(offset, fixedExif.getAttribute(ExifInterface.TAG_OFFSET_TIME))

            val decodedHdr = BitmapFactory.decodeFile(diskPath)!!
            assertTrue("Ultra HDR Gainmap must remain intact after time restore", decodedHdr.hasGainmap())
            decodedHdr.recycle()

            resolver.query(
                insertedCopyUri,
                arrayOf(MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_MODIFIED),
                null,
                null,
            )?.use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(abs(c.getLong(0) - expectedMillis) <= 2000L)
                assertTrue(abs(c.getLong(1) - expectedMillis / 1000L) <= 2L)
            }

            // 5) 复检确认完全无异常
            val (afterCandidates, afterSiblings) = MediaRepository.loadTimeRestoreCandidates(
                ctx = context,
                bucketIds = null,
                processedOnly = true,
            )
            val afterPhoto = afterCandidates.first { it.uri == insertedCopyUri }
            val recheck = TimePreserve.inspectTimeState(context, afterPhoto, afterSiblings[afterPhoto.bucketId to baseName])!!
            assertFalse("Recheck after restore must report zero issues (exif=${recheck.needsExifFix}, phys=${recheck.needsPhysicalFix}, ms=${recheck.needsMediaStoreFix})", recheck.needsAnyFix)
        } finally {
            BatchKeepAliveService.stop(context)
            insertedCopyUri?.let { runCatching { resolver.delete(it, null, null) } }
            corruptedFile.delete()
            srcFile.delete()
        }
    }
}
