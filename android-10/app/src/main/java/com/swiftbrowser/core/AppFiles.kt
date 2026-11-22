package com.swiftbrowser.core

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Swift's own private storage (3.0): its data folder holds saved sign-ins and the engine's profile
 * with every site's cookies, and files Swift shares go out as content:// links ([shareUri]).
 */
object AppFiles {

    /** True for a file in Swift's data folder (/data/data/<package> and its other names). */
    fun isPrivate(ctx: Context, file: File): Boolean {
        val path = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        val roots = listOfNotNull(
            ctx.applicationInfo.dataDir,
            runCatching { File(ctx.applicationInfo.dataDir).canonicalPath }.getOrNull(),
            "/data/data/${ctx.packageName}",
            "/data/user/0/${ctx.packageName}",
        )
        return roots.any { path == it || path.startsWith("$it/") }
    }

    /**
     * A content:// link another app may read, for one of Swift's files (2.6). Android refuses
     * file:// links; a file in no folder Swift shares from (an SD card's other folders) is copied
     * into the cache first. Null when even that fails.
     */
    fun shareUri(ctx: Context, file: File): Uri? {
        val authority = ctx.packageName + ".files"
        try {
            return FileProvider.getUriForFile(ctx, authority, file)
        } catch (_: Exception) {
        }
        // A copy only for files of a sensible size (a film on a memory card isn't copied).
        if (file.length() > 100L * 1_048_576) return null
        return try {
            val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val copy = File(dir, file.name)
            file.copyTo(copy, overwrite = true)
            FileProvider.getUriForFile(ctx, authority, copy)
        } catch (e: Exception) {
            L.w("Couldn't share the file", e)
            null
        }
    }
}
