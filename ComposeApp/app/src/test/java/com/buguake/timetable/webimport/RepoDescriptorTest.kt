package com.buguake.timetable.webimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 仓库输入解析与预置顺序的契约测试。 */
class RepoDescriptorTest {

    @Test
    fun parseOwnerName() {
        assertEquals(
            RepoDescriptor("salt-fishes", "shiguang_warehouse"),
            RepoDescriptor.fromInput("salt-fishes/shiguang_warehouse"),
        )
    }

    @Test
    fun parseGithubUrl() {
        assertEquals(
            RepoDescriptor("salt-fishes", "shiguang_warehouse"),
            RepoDescriptor.fromInput("https://github.com/salt-fishes/shiguang_warehouse"),
        )
        assertEquals(
            RepoDescriptor("a.b-c", "repo_name"),
            RepoDescriptor.fromInput("https://github.com/a.b-c/repo_name.git/tree/main"),
        )
    }

    @Test
    fun rejectInvalid() {
        assertNull(RepoDescriptor.fromInput(""))
        assertNull(RepoDescriptor.fromInput("just-a-name"))
        assertNull(RepoDescriptor.fromInput("https://github.com/onlyowner"))
        assertNull(RepoDescriptor.fromInput("bad space/name"))
        assertNull(RepoDescriptor.fromInput("owner/坏名字"))
    }

    @Test
    fun presetsOrderOfficialFirst() {
        // v1.6 起默认导入源 = 拾光官方上游（预置第一位），本项目镜像为备用源
        assertEquals(RepoDescriptor.OFFICIAL, RepoDescriptor.PRESETS.first())
        assertEquals("ShiGuangSchedule_shiguang_warehouse", RepoDescriptor.OFFICIAL.id)
        assertEquals("salt-fishes_shiguang_warehouse", RepoDescriptor.OURS.id)
    }

    @Test
    fun presetRepoFallsBackToSelfHostedMirrorBeforeRaw() {
        val urls = repoCandidateUrls(RepoDescriptor.OFFICIAL, "main", "resources/a/b.js")
        assertEquals(3, urls.size)
        assertTrue(urls[0].startsWith("https://cdn.jsdelivr.net/gh/ShiGuangSchedule/shiguang_warehouse@main/"))
        assertEquals(
            "https://schedule.saltfish.top/repo/ShiGuangSchedule/shiguang_warehouse/main/resources/a/b.js",
            urls[1],
        )
        assertTrue(urls[2].startsWith("https://raw.githubusercontent.com/ShiGuangSchedule/shiguang_warehouse/main/"))
    }

    @Test
    fun customRepoHasNoSelfHostedMirror() {
        val urls = repoCandidateUrls(RepoDescriptor("someone", "repo"), "main", "x.js")
        assertEquals(2, urls.size)
        assertTrue(urls.none { it.contains("schedule.saltfish.top") })
    }

    @Test
    fun newerVersionIdComparesTimePrefix() {
        // 拾光索引 version_id 形如 TIME_yyyyMMddHHmmss_SSS，按字典序即时间序
        assertTrue(isNewerVersionId("TIME_20261223073455_854", "TIME_20261213185423_535"))
        assertTrue(isNewerVersionId("TIME_20261223073455_854", null))
        assertTrue(isNewerVersionId("TIME_20261223073455_854", ""))
        assertTrue(!isNewerVersionId("TIME_20261213185423_535", "TIME_20261223073455_854"))
        assertTrue(!isNewerVersionId("TIME_20261223073455_854", "TIME_20261223073455_854"))
        assertTrue(!isNewerVersionId("", "TIME_20261223073455_854"))
    }
}
