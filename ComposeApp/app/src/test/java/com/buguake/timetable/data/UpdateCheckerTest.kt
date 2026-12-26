package com.buguake.timetable.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/** 自有更新源：清单解析、versionCode 比较、异常分型、SHA-256 校验。 */
class UpdateCheckerTest {

    private fun manifest(
        versionCode: Int = 12,
        versionName: String = "1.7",
        apkUrl: String = "https://schedule.saltfish.top/downloads/buguake-v1.7.apk",
        sha256: String = "abc123",
        size: Long = 2_600_000,
        notes: String = "修复若干问题",
    ): String = """
        {
          "versionCode": $versionCode,
          "versionName": "$versionName",
          "apkUrl": "$apkUrl",
          "sha256": "$sha256",
          "size": $size,
          "notes": "$notes"
        }
    """.trimIndent()

    @Test
    fun `newer versionCode returns full update info`() {
        val info = UpdateChecker.check(currentVersionCode = 11) { 200 to manifest() }

        requireNotNull(info)
        assertEquals(12, info.versionCode)
        assertEquals("1.7", info.version)
        assertEquals("https://schedule.saltfish.top/downloads/buguake-v1.7.apk", info.apkUrl)
        assertEquals("abc123", info.sha256)
        assertEquals(2_600_000L, info.size)
        assertEquals("修复若干问题", info.notes)
    }

    @Test
    fun `versionName leading v is stripped`() {
        val info = UpdateChecker.check(11) { 200 to manifest(versionName = "v1.7.1") }
        assertEquals("1.7.1", info?.version)
    }

    @Test
    fun `same or older versionCode means up to date`() {
        assertNull(UpdateChecker.check(12) { 200 to manifest(versionCode = 12) })
        assertNull(UpdateChecker.check(12) { 200 to manifest(versionCode = 11) })
    }

    @Test
    fun `404 is reported as a clear error`() {
        val e = assertThrows(IOException::class.java) {
            UpdateChecker.check(11) { 404 to "" }
        }
        assertTrue(e.message!!.contains("404"))
    }

    @Test
    fun `malformed json is reported as parse failure`() {
        val e = assertThrows(IOException::class.java) {
            UpdateChecker.check(11) { 200 to "<html>502</html>" }
        }
        assertTrue(e.message!!.contains("解析失败"))
    }

    @Test
    fun `incomplete manifest is rejected instead of silently up to date`() {
        val e = assertThrows(IOException::class.java) {
            UpdateChecker.check(11) { 200 to """{"versionCode":12,"versionName":""}""" }
        }
        assertTrue(e.message!!.contains("字段不完整"))
    }

    @Test
    fun `sha256 of a known content matches`() {
        val file = File.createTempFile("update", ".bin")
        try {
            file.writeText("hello")
            assertEquals(
                "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
                UpdateDownloader.sha256Hex(file),
            )
            assertTrue(UpdateDownloader.verify(file, "2CF24DBA5FB0A30E26E83B2AC5B9E29E1B161E5C1FA7425E73043362938B9824"))
            assertTrue(UpdateDownloader.verify(file, ""))  // 清单未给 sha256：跳过校验
            assertTrue(!UpdateDownloader.verify(file, "deadbeef"))
        } finally {
            file.delete()
        }
    }
}
