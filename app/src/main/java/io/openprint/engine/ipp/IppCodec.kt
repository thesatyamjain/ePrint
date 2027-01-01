package io.openprint.engine.ipp

import io.openprint.engine.model.DuplexMode
import io.openprint.engine.model.InkSupply
import io.openprint.engine.model.MediaType
import io.openprint.engine.model.PaperSource
import io.openprint.engine.model.PrintJobOptions
import io.openprint.engine.model.PrinterCapabilities
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.math.roundToInt

/**
 * Clean-room RFC 8010 / RFC 8011 Internet Printing Protocol (IPP/2.0) binary codec.
 */
object IppCodec {

    const val VERSION_MAJOR = 2
    const val VERSION_MINOR = 0

    const val OP_PRINT_JOB = 0x0002
    const val OP_VALIDATE_JOB = 0x0004
    const val OP_CREATE_JOB = 0x0005
    const val OP_SEND_DOCUMENT = 0x0006
    const val OP_CANCEL_JOB = 0x0008
    const val OP_GET_JOB_ATTRIBUTES = 0x0009
    const val OP_GET_JOBS = 0x000A
    const val OP_GET_PRINTER_ATTRIBUTES = 0x000B

    val GET_JOBS_ATTRIBUTES = listOf(
        "job-id",
        "job-name",
        "job-state",
        "job-impressions",
        "job-impressions-completed"
    )

    data class IppQueuedJob(
        val jobId: Int,
        val jobName: String,
        val jobState: Int,
        val stateLabel: String,
        val impressionsCompleted: Int?,
        val impressionsTotal: Int?
    )

    val JOB_STATUS_ATTRIBUTES = listOf(
        "job-state",
        "job-state-reasons",
        "job-impressions",
        "job-impressions-completed"
    )

    data class IppJobStatus(
        val jobId: Int,
        val jobState: Int,
        val stateLabel: String,
        val reasons: List<String>,
        val impressionsCompleted: Int?,
        val impressionsTotal: Int?
    ) {
        val isTerminal: Boolean get() = jobState in 7..9
    }

    const val TAG_OPERATION_ATTRIBUTES = 0x01
    const val TAG_JOB_ATTRIBUTES = 0x02
    const val TAG_END_OF_ATTRIBUTES = 0x03
    const val TAG_PRINTER_ATTRIBUTES = 0x04
    const val TAG_UNSUPPORTED_ATTRIBUTES = 0x05

    const val VAL_INTEGER = 0x21
    const val VAL_BOOLEAN = 0x22
    const val VAL_ENUM = 0x23
    const val VAL_OCTET_STRING = 0x30
    const val VAL_DATE_TIME = 0x31
    const val VAL_RESOLUTION = 0x32
    const val VAL_RANGE_OF_INT = 0x33
    const val VAL_BEG_COLLECTION = 0x34
    const val VAL_TEXT_WITH_LANG = 0x35
    const val VAL_NAME_WITH_LANG = 0x36
    const val VAL_END_COLLECTION = 0x37
    const val VAL_TEXT_NO_LANG = 0x41
    const val VAL_NAME_NO_LANG = 0x42
    const val VAL_KEYWORD = 0x44
    const val VAL_URI = 0x45
    const val VAL_CHARSET = 0x47
    const val VAL_NATURAL_LANG = 0x48
    const val VAL_MIME_TYPE = 0x49
    const val VAL_MEMBER_ATTR_NAME = 0x4A

    val CAPABILITY_ATTRIBUTES = listOf(
        "printer-name",
        "printer-make-and-model",
        "printer-state",
        "printer-state-reasons",
        "document-format-supported",
        "media-supported",
        "media-type-supported",
        "media-source-supported",
        "color-supported",
        "sides-supported",
        "copies-supported",
        "ipp-versions-supported",
        "operations-supported",
        "job-creation-attributes-supported",
        "pwg-raster-document-resolution-supported",
        "printer-resolution-supported",
        "marker-names",
        "marker-colors",
        "marker-levels"
    )

