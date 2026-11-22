package com.swiftbrowser.download

import java.util.Locale

/** Documents by a file's name or type: a download's icon, its label ("PDF", "Word") and the Documents folder. */
object DocKinds {
    enum class Kind(val label: String, private val exts: String, private val mimes: String) {
        PDF("PDF", "pdf", "application/pdf"),
        WORD("Word", "docx docm dotx doc dot", "application/vnd.openxmlformats-officedocument.wordprocessingml.document application/msword"),
        SHEET("Excel", "xlsx xlsm xls xlsb csv tsv ods",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet application/vnd.ms-excel text/csv " +
                "text/comma-separated-values application/vnd.oasis.opendocument.spreadsheet"),
        SLIDES("PowerPoint", "pptx ppsx potx ppt pps",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation application/vnd.ms-powerpoint"),
        EPUB("E-book", "epub", "application/epub+zip"),
        ODT("Text document", "odt", "application/vnd.oasis.opendocument.text"),
        ODP("Presentation", "odp", "application/vnd.oasis.opendocument.presentation"),
        RTF("Rich text", "rtf", "application/rtf text/rtf"),
        TEXT("Text", "txt log md markdown json xml ini cfg yaml yml srt vtt sub", "text/plain text/markdown application/json text/xml"),
        ZIP("ZIP", "zip", "application/zip application/x-zip-compressed");

        val extensions: List<String> = exts.split(' ')
        val mimeTypes: List<String> = mimes.split(' ')
    }

    /** A document by the file's name (its extension) or else its type; null for anything else. */
    fun kindOf(name: String?, mime: String?): Kind? {
        val ext = name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
        if (ext.isNotEmpty()) Kind.entries.firstOrNull { ext in it.extensions }?.let { return it }
        val m = mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) ?: return null
        return Kind.entries.firstOrNull { m in it.mimeTypes }
    }
}
