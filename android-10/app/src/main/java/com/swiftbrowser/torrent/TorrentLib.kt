package com.swiftbrowser.torrent

import android.content.Context
import com.swiftbrowser.core.L
import java.io.File
import java.io.IOException

/**
 * Swift for Android 10: libtorrent's native library (14-16 MB) is kept compressed in the APK, as an
 * asset (app/build.gradle.kts), not among the native libraries, which are stored uncompressed: the
 * APK is about 9 MB smaller for something many never use. It is unpacked into Swift's own storage the
 * first time torrents are used (and again after an update), and libtorrent4j loads it from there
 * (its "libtorrent4j.jni.path"). [ensure] must run before any of libtorrent's classes is touched.
 */
object TorrentLib {
    private const val ASSET = "torrent/libtorrent4j.bin"

    @Volatile private var ready = false

    /** Whether libtorrent can be used: its library unpacked (blocking, the first time: a file of 14-16 MB). */
    @Synchronized
    fun ensure(ctx: Context): Boolean {
        if (ready) return true
        val app = ctx.applicationContext
        val dir = File(app.noBackupFilesDir, "torrent-lib")
        val stamp = try {
            app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
        } catch (_: Exception) {
            0L
        }
        val file = File(dir, "libtorrent4j-$stamp.so")
        try {
            if (!file.isFile) {
                // A copy from before an update goes.
                dir.mkdirs()
                dir.listFiles()?.forEach { it.delete() }
                val tmp = File(dir, "unpacking.tmp")
                app.assets.open(ASSET).use { input -> tmp.outputStream().use { input.copyTo(it, 256 * 1024) } }
                if (!tmp.renameTo(file)) throw IOException("Couldn't name the unpacked library")
                // Code loaded from a file must be read-only on newer Android versions.
                file.setReadOnly()
            }
            System.setProperty("libtorrent4j.jni.path", file.path)
            ready = true
        } catch (e: Exception) {
            L.w("Torrents: libtorrent's library couldn't be unpacked", e)
        }
        return ready
    }
}
