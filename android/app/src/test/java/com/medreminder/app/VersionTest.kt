package com.medreminder.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 版本比较的单元测试。
 *
 * 刻意不用 Robolectric：Version 是纯逻辑，这里跑得比模拟环境快得多，
 * 本机也能直接 `gradle testDebugUnitTest --tests *Version*` 验证。
 */
class VersionTest {

    @Test
    fun `位宽不同时按补零比较`() {
        assertTrue(Version.isNewer("1.8", "1.7"))
        assertTrue(Version.isNewer("1.7.1", "1.7"))
        assertFalse(Version.isNewer("1.7", "1.7.0"))
        assertFalse(Version.isNewer("1.7.0", "1.7"))
    }

    @Test
    fun `小数位按数值比较而不是字典序`() {
        // 字典序会误判成 "9" > "10"
        assertTrue(Version.isNewer("1.10", "1.9"))
        assertFalse(Version.isNewer("1.9", "1.10"))
        assertTrue(Version.isNewer("2.0", "1.99"))
    }

    @Test
    fun `v 前缀与后缀不影响比较`() {
        assertTrue(Version.isNewer("v1.8", "1.7"))
        assertTrue(Version.isNewer("v1.8", "v1.7"))
        assertFalse(Version.isNewer("v1.7", "1.7"))
        // 形如 1.8.0-beta 的 tag 只取数字段
        assertTrue(Version.isNewer("1.8.0-beta", "1.7"))
    }

    @Test
    fun `相同版本不算更新`() {
        assertFalse(Version.isNewer("1.7", "1.7"))
        assertFalse(Version.isNewer("v1.7", "v1.7"))
    }

    @Test
    fun `解析异常时不抛异常`() {
        assertEquals(listOf(0), Version.parts("abc"))
        assertEquals(listOf(1, 0), Version.parts("1.x"))
        assertFalse(Version.isNewer("", "1.7"))
    }
}
