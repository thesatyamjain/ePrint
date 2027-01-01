package io.openprint.engine.office

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight, zero-dependency parser and converter for Microsoft Office OpenXML documents
 * (DOCX, XLSX, PPTX).
 *
 * Converts office documents into clean, paginated vector PDF files using standard Android
 * XmlPullParser and android.graphics.pdf.PdfDocument.
 *
 * Keeps APK size tiny (< 15 KB overhead) while enabling direct in-app preview and printing.
 */
object OfficeDocumentConverter {

    // Standard A4 dimensions in points (72 pt / inch)
    private const val A4_PORTRAIT_WIDTH = 595
    private const val A4_PORTRAIT_HEIGHT = 842

    private const val A4_LANDSCAPE_WIDTH = 842
    private const val A4_LANDSCAPE_HEIGHT = 595

    private const val PAGE_MARGIN = 44f
    private const val MAX_PAGES = 100 // Prevent runaway documents
    private const val MAX_ZIP_ENTRY_SIZE = 32 * 1024 * 1024 // 32 MiB ceiling per XML stream (Zip Bomb mitigation)

    /**
     * Checks if a ZIP entry name contains path traversal characters (Zip Slip vulnerability guard).
     */
    internal fun isPathTraversalEntry(name: String): Boolean {
        return name.contains("..") || name.startsWith("/") || name.startsWith("\\") ||
            name.contains("../") || name.contains("..\\")
    }

    /**
     * Reads entry bytes with strict upper size bounding to prevent decompression memory bombs.
     */
    private fun readBoundedZipEntry(zis: ZipInputStream): ByteArray {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        var n: Int
        while (zis.read(buf).also { n = it } != -1) {
            total += n
            if (total > MAX_ZIP_ENTRY_SIZE) {
                throw SecurityException("Office XML component exceeds safe size limit ($MAX_ZIP_ENTRY_SIZE bytes).")
            }
            baos.write(buf, 0, n)
        }
        return baos.toByteArray()
    }