    sealed class IppValue {
        data class IntVal(val value: Int) : IppValue()
        data class BoolVal(val value: Boolean) : IppValue()
        data class RangeVal(val lower: Int, val upper: Int) : IppValue()
        data class ResolutionVal(val crossFeed: Int, val feed: Int, val units: Int) : IppValue()
        data class StrVal(val tag: Int, val value: String) : IppValue()
        data class RawVal(val tag: Int, val bytes: ByteArray) : IppValue() {
            override fun equals(other: Any?): Boolean =
                other is RawVal && tag == other.tag && bytes.contentEquals(other.bytes)
            override fun hashCode(): Int = 31 * tag + bytes.contentHashCode()
        }
    }

    data class IppResponse(
        val versionMajor: Int,
        val versionMinor: Int,
        val statusCode: Int,
        val requestId: Int,
        val attributes: Map<String, List<IppValue>>,
        val trailingData: ByteArray = ByteArray(0),
        val unsupportedAttributes: Map<String, List<IppValue>> = emptyMap(),
        val jobAttributeGroups: List<Map<String, List<IppValue>>> = emptyList()
    ) {
        val isSuccess: Boolean get() = statusCode in 0x0000..0x00FF

        fun firstString(name: String): String? =
            attributes[name]?.firstNotNullOfOrNull { (it as? IppValue.StrVal)?.value }

        fun stringList(name: String): List<String> =
            attributes[name].orEmpty().mapNotNull { (it as? IppValue.StrVal)?.value }

        fun intList(name: String): List<Int> =
            attributes[name].orEmpty().mapNotNull { (it as? IppValue.IntVal)?.value }

        fun firstInt(name: String): Int? = intList(name).firstOrNull()

        fun firstBool(name: String): Boolean? =
            attributes[name]?.firstNotNullOfOrNull { (it as? IppValue.BoolVal)?.value }

        override fun equals(other: Any?): Boolean =
            other is IppResponse &&
                versionMajor == other.versionMajor &&
                versionMinor == other.versionMinor &&
                statusCode == other.statusCode &&
                requestId == other.requestId &&
                attributes == other.attributes &&
                unsupportedAttributes == other.unsupportedAttributes &&
                jobAttributeGroups == other.jobAttributeGroups &&
                trailingData.contentEquals(other.trailingData)

        override fun hashCode(): Int {
            var result = 31 * requestId + attributes.hashCode()
            result = 31 * result + jobAttributeGroups.hashCode()
            return result
        }
    }

    fun buildGetPrinterAttributesRequest(
        requestId: Int,
        printerUri: String,
        requestedAttributes: List<String> = CAPABILITY_ATTRIBUTES,
        versionMajor: Int = VERSION_MAJOR,
        versionMinor: Int = VERSION_MINOR
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            writeHeader(out, OP_GET_PRINTER_ATTRIBUTES, requestId, versionMajor, versionMinor)
            out.writeByte(TAG_OPERATION_ATTRIBUTES)
            writeStringAttr(out, VAL_CHARSET, "attributes-charset", "utf-8")
            writeStringAttr(out, VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            writeStringAttr(out, VAL_URI, "printer-uri", printerUri)
            writeStringAttr(out, VAL_NAME_NO_LANG, "requesting-user-name", "OpenPrint")
            if (requestedAttributes.isNotEmpty()) {
                writeStringAttr(out, VAL_KEYWORD, "requested-attributes", requestedAttributes.first())
                for (i in 1 until requestedAttributes.size) {
                    writeStringAttr(out, VAL_KEYWORD, "", requestedAttributes[i])
                }
            }
            out.writeByte(TAG_END_OF_ATTRIBUTES)
        }
        return baos.toByteArray()
    }

    fun buildPrintJobHeader(
        requestId: Int,
        printerUri: String,
        documentFormat: String,
        options: PrintJobOptions,
        includeMedia: Boolean = true,
        includeColorAndSides: Boolean = true,
        includeSides: Boolean = includeColorAndSides,
        versionMajor: Int = VERSION_MAJOR,
        versionMinor: Int = VERSION_MINOR,
        supportedJobAttrs: Set<String> = emptySet(),
        includeCopies: Boolean = true,
        maxCopies: Int = 99,
        mediaNameOverride: String? = null,
        includeFidelity: Boolean = true
    ): ByteArray = buildJobCreationHeader(
        operationId = OP_PRINT_JOB,
        requestId = requestId,
        printerUri = printerUri,
        documentFormat = documentFormat,
        options = options,
        includeMedia = includeMedia,
        includeColorAndSides = includeColorAndSides,
        includeSides = includeSides,
        versionMajor = versionMajor,
        versionMinor = versionMinor,
        supportedJobAttrs = supportedJobAttrs,
        includeCopies = includeCopies,
        maxCopies = maxCopies,
        mediaNameOverride = mediaNameOverride,
        includeFidelity = includeFidelity
    )

