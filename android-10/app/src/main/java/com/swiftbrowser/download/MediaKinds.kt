package com.swiftbrowser.download

import java.util.Locale

/** Videos and music by a file's ending: a download's Play, and a torrent's film. */
object MediaKinds {
    enum class Kind { VIDEO, AUDIO }

    private val VIDEOS = setOf("mp4", "m4v", "mkv", "webm", "3gp", "3g2", "mov", "ts", "m2ts", "mts", "avi", "flv", "mpg", "mpeg")
    private val SOUNDS = setOf("mp3", "m4a", "m4b", "aac", "ogg", "oga", "opus", "flac", "wav", "amr", "awb", "mka", "weba", "3ga")

    /** A video or music by the file's ending; null for anything else. */
    fun kindOf(name: String): Kind? = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        in VIDEOS -> Kind.VIDEO
        in SOUNDS -> Kind.AUDIO
        else -> null
    }

    fun isVideo(name: String): Boolean = kindOf(name) == Kind.VIDEO
}
