package com.swiftbrowser.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PasswordsCsvTest {
    /** 3.0.11: the file for Google has Google's columns; 3.2.5: checked as written (Swift no longer reads one). */
    @Test
    fun theFileForGoogleIsWrittenInGooglesColumns() {
        val rows = listOf(
            PasswordsCsv.Row("https://example.com", "alice", "s3cret"),
            PasswordsCsv.Row("https://accounts.test", "bob, the builder", "pa\"ss,word"),
            PasswordsCsv.Row("https://m.example.org:8443", "carol", "line one\nline two"),
            PasswordsCsv.Row("http://plain.test", "", "\"starts with a quote"),
            PasswordsCsv.Row("https://www.urdu.test", "علی", " spaces around "),
        )
        val expected = "name,url,username,password,note\n" +
            "example.com,https://example.com/,alice,s3cret,\n" +
            "accounts.test,https://accounts.test/,\"bob, the builder\",\"pa\"\"ss,word\",\n" +
            "m.example.org,https://m.example.org:8443/,carol,\"line one\nline two\",\n" +
            "plain.test,http://plain.test/,,\"\"\"starts with a quote\",\n" +
            // The site's name without "www.", as Google writes it.
            "urdu.test,https://www.urdu.test/,علی,\" spaces around \",\n"
        assertEquals(expected, PasswordsCsv.write(rows))
    }

    @Test
    fun noPasswordsIsTheHeaderOnly() {
        assertEquals("name,url,username,password,note\n", PasswordsCsv.write(emptyList()))
    }
}