    fun buildCreateJobRequest(
        requestId: Int,
        printerUri: String,
        options: PrintJobOptions,
        includeMedia: Boolean = true,
        includeColorAndSides: Boolean = true,
        includeSides: Boolean = includeColorAndSides,
        versionMajor: Int = VERSION_MAJOR,
        versionMinor: Int = VERSION_MINOR,
        supportedJobAttrs: Set<String> = emptySet(),
        includeCopies: Boolean = true,
        maxCopies: Int = 99,
        mediaNameOverride: String? = null,
        includeFidelity: Boolean = false
    ): ByteArray = buildJobCreationHeader(
        operationId = OP_CREATE_JOB,
        requestId = requestId,
        printerUri = printerUri,
        documentFormat = null,
        options = options,
        includeMedia = includeMedia,
        includeColorAndSides = includeColorAndSides,
        includeSides = includeSides,
        versionMajor = versionMajor,
        versionMinor = versionMinor,
        supportedJobAttrs = supportedJobAttrs,
        includeCopies = includeCopies,
        maxCopies = maxCopies,
        mediaNameOverride = mediaNameOverride,
        includeFidelity = includeFidelity
    )

    fun buildSendDocumentHeader(
        requestId: Int,
        printerUri: String,
        jobId: Int,
        documentFormat: String,
        lastDocument: Boolean = true,
        versionMajor: Int = VERSION_MAJOR,
        versionMinor: Int = VERSION_MINOR
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            writeHeader(out, OP_SEND_DOCUMENT, requestId, versionMajor, versionMinor)
            out.writeByte(TAG_OPERATION_ATTRIBUTES)
            writeStringAttr(out, VAL_CHARSET, "attributes-charset", "utf-8")
            writeStringAttr(out, VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            writeStringAttr(out, VAL_URI, "printer-uri", printerUri)
            writeIntAttr(out, VAL_INTEGER, "job-id", jobId)
            writeStringAttr(out, VAL_NAME_NO_LANG, "requesting-user-name", "OpenPrint")
            writeBoolAttr(out, "last-document", lastDocument)
            writeStringAttr(out, VAL_MIME_TYPE, "document-format", documentFormat)
            out.writeByte(TAG_END_OF_ATTRIBUTES)
        }
        return baos.toByteArray()
    }

