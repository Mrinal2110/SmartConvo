package com.folenzo.app.ui

import com.folenzo.app.engine.DocFormat

/** A file's type as shown in lists and on its square. */
internal fun formatTag(f: DocFormat): String = when (f) {
    DocFormat.PDF -> "PDF"; DocFormat.DOCX -> "DOC"; DocFormat.TXT -> "TXT"; DocFormat.XLSX -> "XLS"; DocFormat.PPTX -> "PPT"
    DocFormat.ODT -> "ODT"; DocFormat.ODS -> "ODS"; DocFormat.ODP -> "ODP"; DocFormat.EPUB -> "EPUB"
    DocFormat.RTF -> "RTF"; DocFormat.DOC -> "DOC"; DocFormat.XLS -> "XLS"; DocFormat.PPT -> "PPT"
}

/** "12 pages", "3 sheets", "1 slide", "8 chapters". */
internal fun partCount(f: DocFormat, n: Int): String = if (n == 1) "1 ${partWord(f)}" else "$n ${partWord(f)}s"

/** "Page 3", "Slide 3", "Sheet 3", "Chapter 3". */
internal fun partLabel(f: DocFormat, n: Int): String = "${partWord(f).replaceFirstChar { it.uppercase() }} $n"

private fun partWord(f: DocFormat) = when (f) {
    DocFormat.XLSX, DocFormat.XLS, DocFormat.ODS -> "sheet"; DocFormat.PPTX, DocFormat.PPT, DocFormat.ODP -> "slide"; DocFormat.EPUB -> "chapter"; else -> "page"
}

internal fun countLabel(n: Int) = if (n == 1) "1 file" else "$n files"
