package com.imgzip.compressor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.time.ZoneOffset

class TimePreserveTest {

    @Test
    fun parseAndFormatExifTimestamp_respectsOffsetAndSubsec() {
        val msPlus8 = TimePreserve.parseExifTimestampMillis(
            dateTimeStr = "2021:06:15 09:30:45",
            offsetStr = "+08:00",
            subSecStr = "32",
        )
        assertNotNull(msPlus8)
        val expected = 1623720645320L // 2021-06-15T09:30:45.320+08:00 (01:30:45.320Z)
        assertEquals(expected, msPlus8!!)

        val msUtc = TimePreserve.parseExifTimestampMillis(
            dateTimeStr = "2021-06-15 01:30:45",
            offsetStr = "Z",
        )
        assertEquals(1623720645000L, msUtc)

        assertEquals("2021:06:15 09:30:45", TimePreserve.formatExifDateTime(expected, ZoneOffset.of("+08:00")))
        assertEquals("+08:00", TimePreserve.formatExifOffset(expected, ZoneOffset.of("+08:00")))
        assertEquals("+00:00", TimePreserve.formatExifOffset(expected, ZoneOffset.UTC))
        assertEquals("2021:06:15 09:30:45", TimePreserve.formatExifDateTime(expected, ZoneId.of("Asia/Shanghai")))
    }

    @Test
    fun applyFileTimestamps_alignsPhysicalMtime() {
        val temp = Files.createTempFile("time_preserve_test", ".jpg").toFile()
        try {
            temp.writeBytes(byteArrayOf(1, 2, 3, 4))
            val targetMillis = 1646893200000L // 2022-03-10T06:20:00Z
            assertTrue(TimePreserve.applyFileTimestamps(temp.absolutePath, targetMillis))
            val actual = File(temp.absolutePath).lastModified()
            assertTrue("Expected mtime close to $targetMillis, got $actual", kotlin.math.abs(actual - targetMillis) <= 1000L)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun dimensionTiers_include5300_6000_7680_andKeepDefaultIndices() {
        assertEquals(listOf(0, 1920, 2560, 3200, 3840, 5300, 6000, 7680), CompressSettings.LONG_TIERS)
        assertEquals(listOf("原尺寸", "1920", "2560", "3200", "3840", "5300", "6000", "7680"), CompressSettings.LONG_TIER_LABELS)

        assertEquals(
            listOf(0, 1080, 1440, 2160, 2560, 2880, 3000, 3200, 4096, 5000, 5300, 6000, 7680),
            CompressSettings.SHORT_TIERS,
        )
        assertEquals(CompressSettings.SHORT_TIERS.size, CompressSettings.SHORT_TIER_LABELS.size)

        val defaults = CompressSettings()
        assertEquals(2560, CompressSettings.LONG_TIERS[defaults.dimTier])
        assertEquals(2560, CompressSettings.SHORT_TIERS[defaults.dimTierShort])
    }

    @Test
    fun normalizeExifOffset_handlesUtcOffsetsAndFallbacks() {
        val sampleMillis = 1623720645000L
        assertEquals("+00:00", TimePreserve.normalizeExifOffset("Z", sampleMillis))
        assertEquals("+09:00", TimePreserve.normalizeExifOffset("+09:00", sampleMillis))
        val fallback = TimePreserve.normalizeExifOffset(null, sampleMillis)
        assertTrue("Expected valid ±HH:MM offset, got $fallback", Regex("""^[+-]\d{2}:\d{2}$""").matches(fallback))
    }
}