    private fun buildJobCreationHeader(
        operationId: Int,
        requestId: Int,
        printerUri: String,
        documentFormat: String?,
        options: PrintJobOptions,
        includeMedia: Boolean,
        includeColorAndSides: Boolean,
        includeSides: Boolean,
        versionMajor: Int,
        versionMinor: Int,
        supportedJobAttrs: Set<String>,
        includeCopies: Boolean,
        maxCopies: Int,
        mediaNameOverride: String?,
        includeFidelity: Boolean
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            writeHeader(out, operationId, requestId, versionMajor, versionMinor)
            out.writeByte(TAG_OPERATION_ATTRIBUTES)
            writeStringAttr(out, VAL_CHARSET, "attributes-charset", "utf-8")
            writeStringAttr(out, VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            writeStringAttr(out, VAL_URI, "printer-uri", printerUri)
            writeStringAttr(out, VAL_NAME_NO_LANG, "requesting-user-name", "OpenPrint")
            val safeJobName = truncateUtf8(options.jobName.ifBlank { "OpenPrint Document" }, 127)
            writeStringAttr(out, VAL_NAME_NO_LANG, "job-name", safeJobName)
            if (includeFidelity) {
                writeBoolAttr(out, "ipp-attribute-fidelity", false)
            }
            if (!documentFormat.isNullOrBlank()) {
                writeStringAttr(out, VAL_MIME_TYPE, "document-format", documentFormat)
            }

            val hasJobAttrFilter = supportedJobAttrs.isNotEmpty()
            fun attrAllowed(attrName: String): Boolean =
                !hasJobAttrFilter || supportedJobAttrs.any { it.equals(attrName, ignoreCase = true) }

            val hasExtendedMedia = options.borderless ||
                options.mediaType != MediaType.PLAIN ||
                options.paperSource != PaperSource.AUTO
            val useMediaCol = includeMedia && hasExtendedMedia && attrAllowed("media-col")
            val canCopies = includeCopies && attrAllowed("copies")
            val canMedia = includeMedia && !useMediaCol && attrAllowed("media")
            val canMediaType = includeMedia && !useMediaCol &&
                options.mediaType != MediaType.PLAIN && attrAllowed("media-type")
            val canMediaSource = includeMedia && !useMediaCol &&
                options.paperSource != PaperSource.AUTO && attrAllowed("media-source")
            val canColor = includeColorAndSides && attrAllowed("print-color-mode")
            val canSides = includeSides && (attrAllowed("sides") || options.duplexMode != DuplexMode.SIMPLEX)
            val canQuality = includeColorAndSides && attrAllowed("print-quality")

            if (canCopies || useMediaCol || canMedia || canMediaType || canMediaSource || canColor || canSides || canQuality) {
                out.writeByte(TAG_JOB_ATTRIBUTES)
                if (canCopies) {
                    writeIntAttr(out, VAL_INTEGER, "copies", options.copies.coerceIn(1, maxCopies.coerceIn(1, 999)))
                }
                if (useMediaCol) {
                    writeMediaColAttr(out, options)
                }
                if (canMedia) {
                    val mediaValue = mediaNameOverride?.takeIf { it.isNotBlank() } ?: options.paperSize.pwgMediaName
                    writeStringAttr(out, VAL_KEYWORD, "media", mediaValue)
                }
                if (canMediaType) {
                    writeStringAttr(out, VAL_KEYWORD, "media-type", options.mediaType.ippValue)
                }
                if (canMediaSource) {
                    writeStringAttr(out, VAL_KEYWORD, "media-source", options.paperSource.ippValue)
                }
                if (canColor) {
                    writeStringAttr(out, VAL_KEYWORD, "print-color-mode", options.colorMode.ippValue)
                }
                if (canSides) {
                    writeStringAttr(out, VAL_KEYWORD, "sides", options.duplexMode.ippValue)
                }
                if (canQuality) {
                    writeIntAttr(out, VAL_ENUM, "print-quality", options.quality.ippEnum)
                }
            }
            out.writeByte(TAG_END_OF_ATTRIBUTES)
        }
        return baos.toByteArray()
    }

    fun buildCancelJobRequest(
        requestId: Int,
        printerUri: String,
        jobId: Int,
        versionMajor: Int = VERSION_MAJOR,
        versionMinor: Int = VERSION_MINOR
    ): ByteArray = buildJobOpRequest(OP_CANCEL_JOB, requestId, printerUri, jobId, emptyList(), versionMajor, versionMinor)

    fun buildGetJobAttributesRequest(
        requestId: Int,
        printerUri: String,
        jobId: Int,
        requestedAttributes: List<String> = JOB_STATUS_ATTRIBUTES,
        versionMajor: Int = VERSION_MAJOR,
        versionMinor: Int = VERSION_MINOR
    ): ByteArray = buildJobOpRequest(OP_GET_JOB_ATTRIBUTES, requestId, printerUri, jobId, requestedAttributes, versionMajor, versionMinor)

    fun buildGetJobsRequest(
        requestId: Int,
        printerUri: String,
        whichJobs: String = "not-completed",
        limit: Int = 20,
        requestedAttributes: List<String> = GET_JOBS_ATTRIBUTES,
        versionMajor: Int = VERSION_MAJOR,
        versionMinor: Int = VERSION_MINOR
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            writeHeader(out, OP_GET_JOBS, requestId, versionMajor, versionMinor)
            out.writeByte(TAG_OPERATION_ATTRIBUTES)
            writeStringAttr(out, VAL_CHARSET, "attributes-charset", "utf-8")
            writeStringAttr(out, VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            writeStringAttr(out, VAL_URI, "printer-uri", printerUri)
            writeStringAttr(out, VAL_NAME_NO_LANG, "requesting-user-name", "OpenPrint")
            writeIntAttr(out, VAL_INTEGER, "limit", limit.coerceIn(1, 50))
            writeStringAttr(out, VAL_KEYWORD, "which-jobs", whichJobs)
            if (requestedAttributes.isNotEmpty()) {
                writeStringAttr(out, VAL_KEYWORD, "requested-attributes", requestedAttributes.first())
                for (i in 1 until requestedAttributes.size) {
                    writeStringAttr(out, VAL_KEYWORD, "", requestedAttributes[i])
                }
            }
            out.writeByte(TAG_END_OF_ATTRIBUTES)
        }
        return baos.toByteArray()
    }

