package com.universestudent.photo

import android.content.Context
import android.graphics.Rect
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

/** One line of text found in a photo, with where it sits in the image. */
data class TextLine(val text: String, val box: Rect) {
    val cx get() = box.exactCenterX()
    val cy get() = box.exactCenterY()
}

/**
 * Reads text from a photo with ML Kit on the phone. Nothing is uploaded. The bundled model reads
 * Latin letters (so English, Slovak, German, Croatian… but not Cyrillic or Greek).
 */
object PhotoText {
    /** Languages whose own script the recogniser can't read. */
    val unsupportedScript = setOf("bg", "mk", "el")

    suspend fun lines(ctx: Context, uri: Uri): List<TextLine> {
        val image = InputImage.fromFilePath(ctx, uri)
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val result = client.process(image).await()
            return result.textBlocks.flatMap { b -> b.lines }.mapNotNull { l ->
                val box = l.boundingBox ?: return@mapNotNull null
                l.text.trim().takeIf { it.isNotEmpty() }?.let { TextLine(it, box) }
            }
        } finally {
            client.close()
        }
    }

    /**
     * Single words with their boxes. Tables need this: the recogniser happily joins neighbouring
     * cells ("TDK MAT PRO") into one line, but each word keeps its own position and size.
     */
    suspend fun words(ctx: Context, uri: Uri): List<TextLine> {
        val image = InputImage.fromFilePath(ctx, uri)
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val result = client.process(image).await()
            return result.textBlocks.flatMap { b -> b.lines }.flatMap { l -> l.elements }.mapNotNull { e ->
                val box = e.boundingBox ?: return@mapNotNull null
                e.text.trim().takeIf { it.isNotEmpty() }?.let { TextLine(it, box) }
            }
        } finally {
            client.close()
        }
    }

    /** Plain text in reading order: blocks top to bottom, lines inside each block. */
    suspend fun plain(ctx: Context, uri: Uri): String {
        val image = InputImage.fromFilePath(ctx, uri)
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val result = client.process(image).await()
            return result.textBlocks
                .sortedWith(compareBy({ (it.boundingBox?.top ?: 0) / 40 }, { it.boundingBox?.left ?: 0 }))
                .joinToString("\n\n") { b -> b.lines.joinToString(" ") { it.text } }
                .trim()
        } finally {
            client.close()
        }
    }

    /**
     * Groups lines into visual rows (same height on the page), each sorted left to right. Works
     * for tables: one row of a timetable or one medicine on a plan becomes one entry.
     */
    fun rows(lines: List<TextLine>): List<List<TextLine>> {
        val sorted = lines.sortedBy { it.cy }
        val rows = mutableListOf<MutableList<TextLine>>()
        for (l in sorted) {
            val row = rows.lastOrNull()
            val h = l.box.height().coerceAtLeast(1)
            if (row != null && kotlin.math.abs(row.map { it.cy }.average() - l.cy) < h * 0.6) row += l else rows += mutableListOf(l)
        }
        return rows.map { r -> r.sortedBy { it.box.left } }
    }

    /** Rows rendered as text with " | " between cells, for the on-device AI. */
    fun table(lines: List<TextLine>): String = rows(lines).joinToString("\n") { r -> r.joinToString(" | ") { it.text } }
}
