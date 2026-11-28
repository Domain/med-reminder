package com.medreminder.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/**
 * 只暴露更新用的 APK 给系统安装器。
 *
 * 没有引入 AndroidX，所以用不了 FileProvider，这里自己实现一个最小可用的：
 * file:// 形式的 URI 在 Android 7+ 会直接抛 FileUriExposedException，
 * 必须走 content:// 并授予临时读权限。
 */
class UpdateFileProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "com.medreminder.app.update"

        /** APK 放在私有缓存里，装完就被系统清掉也不影响 */
        fun apkDir(ctx: Context): File =
            File(ctx.cacheDir, "update").apply { if (!exists()) mkdirs() }

        fun uriFor(file: File): Uri = Uri.parse("content://$AUTHORITY/${file.name}")
    }

    private fun resolve(uri: Uri): File? {
        val ctx = context ?: return null
        var name = uri.lastPathSegment ?: return null
        name = File(name).name                      // 只取文件名，杜绝 ../ 穿越
        if (!name.endsWith(".apk", ignoreCase = true)) return null
        val f = File(apkDir(ctx), name)
        return if (f.exists() && f.length() > 0) f else null
    }

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val f = resolve(uri) ?: return null
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val f = resolve(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val c = MatrixCursor(cols, 1)
        val row = arrayOfNulls<Any>(cols.size)
        cols.forEachIndexed { i, col ->
            row[i] = when (col) {
                OpenableColumns.DISPLAY_NAME -> f.name
                OpenableColumns.SIZE -> f.length()
                else -> null
            }
        }
        c.addRow(row)
        return c
    }

    override fun getType(uri: Uri): String = "application/vnd.android.package-archive"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