    private fun buildJobOpRequest(
        operationId: Int,
        requestId: Int,
        printerUri: String,
        jobId: Int,
        requestedAttributes: List<String>,
        versionMajor: Int = VERSION_MAJOR,
        versionMinor: Int = VERSION_MINOR
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            writeHeader(out, operationId, requestId, versionMajor, versionMinor)
            out.writeByte(TAG_OPERATION_ATTRIBUTES)
            writeStringAttr(out, VAL_CHARSET, "attributes-charset", "utf-8")
            writeStringAttr(out, VAL_NATURAL_LANG, "attributes-natural-language", "en-us")
            writeStringAttr(out, VAL_URI, "printer-uri", printerUri)
            writeIntAttr(out, VAL_INTEGER, "job-id", jobId)
            writeStringAttr(out, VAL_NAME_NO_LANG, "requesting-user-name", "OpenPrint")
            if (requestedAttributes.isNotEmpty()) {
                writeStringAttr(out, VAL_KEYWORD, "requested-attributes", requestedAttributes.first())
                for (i in 1 until requestedAttributes.size) {
                    writeStringAttr(out, VAL_KEYWORD, "", requestedAttributes[i])
                }
            }
            out.writeByte(TAG_END_OF_ATTRIBUTES)
        }
        return baos.toByteArray()
    }

    fun parseResponse(bytes: ByteArray): IppResponse? {
        if (bytes.size < 9) return null
        val input = DataInputStream(bytes.inputStream())
        val major = input.readUnsignedByte()
        val minor = input.readUnsignedByte()
        if (major !in 1..2) return null
        val statusCode = input.readShort().toInt() and 0xFFFF
        val requestId = input.readInt()

        val attrs = linkedMapOf<String, MutableList<IppValue>>()
        val unsupportedAttrs = linkedMapOf<String, MutableList<IppValue>>()
        val jobGroups = mutableListOf<MutableMap<String, MutableList<IppValue>>>()
        var currentJobGroup: MutableMap<String, MutableList<IppValue>>? = null
        var currentGroup = -1
        var currentName: String? = null
        var collectionDepth = 0
        var responseCharset: Charset = StandardCharsets.UTF_8
        var offset = 8

        while (offset < bytes.size) {
            val tag = bytes[offset++].toInt() and 0xFF
            if (tag == TAG_END_OF_ATTRIBUTES) {
                val trailing = if (offset < bytes.size) bytes.copyOfRange(offset, bytes.size) else ByteArray(0)
                return IppResponse(major, minor, statusCode, requestId, attrs, trailing, unsupportedAttrs, jobGroups)
            }
            if (tag <= 0x0F) {
                if (tag == 0x00) return null
                currentGroup = tag
                currentName = null
                collectionDepth = 0
                currentJobGroup = if (tag == TAG_JOB_ATTRIBUTES) {
                    linkedMapOf<String, MutableList<IppValue>>().also { jobGroups += it }
                } else {
                    null
                }
                continue
            }
            if (currentGroup == -1) return null
            if (offset + 2 > bytes.size) return null
            val nameLen = readBeUShort(bytes, offset)
            offset += 2
            if (offset + nameLen + 2 > bytes.size) return null
            val name = if (nameLen > 0) {
                String(bytes, offset, nameLen, StandardCharsets.UTF_8).also {
                    if (collectionDepth == 0) currentName = it
                }
            } else {
                currentName
            }
            offset += nameLen

            val valueLen = readBeUShort(bytes, offset)
            offset += 2
            if (offset + valueLen > bytes.size) return null
            val rawVal = bytes.copyOfRange(offset, offset + valueLen)
            offset += valueLen

            if (tag == VAL_BEG_COLLECTION) {
                collectionDepth++
                continue
            }
            if (tag == VAL_END_COLLECTION) {
                if (collectionDepth > 0) collectionDepth--
                continue
            }
            if (collectionDepth > 0) {
                continue
            }

            val decoded = decodeValue(tag, rawVal, responseCharset)
            if (currentGroup == TAG_OPERATION_ATTRIBUTES && name == "attributes-charset" && decoded is IppValue.StrVal) {
                runCatching { Charset.forName(decoded.value.trim()) }.getOrNull()?.let { responseCharset = it }
            }
            if (name != null) {
                val targetMap = if (currentGroup == TAG_UNSUPPORTED_ATTRIBUTES) unsupportedAttrs else attrs
                targetMap.getOrPut(name) { mutableListOf() }.add(decoded)
                if (currentGroup == TAG_JOB_ATTRIBUTES) {
                    currentJobGroup?.getOrPut(name) { mutableListOf() }?.add(decoded)
                }
            }
        }
        return null
    }

    fun parseCapabilities(response: IppResponse): PrinterCapabilities {
        val stateCode = response.firstInt("printer-state") ?: 3
        val stateLabel = when (stateCode) {
            3 -> "idle"
            4 -> "printing"
            5 -> "stopped"
            else -> "unknown"
        }

        val rawMarkerNames = response.attributes["marker-names"].orEmpty()
        val rawMarkerColors = response.attributes["marker-colors"].orEmpty()
        val rawMarkerLevels = response.attributes["marker-levels"].orEmpty()
        val supplies = rawMarkerNames.mapIndexedNotNull { i, nameVal ->
            val name = (nameVal as? IppValue.StrVal)?.value?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            val rawColor = (rawMarkerColors.getOrNull(i) as? IppValue.StrVal)?.value?.trim().orEmpty()
            val colorHex = if (rawColor.startsWith("#") && rawColor.length >= 7) {
                rawColor.substring(1, 7).toLongOrNull(16)?.let { 0xFF000000L or it }
            } else {
                null
            }
            val level = (rawMarkerLevels.getOrNull(i) as? IppValue.IntVal)?.value ?: -1
            InkSupply(name = name, colorHex = colorHex, levelPercent = level)
        }

        // Distinguish omitted sides-supported (unknown -> allow user's duplex choice) from explicit ["one-sided"].
        val rawSides = response.stringList("sides-supported")
        val duplexSupported = if (rawSides.isEmpty()) {
            true
        } else {
            rawSides.any { it.startsWith("two-sided", ignoreCase = true) }
        }
        val maxCopies = (response.attributes["copies-supported"]
            ?.firstNotNullOfOrNull {
                when (it) {
                    is IppValue.RangeVal -> it.upper
                    is IppValue.IntVal -> it.value
                    else -> null
                }
            } ?: 99).coerceAtLeast(1)

        val pwgDpis = extractDpiList(response, "pwg-raster-document-resolution-supported")
            .ifEmpty { extractDpiList(response, "printer-resolution-supported") }

        return PrinterCapabilities(
            printerName = response.firstString("printer-name").orEmpty(),
            makeAndModel = response.firstString("printer-make-and-model").orEmpty(),
            state = stateLabel,
            stateReasons = response.stringList("printer-state-reasons").filter { it != "none" },
            documentFormatsSupported = response.stringList("document-format-supported").toSet(),
            mediaSupported = response.stringList("media-supported"),
            colorSupported = response.firstBool("color-supported") ?: true,
            duplexSupported = duplexSupported,
            sidesSupported = rawSides,
            maxCopies = maxCopies,
            inkSupplies = supplies,
            ippVersionsSupported = response.stringList("ipp-versions-supported").toSet(),
            jobCreationAttributesSupported = response.stringList("job-creation-attributes-supported").toSet(),
            operationsSupported = response.intList("operations-supported").toSet(),
            pwgRasterResolutionsSupported = pwgDpis,
            mediaTypesSupported = response.stringList("media-type-supported"),
            mediaSourcesSupported = response.stringList("media-source-supported")
        )
    }

    private fun extractDpiList(response: IppResponse, attrName: String): List<Int> =
        response.attributes[attrName].orEmpty()
            .mapNotNull { valItem ->
                val r = valItem as? IppValue.ResolutionVal ?: return@mapNotNull null
                if (r.crossFeed != r.feed || r.crossFeed <= 0) return@mapNotNull null
                val dpi = if (r.units == 4) (r.crossFeed * 2.54).roundToInt() else r.crossFeed
                dpi.takeIf { it in 72..2400 }
            }
            .distinct()
            .sorted()

    fun parseJobStatus(fallbackJobId: Int, response: IppResponse): IppJobStatus {
        val stateCode = response.firstInt("job-state") ?: 5
        return IppJobStatus(
            jobId = response.firstInt("job-id") ?: fallbackJobId,
            jobState = stateCode,
            stateLabel = jobStateLabel(stateCode),
            reasons = response.stringList("job-state-reasons").filter { it != "none" },
            impressionsCompleted = response.firstInt("job-impressions-completed"),
            impressionsTotal = response.firstInt("job-impressions")
        )
    }

    fun parseJobList(response: IppResponse): List<IppQueuedJob> {
        if (response.jobAttributeGroups.isNotEmpty()) {
            return response.jobAttributeGroups.mapNotNull { group ->
                val id = group["job-id"]?.firstNotNullOfOrNull { (it as? IppValue.IntVal)?.value }
                    ?: return@mapNotNull null
                val name = group["job-name"]?.firstNotNullOfOrNull { (it as? IppValue.StrVal)?.value }
                    ?.takeIf { it.isNotBlank() } ?: "Job #$id"
                val st = group["job-state"]?.firstNotNullOfOrNull { (it as? IppValue.IntVal)?.value } ?: 3
                val completed = group["job-impressions-completed"]?.firstNotNullOfOrNull { (it as? IppValue.IntVal)?.value }
                val total = group["job-impressions"]?.firstNotNullOfOrNull { (it as? IppValue.IntVal)?.value }
                IppQueuedJob(
                    jobId = id,
                    jobName = name,
                    jobState = st,
                    stateLabel = jobStateLabel(st),
                    impressionsCompleted = completed,
                    impressionsTotal = total
                )
            }
        }
        val ids = response.intList("job-id")
        if (ids.isEmpty()) return emptyList()
        val names = response.stringList("job-name")
        val states = response.intList("job-state")
        val completed = response.intList("job-impressions-completed")
        val totals = response.intList("job-impressions")
        return ids.mapIndexed { idx, id ->
            val st = states.getOrNull(idx) ?: 3
            IppQueuedJob(
                jobId = id,
                jobName = names.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: "Job #$id",
                jobState = st,
                stateLabel = jobStateLabel(st),
                impressionsCompleted = completed.getOrNull(idx),
                impressionsTotal = totals.getOrNull(idx)
            )
        }
    }

    private fun jobStateLabel(stateCode: Int): String = when (stateCode) {
        3 -> "queued"
        4 -> "held"
        5 -> "printing"
        6 -> "paused"
        7 -> "cancelled"
        8 -> "aborted"
        9 -> "completed"
        else -> "processing"
    }

    private fun decodeValue(tag: Int, raw: ByteArray, charset: Charset = StandardCharsets.UTF_8): IppValue = when (tag) {
        VAL_INTEGER, VAL_ENUM -> {
            if (raw.size == 4) IppValue.IntVal(readBeInt(raw, 0)) else IppValue.RawVal(tag, raw)
        }
        VAL_BOOLEAN -> {
            if (raw.size == 1) IppValue.BoolVal(raw[0].toInt() != 0) else IppValue.RawVal(tag, raw)
        }
        VAL_RESOLUTION -> {
            if (raw.size == 9) {
                IppValue.ResolutionVal(readBeInt(raw, 0), readBeInt(raw, 4), raw[8].toInt() and 0xFF)
            } else {
                IppValue.RawVal(tag, raw)
            }
        }
        VAL_RANGE_OF_INT -> {
            if (raw.size == 8) {
                IppValue.RangeVal(readBeInt(raw, 0), readBeInt(raw, 4))
            } else {
                IppValue.RawVal(tag, raw)
            }
        }
        VAL_TEXT_WITH_LANG, VAL_NAME_WITH_LANG -> decodeWithLanguage(tag, raw, charset)
        VAL_TEXT_NO_LANG, VAL_NAME_NO_LANG -> IppValue.StrVal(tag, String(raw, charset))
        in 0x40..0x4F -> IppValue.StrVal(tag, String(raw, StandardCharsets.UTF_8))
        else -> IppValue.RawVal(tag, raw)
    }

    private fun decodeWithLanguage(tag: Int, raw: ByteArray, charset: Charset): IppValue {
        if (raw.size < 4) return IppValue.RawVal(tag, raw)
        val langLen = readBeUShort(raw, 0)
        if (2 + langLen + 2 > raw.size) return IppValue.RawVal(tag, raw)
        val textLen = readBeUShort(raw, 2 + langLen)
        if (4 + langLen + textLen != raw.size) return IppValue.RawVal(tag, raw)
        return IppValue.StrVal(tag, String(raw, 4 + langLen, textLen, charset))
    }

    private fun truncateUtf8(s: String, maxBytes: Int): String {
        if (s.toByteArray(StandardCharsets.UTF_8).size <= maxBytes) return s
        val sb = StringBuilder()
        var bytesUsed = 0
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val charCount = Character.charCount(cp)
            val piece = s.substring(i, i + charCount)
            val pieceLen = piece.toByteArray(StandardCharsets.UTF_8).size
            if (bytesUsed + pieceLen > maxBytes) break
            sb.append(piece)
            bytesUsed += pieceLen
            i += charCount
        }
        return sb.toString()
    }

    private fun readBeUShort(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    private fun readBeInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun writeHeader(
        out: DataOutputStream,
        operationId: Int,
        requestId: Int,
        major: Int = VERSION_MAJOR,
        minor: Int = VERSION_MINOR
    ) {
        out.writeByte(major)
        out.writeByte(minor)
        out.writeShort(operationId)
        out.writeInt(requestId)
    }

    private fun writeStringAttr(out: DataOutputStream, tag: Int, name: String, value: String) {
        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
        val valBytes = value.toByteArray(StandardCharsets.UTF_8)
        out.writeByte(tag)
        out.writeShort(nameBytes.size)
        out.write(nameBytes)
        out.writeShort(valBytes.size)
        out.write(valBytes)
    }

    private fun writeIntAttr(out: DataOutputStream, tag: Int, name: String, value: Int) {
        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
        out.writeByte(tag)
        out.writeShort(nameBytes.size)
        out.write(nameBytes)
        out.writeShort(4)
        out.writeInt(value)
    }

    private fun writeBoolAttr(out: DataOutputStream, name: String, value: Boolean) {
        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
        out.writeByte(VAL_BOOLEAN)
        out.writeShort(nameBytes.size)
        out.write(nameBytes)
        out.writeShort(1)
        out.writeByte(if (value) 1 else 0)
    }

    private fun writeMediaColAttr(out: DataOutputStream, options: PrintJobOptions) {
        writeCollectionStart(out, "media-col")

        // Nested media-size collection in 1/100 mm units per PWG 5100.3
        writeStringAttr(out, VAL_MEMBER_ATTR_NAME, "", "media-size")
        writeCollectionStart(out, "")
        writeStringAttr(out, VAL_MEMBER_ATTR_NAME, "", "x-dimension")
        writeIntAttr(out, VAL_INTEGER, "", options.paperSize.widthMm * 100)
        writeStringAttr(out, VAL_MEMBER_ATTR_NAME, "", "y-dimension")
        writeIntAttr(out, VAL_INTEGER, "", options.paperSize.heightMm * 100)
        writeCollectionEnd(out)

        if (options.borderless) {
            for (marginAttr in listOf(
                "media-bottom-margin",
                "media-left-margin",
                "media-right-margin",
                "media-top-margin"
            )) {
                writeStringAttr(out, VAL_MEMBER_ATTR_NAME, "", marginAttr)
                writeIntAttr(out, VAL_INTEGER, "", 0)
            }
        }
        if (options.mediaType != MediaType.PLAIN) {
            writeStringAttr(out, VAL_MEMBER_ATTR_NAME, "", "media-type")
            writeStringAttr(out, VAL_KEYWORD, "", options.mediaType.ippValue)
        }
        if (options.paperSource != PaperSource.AUTO) {
            writeStringAttr(out, VAL_MEMBER_ATTR_NAME, "", "media-source")
            writeStringAttr(out, VAL_KEYWORD, "", options.paperSource.ippValue)
        }
        writeCollectionEnd(out)
    }

    private fun writeCollectionStart(out: DataOutputStream, attrName: String) {
        val nameBytes = attrName.toByteArray(StandardCharsets.UTF_8)
        out.writeByte(VAL_BEG_COLLECTION)
        out.writeShort(nameBytes.size)
        out.write(nameBytes)
        out.writeShort(0)
    }

    private fun writeCollectionEnd(out: DataOutputStream) {
        out.writeByte(VAL_END_COLLECTION)
        out.writeShort(0)
        out.writeShort(0)
    }
}
