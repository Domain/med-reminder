package com.medreminder.app

/**
 * 版本号比较。
 *
 * 单独拆出来是因为它是不碰 Android 的纯逻辑：Updater 这个 object 一初始化就会
 * 建主线程 Handler，纯 JUnit 测试引用不了，而版本比较恰恰是最该被反复验证的部分。
 */
object Version {

    /** "v1.7" / "1.7.1" → [1, 7] / [1, 7, 1]，非法段按 0 处理 */
    fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V")
            .split('.')
            .map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    /** 语义化比较：1.10 > 1.9，1.7 == 1.7.0，2.0 > 1.99 */
    fun isNewer(latest: String, current: String): Boolean {
        val a = parts(latest)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
