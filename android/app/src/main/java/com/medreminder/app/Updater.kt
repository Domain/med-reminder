package com.medreminder.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 自更新：查 GitHub Releases → 下载 APK → 交给系统安装器。
 *
 * 只用 framework 的 HttpURLConnection，不引第三方网络库；
 * 所有对外回调都切回主线程，调用方可以直接动 UI。
 */
object Updater {

    const val REPO = "Domain/med-reminder"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val UA = "Med-Reminder-Android"

    private const val PREF = "update"
    private const val KEY_LAST = "last_check"

    /** 自动检查的最小间隔：6 小时 */
    private const val AUTO_GAP_MS = 6 * 3600_000L

    private val main = Handler(Looper.getMainLooper())

    data class Release(
        val version: String,      // 1.7（去掉 v 前缀）
        val tag: String,          // v1.7
        val apkUrl: String,
        val apkSize: Long,
        val notes: String
    )

    class Result(val release: Release?, val error: String?) {
        val ok: Boolean get() = release != null
    }

    /* ---------------- 版本号 ---------------- */

    fun currentVersion(ctx: Context): String = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"
    }.getOrDefault("0")

    /** 语义化比较：1.10 > 1.9，1.7 == 1.7.0 */
    fun isNewer(latest: String, current: String): Boolean = Version.isNewer(latest, current)

    /* ---------------- 查询 ---------------- */

    fun shouldAutoCheck(ctx: Context): Boolean {
        val last = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getLong(KEY_LAST, 0L)
        return System.currentTimeMillis() - last >= AUTO_GAP_MS
    }

    fun markChecked(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST, System.currentTimeMillis()).apply()
    }

    /** 拉最新 Release；回调在主线程 */
    fun check(ctx: Context, cb: (Result) -> Unit) {
        Thread {
            var out = Result(null, "未知错误")
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(API).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", UA)
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                val code = conn.responseCode
                out = when {
                    // 未认证的 GitHub API 每小时 60 次，超了就 403
                    code == 403 -> Result(null, "GitHub 访问太频繁，请稍后再试")
                    code == 404 -> Result(null, "仓库或 Release 不存在")
                    code != 200 -> Result(null, "GitHub 返回 HTTP $code")
                    else -> parse(conn.inputStream.bufferedReader().use { it.readText() })
                }
            } catch (e: Exception) {
                out = Result(null, e.message?.takeIf { it.isNotBlank() } ?: "网络不可用")
            } finally {
                runCatching { conn?.disconnect() }
            }
            val r = out
            main.post { cb(r) }
        }.start()
    }

    private fun parse(body: String): Result {
        val o = runCatching { JSONObject(body) }.getOrNull()
            ?: return Result(null, "返回内容不是有效 JSON")
        val tag = o.optString("tag_name", "").trim()
        if (tag.isEmpty()) return Result(null, "Release 没有版本号")

        var url = ""
        var size = 0L
        val assets = o.optJSONArray("assets") ?: JSONArray()
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
                url = a.optString("browser_download_url")
                size = a.optLong("size")
                break
            }
        }
        if (url.isEmpty()) return Result(null, "这个版本没有 APK 附件")

        return Result(
            Release(
                version = tag.removePrefix("v").removePrefix("V"),
                tag = tag,
                apkUrl = url,
                apkSize = size,
                notes = o.optString("body", "").trim()
            ),
            null
        )
    }

    /* ---------------- 下载 ---------------- */

    /** 目标文件；已存在且大小对得上就直接复用，省一次流量 */
    fun apkFile(ctx: Context, version: String): File =
        File(UpdateFileProvider.apkDir(ctx), "med-reminder-$version.apk")

    fun download(ctx: Context, rel: Release, onProgress: (Int) -> Unit, cb: (File?, String?) -> Unit) {
        val app = ctx.applicationContext
        val target = apkFile(app, rel.version)
        val cached = target.exists() && target.length() > 0 &&
                (rel.apkSize <= 0 || target.length() == rel.apkSize)
        if (cached) {
            main.post { onProgress(100); cb(target, null) }
            return
        }

        Thread {
            var err: String? = null
            var done = false
            var conn: HttpURLConnection? = null
            val dir = UpdateFileProvider.apkDir(app)
            val tmp = File(dir, "download.tmp")
            try {
                conn = (URL(rel.apkUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true      // Release 资产会 302 到 objects.githubusercontent.com
                    setRequestProperty("User-Agent", UA)
                    setRequestProperty("Accept", "application/octet-stream")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    err = "下载失败，HTTP $code"
                } else {
                    val total = conn.contentLengthLong.takeIf { it > 0 } ?: rel.apkSize
                    conn.inputStream.use { input ->
                        FileOutputStream(tmp).use { output ->
                            val buf = ByteArray(64 * 1024)
                            var got = 0L
                            var lastPct = -1
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                got += n
                                val pct = if (total > 0) ((got * 100) / total).toInt() else 0
                                if (pct != lastPct) {
                                    lastPct = pct
                                    val p = pct.coerceIn(0, 100)
                                    main.post { onProgress(p) }
                                }
                            }
                            output.flush()
                        }
                    }
                    if (tmp.length() <= 0L) {
                        err = "下载到的文件是空的"
                    } else {
                        if (target.exists()) target.delete()
                        done = tmp.renameTo(target)
                        if (!done) {
                            runCatching { tmp.copyTo(target, overwrite = true) }.onSuccess {
                                tmp.delete(); done = true
                            }.onFailure { err = "写入文件失败" }
                        }
                    }
                }
            } catch (e: Exception) {
                err = e.message?.takeIf { it.isNotBlank() } ?: "下载中断"
            } finally {
                runCatching { conn?.disconnect() }
                if (!done) runCatching { tmp.delete() }
            }
            val f = if (done) target else null
            val e = err
            main.post { cb(f, e) }
        }.start()
    }

    /* ---------------- 安装 ---------------- */

    /**
     * 拉起系统安装器。
     * @return null 表示已经发起安装；否则是给用户看的提示文案
     */
    fun install(ctx: Context, file: File): String? {
        verify(ctx, file)?.let { return it }

        if (!ctx.packageManager.canRequestPackageInstalls()) {
            runCatching {
                ctx.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${ctx.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return "请在设置里允许「安装未知应用」，返回后再点一次更新"
        }

        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(UpdateFileProvider.uriFor(file), "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { ctx.startActivity(i); null }
            .getOrElse { "无法启动安装器：${it.message}" }
    }

    /** 下载完再校验一次，防止拿到别人的包或错版本 */
    private fun verify(ctx: Context, f: File): String? {
        if (!f.exists() || f.length() <= 0L) return "安装包不存在，请重新下载"
        @Suppress("DEPRECATION")
        val info = ctx.packageManager.getPackageArchiveInfo(f.absolutePath, 0)
            ?: return "安装包无法解析，可能下载不完整"
        if (info.packageName != ctx.packageName) return "安装包不是本应用，已阻止安装"
        val vn = info.versionName ?: ""
        if (!isNewer(vn, currentVersion(ctx))) return "安装包版本（$vn）不比当前新"
        return null
    }
}
