package com.swiftbrowser.core

/**
 * 3.0.11: a passwords file (CSV) in Google Password Manager's columns, for moving the passwords an
 * older Swift saved to Google ([write]). 3.2.5: Swift no longer brings passwords in. Plain Kotlin,
 * tested on the PC (PasswordsCsvTest).
 */
object PasswordsCsv {
    /** One password: the site it's for (its origin, as Swift kept them), the name and the password. */
    class Row(val origin: String, val username: String, val password: String)

    /**
     * 3.0.11: [rows] as Google Password Manager writes its passwords file ("Export passwords"):
     * name,url,username,password,note, a field in quotes when it holds a comma, a quote or a line
     * break. Google Password Manager, Chrome and Firefox bring it in.
     */
    fun write(rows: List<Row>): String = buildString {
        append("name,url,username,password,note\n")
        for (r in rows) {
            val name = try {
                java.net.URI(r.origin).host?.removePrefix("www.")
            } catch (_: Exception) {
                null
            } ?: r.origin
            append(field(name)).append(',').append(field("${r.origin}/")).append(',')
                .append(field(r.username)).append(',').append(field(r.password)).append(",\n")
        }
    }

    /** One field of [write]: quoted (its quotes written twice) when it must be, or starts or ends with a space. */
    private fun field(v: String): String =
        if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' } || v != v.trim()) "\"" + v.replace("\"", "\"\"") + "\"" else v
}
