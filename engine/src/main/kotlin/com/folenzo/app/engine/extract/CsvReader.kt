package com.folenzo.app.engine.extract

import com.folenzo.app.engine.DocFormat
import com.folenzo.app.engine.ExtractedDocument

/**
 * Lab (slice 2): comma- or tab-separated files read as one table, with quoted cells ("Nair, Priya"),
 * quotes doubled inside them and line breaks inside quotes. The separator is the one that splits the
 * first lines into the same number of cells most often (comma, semicolon, tab or pipe).
 */
object CsvReader {
    fun isCsv(fileName: String) = fileName.lowercase().let { it.endsWith(".csv") || it.endsWith(".tsv") }

    fun extract(fileName: String, bytes: ByteArray): ExtractedDocument {
        var text = String(bytes, Charsets.UTF_8).removePrefix("﻿")
        if (text.isBlank()) throw ImportException("The file is empty.")
        val sep = separator(text, fileName)
        val rows = parse(text, sep).map { r -> r.map { it.replace(' ', ' ').trim() } }
        val title = fileName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
        val blocks = mutableListOf<com.folenzo.app.engine.Block>()
        OfficeReaders.tableBlocks(title, rows, 0, null, blocks)
        if (blocks.isEmpty()) throw ImportException("This file contains no readable text.")
        return ExtractedDocument(fileName, DocFormat.TXT, blocks.mapIndexed { i, b -> b.copy(ordinal = i) })
    }

    private fun separator(text: String, fileName: String): Char {
        if (fileName.lowercase().endsWith(".tsv")) return '\t'
        val sample = text.lineSequence().filter { it.isNotBlank() }.take(20).joinToString("\n")
        return listOf(',', ';', '\t', '|').maxByOrNull { c ->
            val widths = parse(sample, c).map { it.size }.filter { it > 1 }
            if (widths.isEmpty()) 0 else widths.groupingBy { it }.eachCount().maxOf { it.value } * 10 + widths.max()
        } ?: ','
    }

    fun parse(text: String, sep: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' && (quoted || cell.isBlank()) -> { if (!quoted) cell.setLength(0); quoted = !quoted }
                !quoted && c == sep -> { row += cell.toString(); cell.setLength(0) }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row += cell.toString(); cell.setLength(0)
                    if (row.any { it.isNotBlank() }) rows += row
                    row = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        row += cell.toString()
        if (row.any { it.isNotBlank() }) rows += row
        return rows
    }
}
