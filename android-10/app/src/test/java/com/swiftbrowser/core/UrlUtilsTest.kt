package com.swiftbrowser.core

import org.junit.Assert.assertEquals
import org.junit.Test

class UrlUtilsTest {
    @Test
    fun fileNamesLoseHiddenDirectionCharacters() {
        // "report<RLO>fdp.apk" would show as "reportkpa.pdf".
        assertEquals("reportfdp.apk", UrlUtils.sanitizeFileName("report‮fdp.apk"))
        assertEquals("a b.txt", UrlUtils.sanitizeFileName("a​ b﻿.txt"))
    }

    @Test
    fun fileNamesCantLeaveTheirFolder() {
        assertEquals("_.._etc_passwd", UrlUtils.sanitizeFileName("/../etc/passwd"))
        assertEquals("download", UrlUtils.sanitizeFileName(" .. "))
    }

    @Test
    fun fileNamesFromContentDisposition() {
        // As the engine hands them over (GeckoView 160): the name it checked, quoted, ";" and all.
        assertEquals("a;b.pdf", UrlUtils.fileName("https://x.test/d", "attachment; filename=\"a;b.pdf\"", null))
        assertEquals("r\u00e9sum\u00e9.pdf", UrlUtils.fileName("https://x.test/d", "attachment; filename=\"r\u00e9sum\u00e9.pdf\"", null))
        // As servers send them.
        assertEquals("plain.zip", UrlUtils.fileName("https://x.test/d", "attachment; filename=plain.zip; size=3", null))
        assertEquals("r\u00e9.pdf", UrlUtils.fileName("https://x.test/d", "attachment; filename*=UTF-8''r%C3%A9.pdf", null))
    }
}