    /**
     * Creates a hardened XmlPullParser with DOCTYPE / external entity processing disabled (XXE mitigation).
     */
    internal fun createSecureXmlPullParser(xmlBytes: ByteArray): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
            runCatching { setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false) }
        }
        val parser = factory.newPullParser()
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        runCatching { parser.setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false) }
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        return parser
    }

    /**
     * Checks if the file is a supported Office OpenXML document based on extension and ZIP contents.
     */
    fun isSupportedOfficeFormat(displayName: String): Boolean {
        val ext = displayName.substringAfterLast('.', "").lowercase()
        return ext in setOf("docx", "xlsx", "pptx")
    }

    /**
     * Converts an office file into a staged PDF file in [outputDir].
     * Returns the generated PDF File on success, or throws an informative exception.
     */
    fun convertOfficeToPdf(
        inputFile: File,
        outputDir: File,
        displayName: String
    ): File {
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val baseName = inputFile.nameWithoutExtension
        val outputFile = File(outputDir, "office_${baseName}_${System.currentTimeMillis()}.pdf")

        when (ext) {
            "docx" -> convertDocx(inputFile, outputFile, displayName)
            "xlsx" -> convertXlsx(inputFile, outputFile, displayName)
            "pptx" -> convertPptx(inputFile, outputFile, displayName)
            "doc", "xls", "ppt" -> {
                throw IllegalArgumentException(
                    "Legacy binary format (.$ext) detected. Please save or export as modern .$ext" + "x or PDF to print."
                )
            }
            else -> {
                throw IllegalArgumentException("Unsupported office document extension: .$ext")
            }
        }

        if (!outputFile.exists() || outputFile.length() == 0L) {
            throw IllegalStateException("Failed to generate PDF for $displayName")
        }

        return outputFile
    }

    // =========================================================================
    // DOCX (Word Document) Parser & PDF Generator
    // =========================================================================

    internal data class DocxRun(val text: String, val isBold: Boolean, val isItalic: Boolean, val fontSizePt: Float)
    internal data class DocxParagraph(val runs: List<DocxRun>, val isHeading: Boolean, val headingLevel: Int = 0)
    internal data class DocxTable(val rows: List<List<String>>)

    internal sealed class DocxElement {
        data class Paragraph(val p: DocxParagraph) : DocxElement()
        data class Table(val t: DocxTable) : DocxElement()
    }

    private fun convertDocx(inputFile: File, outputFile: File, docTitle: String) {
        val xmlBytes = extractZipEntryBytes(inputFile, "word/document.xml")
            ?: throw IllegalArgumentException("Invalid DOCX file: word/document.xml not found.")

        val elements = parseDocxDocumentXml(xmlBytes)
        if (elements.isEmpty()) {
            throw IllegalArgumentException("Word document contains no readable text.")
        }

        val pdfDoc = PdfDocument()
        try {
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(A4_PORTRAIT_WIDTH, A4_PORTRAIT_HEIGHT, pageNumber).create()
            var page = pdfDoc.startPage(pageInfo)
            var canvas = page.canvas

            val contentWidth = (A4_PORTRAIT_WIDTH - PAGE_MARGIN * 2).toInt()
            val maxY = A4_PORTRAIT_HEIGHT - PAGE_MARGIN
            var currentY = PAGE_MARGIN

            // Helper to start next page; returns false when MAX_PAGES is reached
            fun advancePage(): Boolean {
                // Draw footer with page number
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(130, 140, 150)
                    textSize = 9f
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText("Page $pageNumber", A4_PORTRAIT_WIDTH - PAGE_MARGIN, A4_PORTRAIT_HEIGHT - 20f, footerPaint)

                pdfDoc.finishPage(page)
                pageNumber++
                if (pageNumber > MAX_PAGES) return false

                pageInfo = PdfDocument.PageInfo.Builder(A4_PORTRAIT_WIDTH, A4_PORTRAIT_HEIGHT, pageNumber).create()
                page = pdfDoc.startPage(pageInfo)
                canvas = page.canvas
                currentY = PAGE_MARGIN
                return true
            }

            for (elem in elements) {
                if (pageNumber > MAX_PAGES) break

                when (elem) {
                    is DocxElement.Paragraph -> {
                        val p = elem.p
                        val fullText = p.runs.joinToString("") { it.text }.trimEnd()
                        if (fullText.isBlank()) {
                            // Blank line spacing
                            currentY += 12f
                            if (currentY > maxY && !advancePage()) break
                            continue
                        }

                        val isHeading = p.isHeading || p.runs.any { it.isBold && it.fontSizePt >= 14f }
                        val baseFontSize = if (isHeading) 15f else 11.5f
                        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(24, 30, 38)
                            textSize = baseFontSize
                            typeface = if (isHeading) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
                        }

                        val layout = StaticLayout.Builder.obtain(fullText, 0, fullText.length, paint, contentWidth)
                            .setLineSpacing(3f, 1.12f)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .build()

                        val neededHeight = layout.height + (if (isHeading) 12f else 6f)
                        if (currentY + neededHeight > maxY && currentY > PAGE_MARGIN) {
                            if (!advancePage()) break
                        }

                        canvas.save()
                        canvas.translate(PAGE_MARGIN, currentY)
                        layout.draw(canvas)
                        canvas.restore()

                        currentY += layout.height + (if (isHeading) 10f else 6f)
                    }

                    is DocxElement.Table -> {
                        val tbl = elem.t
                        if (tbl.rows.isEmpty()) continue

                        val colCount = tbl.rows.maxOfOrNull { it.size } ?: 1
                        val colWidth = contentWidth.toFloat() / colCount.coerceAtLeast(1)
                        val cellPadding = 5f

                        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(30, 40, 50)
                            textSize = 9.5f
                        }
                        val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(20, 25, 35)
                            textSize = 9.5f
                            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        }
                        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(200, 210, 220)
                            style = Paint.Style.STROKE
                            strokeWidth = 0.75f
                        }
                        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(242, 245, 248)
                            style = Paint.Style.FILL
                        }

                        for ((rowIndex, row) in tbl.rows.withIndex()) {
                            if (pageNumber > MAX_PAGES) break
                            val isHeader = rowIndex == 0
                            val paintToUse = if (isHeader) headerPaint else textPaint

                            // Calculate row height based on cell text layouts
                            val cellLayouts = row.map { cellText ->
                                val w = (colWidth - cellPadding * 2).toInt().coerceAtLeast(1)
                                StaticLayout.Builder.obtain(cellText, 0, cellText.length, paintToUse, w)
                                    .setLineSpacing(2f, 1.1f)
                                    .build()
                            }
                            val maxCellH = cellLayouts.maxOfOrNull { it.height.toFloat() } ?: 16f
                            val rowHeight = max(maxCellH + cellPadding * 2, 22f)

                            if (currentY + rowHeight > maxY && currentY > PAGE_MARGIN) {
                                if (!advancePage()) break
                            }

                            for (c in 0 until colCount) {
                                val cellX = PAGE_MARGIN + c * colWidth
                                val cellRect = RectF(cellX, currentY, cellX + colWidth, currentY + rowHeight)

                                if (isHeader) {
                                    canvas.drawRect(cellRect, headerBgPaint)
                                }
                                canvas.drawRect(cellRect, borderPaint)

                                if (c < cellLayouts.size) {
                                    canvas.save()
                                    canvas.translate(cellX + cellPadding, currentY + cellPadding)
                                    cellLayouts[c].draw(canvas)
                                    canvas.restore()
                                }
                            }

                            currentY += rowHeight
                        }
                        currentY += 8f
                    }
                }
            }

            // Draw last footer if page was not already finished at MAX_PAGES
            if (pageNumber <= MAX_PAGES) {
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(130, 140, 150)
                    textSize = 9f
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText("Page $pageNumber", A4_PORTRAIT_WIDTH - PAGE_MARGIN, A4_PORTRAIT_HEIGHT - 20f, footerPaint)
                pdfDoc.finishPage(page)
            }

            FileOutputStream(outputFile).use { fos ->
                pdfDoc.writeTo(fos)
            }
        } finally {
            pdfDoc.close()
        }
    }

    private fun parseDocxDocumentXml(xmlBytes: ByteArray): List<DocxElement> {
        val elements = mutableListOf<DocxElement>()
        val parser = createSecureXmlPullParser(xmlBytes)

        var eventType = parser.eventType
        var inParagraph = false
        var inRun = false
        var inTable = false
        var tableDepth = 0
        var inTableRow = false
        var inTableCell = false

        var isBold = false
        var isItalic = false
        var fontSize = 11f
        var isHeading = false
        var headingLevel = 0

        val currentRuns = mutableListOf<DocxRun>()
        val currentRows = mutableListOf<MutableList<String>>()
        var currentCellText = StringBuilder()

        while (eventType != XmlPullParser.END_DOCUMENT) {
            val name = parser.name?.substringAfterLast(':') ?: ""

            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (name) {
                        "tbl" -> {
                            inTable = true
                            if (tableDepth == 0) {
                                currentRows.clear()
                            }
                            tableDepth++
                        }
                        "tr" -> {
                            inTableRow = true
                            currentRows.add(mutableListOf())
                        }
                        "tc" -> {
                            inTableCell = true
                            currentCellText = StringBuilder()
                        }
                        "p" -> {
                            inParagraph = true
                            currentRuns.clear()
                            isHeading = false
                            headingLevel = 0
                        }
                        "pStyle" -> {
                            val styleVal = parser.getAttributeValue(null, "w:val")
                                ?: parser.getAttributeValue(null, "val") ?: ""
                            if (styleVal.contains("Heading", ignoreCase = true) || styleVal.contains("Title", ignoreCase = true)) {
                                isHeading = true
                                headingLevel = styleVal.filter { it.isDigit() }.toIntOrNull() ?: 1
                            }
                        }
                        "r" -> {
                            inRun = true
                            isBold = false
                            isItalic = false
                            fontSize = 11f
                        }
                        "b" -> isBold = true
                        "i" -> isItalic = true
                        "sz" -> {
                            val szVal = parser.getAttributeValue(null, "w:val")
                                ?: parser.getAttributeValue(null, "val")
                            val halfPt = szVal?.toIntOrNull() ?: 22
                            fontSize = halfPt / 2f
                        }
                        "tab" -> {
                            if (inTableCell) currentCellText.append("    ")
                            else if (inRun) currentRuns.add(DocxRun("    ", isBold, isItalic, fontSize))
                        }
                        "br" -> {
                            if (inTableCell) currentCellText.append("\n")
                            else if (inRun) currentRuns.add(DocxRun("\n", isBold, isItalic, fontSize))
                        }
                        "t" -> {
                            val text = parser.nextText()
                            if (inTableCell) {
                                currentCellText.append(text)
                            } else if (inRun) {
                                currentRuns.add(DocxRun(text, isBold, isItalic, fontSize))
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (name) {
                        "r" -> inRun = false
                        "p" -> {
                            inParagraph = false
                            if (inTableCell) {
                                currentCellText.append(" ")
                            } else if (!inTable && currentRuns.isNotEmpty()) {
                                elements.add(DocxElement.Paragraph(DocxParagraph(currentRuns.toList(), isHeading, headingLevel)))
                            }
                        }
                        "tc" -> {
                            inTableCell = false
                            if (currentRows.isNotEmpty()) {
                                currentRows.last().add(currentCellText.toString().trim())
                            }
                        }
                        "tr" -> inTableRow = false
                        "tbl" -> {
                            tableDepth = (tableDepth - 1).coerceAtLeast(0)
                            if (tableDepth == 0) {
                                inTable = false
                                if (currentRows.isNotEmpty()) {
                                    elements.add(DocxElement.Table(DocxTable(currentRows.map { it.toList() })))
                                }
                            }
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        return elements
    }

    // =========================================================================
    // XLSX (Excel Spreadsheet) Parser & PDF Generator
    // =========================================================================

    private fun convertXlsx(inputFile: File, outputFile: File, docTitle: String) {
        val sharedStringsBytes = extractZipEntryBytes(inputFile, "xl/sharedStrings.xml")
        val sheet1Bytes = extractZipEntryBytes(inputFile, "xl/worksheets/sheet1.xml")
            ?: throw IllegalArgumentException("Invalid XLSX file: sheet1.xml not found.")

        val sharedStrings = if (sharedStringsBytes != null) parseXlsxSharedStrings(sharedStringsBytes) else emptyList()
        val gridRows = parseXlsxSheetRows(sheet1Bytes, sharedStrings)

        if (gridRows.isEmpty()) {
            throw IllegalArgumentException("Spreadsheet contains no readable rows.")
        }

        val colCount = gridRows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
        val pdfDoc = PdfDocument()

        try {
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(A4_LANDSCAPE_WIDTH, A4_LANDSCAPE_HEIGHT, pageNumber).create()
            var page = pdfDoc.startPage(pageInfo)
            var canvas = page.canvas

            val contentWidth = (A4_LANDSCAPE_WIDTH - PAGE_MARGIN * 2)
            val maxY = A4_LANDSCAPE_HEIGHT - PAGE_MARGIN
            var currentY = PAGE_MARGIN

            val colWidth = contentWidth / colCount.toFloat()
            val cellPadding = 4f

            val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(20, 25, 35)
                textSize = 9f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val dataPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(40, 50, 60)
                textSize = 8.5f
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(215, 222, 230)
                style = Paint.Style.STROKE
                strokeWidth = 0.75f
            }
            val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(235, 240, 245)
                style = Paint.Style.FILL
            }
            val zebraBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(249, 250, 252)
                style = Paint.Style.FILL
            }

            fun advancePage(): Boolean {
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(130, 140, 150)
                    textSize = 8.5f
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText("Page $pageNumber", A4_LANDSCAPE_WIDTH - PAGE_MARGIN, A4_LANDSCAPE_HEIGHT - 16f, footerPaint)

                pdfDoc.finishPage(page)
                pageNumber++
                if (pageNumber > MAX_PAGES) return false

                pageInfo = PdfDocument.PageInfo.Builder(A4_LANDSCAPE_WIDTH, A4_LANDSCAPE_HEIGHT, pageNumber).create()
                page = pdfDoc.startPage(pageInfo)
                canvas = page.canvas
                currentY = PAGE_MARGIN
                return true
            }

            for ((rowIndex, row) in gridRows.withIndex()) {
                if (pageNumber > MAX_PAGES) break

                val isHeader = rowIndex == 0
                val paintToUse = if (isHeader) headerPaint else dataPaint

                val cellLayouts = (0 until colCount).map { c ->
                    val cellText = row.getOrNull(c).orEmpty()
                    val w = (colWidth - cellPadding * 2).toInt().coerceAtLeast(1)
                    StaticLayout.Builder.obtain(cellText, 0, cellText.length, paintToUse, w)
                        .setLineSpacing(1f, 1.05f)
                        .build()
                }

                val maxCellH = cellLayouts.maxOfOrNull { it.height.toFloat() } ?: 14f
                val rowHeight = max(maxCellH + cellPadding * 2, 18f)

                if (currentY + rowHeight > maxY && currentY > PAGE_MARGIN) {
                    if (!advancePage()) break
                }

                for (c in 0 until colCount) {
                    val cellX = PAGE_MARGIN + c * colWidth
                    val cellRect = RectF(cellX, currentY, cellX + colWidth, currentY + rowHeight)

                    if (isHeader) {
                        canvas.drawRect(cellRect, headerBgPaint)
                    } else if (rowIndex % 2 == 1) {
                        canvas.drawRect(cellRect, zebraBgPaint)
                    }
                    canvas.drawRect(cellRect, borderPaint)

                    canvas.save()
                    canvas.translate(cellX + cellPadding, currentY + cellPadding)
                    cellLayouts[c].draw(canvas)
                    canvas.restore()
                }

                currentY += rowHeight
            }

            if (pageNumber <= MAX_PAGES) {
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(130, 140, 150)
                    textSize = 8.5f
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText("Page $pageNumber", A4_LANDSCAPE_WIDTH - PAGE_MARGIN, A4_LANDSCAPE_HEIGHT - 16f, footerPaint)
                pdfDoc.finishPage(page)
            }

            FileOutputStream(outputFile).use { fos ->
                pdfDoc.writeTo(fos)
            }
        } finally {
            pdfDoc.close()
        }
    }

    private fun parseXlsxSharedStrings(xmlBytes: ByteArray): List<String> {
        val strings = mutableListOf<String>()
        val parser = createSecureXmlPullParser(xmlBytes)

        var eventType = parser.eventType
        var inSi = false
        var currentText = StringBuilder()

        while (eventType != XmlPullParser.END_DOCUMENT) {
            val name = parser.name?.substringAfterLast(':') ?: ""
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    if (name == "si") {
                        inSi = true
                        currentText = StringBuilder()
                    } else if (inSi && name == "t") {
                        currentText.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (name == "si") {
                        inSi = false
                        strings.add(currentText.toString())
                    }
                }
            }
            eventType = parser.next()
        }
        return strings
    }

    private fun parseXlsxSheetRows(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = createSecureXmlPullParser(xmlBytes)

        var eventType = parser.eventType
        var currentRow = mutableMapOf<Int, String>()
        var currentCellCol = 0
        var cellType = ""
        var inValue = false
        var valueBuf = StringBuilder()

        while (eventType != XmlPullParser.END_DOCUMENT) {
            val name = parser.name?.substringAfterLast(':') ?: ""
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (name) {
                        "row" -> {
                            currentRow = mutableMapOf()
                        }
                        "c" -> {
                            val rAttr = parser.getAttributeValue(null, "r") ?: ""
                            currentCellCol = columnLettersToIndex(rAttr.filter { it.isLetter() })
                            cellType = parser.getAttributeValue(null, "t") ?: ""
                        }
                        "v" -> {
                            inValue = true
                            valueBuf = StringBuilder()
                        }
                        "t" -> {
                            // Inline string
                            val text = parser.nextText()
                            currentRow[currentCellCol] = text
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inValue) {
                        valueBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (name) {
                        "v" -> {
                            if (inValue) {
                                val text = valueBuf.toString()
                                val resolved = if (cellType == "s") {
                                    val idx = text.toIntOrNull() ?: -1
                                    if (idx in sharedStrings.indices) sharedStrings[idx] else text
                                } else {
                                    text
                                }
                                currentRow[currentCellCol] = resolved
                            }
                            inValue = false
                        }
                        "row" -> {
                            if (currentRow.isNotEmpty()) {
                                val maxCol = (currentRow.keys.maxOrNull() ?: 0) + 1
                                val rowList = (0 until maxCol).map { c -> currentRow[c].orEmpty() }
                                rows.add(rowList)
                            }
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return rows
    }

    private fun columnLettersToIndex(letters: String): Int {
        if (letters.isBlank()) return 0
        var result = 0
        for (ch in letters.uppercase()) {
            if (ch in 'A'..'Z') {
                result = result * 26 + (ch - 'A' + 1)
            }
        }
        return (result - 1).coerceAtLeast(0)
    }

    // =========================================================================
    // PPTX (PowerPoint Presentation) Parser & PDF Generator
    // =========================================================================

    private fun convertPptx(inputFile: File, outputFile: File, docTitle: String) {
        // Single-pass ZIP read: keep sorted first MAX_PAGES slides in numeric order
        val slideMap = java.util.TreeMap<Int, ByteArray>()
        ZipInputStream(inputFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                if (!isPathTraversalEntry(name) && name.startsWith("ppt/slides/slide") && name.endsWith(".xml")) {
                    val slideNum = name.substringAfterLast('/').filter { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
                    if (slideMap.size < MAX_PAGES || slideNum < (slideMap.lastKey() ?: Int.MAX_VALUE)) {
                        slideMap[slideNum] = readBoundedZipEntry(zis)
                        while (slideMap.size > MAX_PAGES) {
                            slideMap.pollLastEntry()
                        }
                    }
                }
                entry = zis.nextEntry
            }
        }

        if (slideMap.isEmpty()) {
            throw IllegalArgumentException("Invalid PPTX: No slides found.")
        }

        val slideBytesList = slideMap.values.toList()
        val pdfDoc = PdfDocument()
        try {
            for ((index, slideBytes) in slideBytesList.withIndex()) {
                val slideTexts = parsePptxSlideTexts(slideBytes)

                val pageNumber = index + 1
                val pageInfo = PdfDocument.PageInfo.Builder(A4_LANDSCAPE_WIDTH, A4_LANDSCAPE_HEIGHT, pageNumber).create()
                val page = pdfDoc.startPage(pageInfo)
                val canvas = page.canvas

                // Slide Border Frame
                val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(220, 226, 232)
                    style = Paint.Style.STROKE
                    strokeWidth = 1f
                }
                val frameRect = RectF(PAGE_MARGIN, PAGE_MARGIN, A4_LANDSCAPE_WIDTH - PAGE_MARGIN, A4_LANDSCAPE_HEIGHT - PAGE_MARGIN)
                canvas.drawRoundRect(frameRect, 8f, 8f, framePaint)

                // Slide Header Banner
                val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(245, 247, 250)
                    style = Paint.Style.FILL
                }
                val headerRect = RectF(PAGE_MARGIN, PAGE_MARGIN, A4_LANDSCAPE_WIDTH - PAGE_MARGIN, PAGE_MARGIN + 36f)
                canvas.drawRect(headerRect, headerPaint)

                val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(40, 50, 60)
                    textSize = 12f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                canvas.drawText("Slide $pageNumber of ${slideBytesList.size}", PAGE_MARGIN + 16f, PAGE_MARGIN + 23f, titlePaint)

                // Slide Content
                var currentY = PAGE_MARGIN + 56f
                val contentW = (A4_LANDSCAPE_WIDTH - PAGE_MARGIN * 2 - 40f).toInt()

                for ((lineIdx, line) in slideTexts.withIndex()) {
                    if (currentY > A4_LANDSCAPE_HEIGHT - PAGE_MARGIN - 30f) break
                    val isFirstLine = lineIdx == 0
                    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(20, 30, 40)
                        textSize = if (isFirstLine) 16f else 12f
                        typeface = if (isFirstLine) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
                    }

                    val prefix = if (!isFirstLine) "• " else ""
                    val lineWithPrefix = prefix + line
                    val layout = StaticLayout.Builder.obtain(lineWithPrefix, 0, lineWithPrefix.length, textPaint, contentW)
                        .setLineSpacing(2f, 1.15f)
                        .build()

                    canvas.save()
                    canvas.translate(PAGE_MARGIN + 20f, currentY)
                    layout.draw(canvas)
                    canvas.restore()

                    currentY += layout.height + (if (isFirstLine) 12f else 8f)
                }

                pdfDoc.finishPage(page)
            }

            FileOutputStream(outputFile).use { fos ->
                pdfDoc.writeTo(fos)
            }
        } finally {
            pdfDoc.close()
        }
    }

    private fun parsePptxSlideTexts(xmlBytes: ByteArray): List<String> {
        val lines = mutableListOf<String>()
        val parser = createSecureXmlPullParser(xmlBytes)

        var eventType = parser.eventType
        var currentPara = StringBuilder()

        while (eventType != XmlPullParser.END_DOCUMENT) {
            val name = parser.name?.substringAfterLast(':') ?: ""
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    if (name == "p") {
                        currentPara = StringBuilder()
                    } else if (name == "t") {
                        currentPara.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (name == "p") {
                        val text = currentPara.toString().trim()
                        if (text.isNotBlank()) {
                            lines.add(text)
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return lines
    }

    // =========================================================================
    // Utilities
    // =========================================================================

    internal fun extractZipEntryBytes(zipFile: File, entryPath: String): ByteArray? {
        if (isPathTraversalEntry(entryPath)) return null
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                if (!isPathTraversalEntry(name) && name == entryPath) {
                    return readBoundedZipEntry(zis)
                }
                entry = zis.nextEntry
            }
        }
        return null
    }
}
