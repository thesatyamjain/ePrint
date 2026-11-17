# Engine Raster (`io.openprint.engine.raster`)

## Overview
Document staging, format sniffing, Android page/layout rendering (`PageRenderer`), PWG Raster v2 encoding (`PwgRasterEncoder`), and Epson ESC/P-R Raw TCP/9100 & REMOTE1 maintenance framing (`EscprEncoder`).

## Interface
- `PageRenderer.kt:PageRenderer` — `SourceKind` (`PDF`, `IMAGE`, `TEXT`), `SniffedType` (`PDF`, `IMAGE`, `TEXT`, `ARCHIVE_OR_OFFICE`, `UNKNOWN`), `DocumentInfo`, and `GridSlot`.
- `PageRenderer.kt:PageRenderer.inspectDocument(context, uri, displayName)` — stages `content://` or `file://` URIs to cache, sniffs magic bytes/extensions, and returns `Result<DocumentInfo>`.
- `PageRenderer.kt:PageRenderer.parsePageRange(spec, totalPages)` — parses 1-based range specs (e.g. `"1-3, 5, 8-6"`) into ordered 0-based indices; internal helpers `isValidPageRangeSpec`, `computeOutputPageCount`, `effectivePixelSize`, `buildColorAdjustmentArray`, `computeGridSlots`, `paginateText`, `computeFitTransform`, `sniffSourceKind`.
- `PageRenderer.kt:PageRenderer.renderPageBitmap(...)` & `renderComposedPageBitmap(...)` — render single or composed (`STANDARD`, `TWO_UP`, `FOUR_UP`, `ID_CARD_2IN1`, `PASSPORT_GRID`) pages to white-backed `ARGB_8888` bitmaps with EXIF orientation, rotation, and BCS color-matrix adjustments.
- `PageRenderer.kt:PageRenderer.renderPfdPagesToBitmaps(...)` — streams `ParcelFileDescriptor` PDF pages via `PdfRenderer` and recycles each bitmap after `onPage` returns.
- `PageRenderer.kt:PageRenderer.renderNozzleCheckBitmap(widthPx, heightPx)`, `renderAlignmentPatternBitmap(widthPx, heightPx)`, `encodeBitmapToJpegBytes(bitmap, quality)`.
- `PwgRasterEncoder.kt:PwgRasterEncoder` — `HEADER_SIZE_BYTES` (`1796`), `SYNC_BYTES` (`"RaS2"`), `writeStreamHeader(out)`, `writePage(out, width, height, argbPixels, options, totalPages, mediaNameOverride)`, `buildPageHeader(...)`, and internal `encodePackBitsRow(...)`.
- `EscprEncoder.kt:EscprEncoder` — `RAW_PORT` (`9100`), `ESCPR_BASE_DPI` (`360`), `writeJobHeader(out, widthPx, heightPx, options)`, `writePageStart(out)`, `writeRasterBand(out, y, x, rgbScanlines, compressed)`, `writePageRasterData(out, width, height, argbPixels, isColor, compress)`, `writePageEnd(out, hasMorePages)`, `writeJobEnd(out, duplexEnabled)`, `buildHardwareHeadCleanCommand()`, `buildHardwarePowerCleanCommand()`, `buildHardwareNozzleCheckCommand()`.

## Invariants
- `PageRenderer.kt:PageRenderer.inspectDocument` deletes the staged temp file on any error; `stageUriToCache` prunes files in `cacheDir/openprint_staged` older than 15 minutes and rejects empty (`<= 0` bytes) streams.
- `PageRenderer.kt:PageRenderer` caps decoded image pixel count at `MAX_DECODE_PIXELS` (`16_777_216L`) with `inSampleSize` OOM retries and caps text reads at `MAX_TEXT_BYTES` (`2 * 1024 * 1024`).
- `PageRenderer.kt:PageRenderer.parsePageRange` falls back to all pages (`0 until totalPages`) when `spec` is blank or syntactically invalid, and returns an empty list when a syntactically valid spec selects no pages in `1..totalPages`.
- `PwgRasterEncoder.kt:PwgRasterEncoder.writePage` and `buildPageHeader` require positive `width`, `height`, and `dpi`, verify `argbPixels.size >= width * height`, composite alpha over white, encode `sRGB` (24-bpp) or `sGray` (8-bpp) with `repeatCount <= 256` and PackBits runs up to 128 pixels, and write a 1796-byte big-endian PWG 5102.4 header.
- `EscprEncoder.kt:EscprEncoder.writePageRasterData` requires `height <= 0xFFFF` and `width <= 0xFFFF + 21845`, slices rows into `<= 21845`-pixel RGB24 bands (`dsnd` max payload 65535 bytes), replicates luma to `R=G=B` in monochrome mode, and falls back to uncompressed `dsnd` when PackBits RLE does not shrink the band.

## Side Effects
- `PageRenderer.kt:PageRenderer.inspectDocument` / `stageUriToCache` reads from `ContentResolver` or local files and creates/deletes temporary files under `context.cacheDir/openprint_staged`; `decodeOrientedFileBitmap` may invoke `System.gc()` on `OutOfMemoryError`.
- `PwgRasterEncoder.kt:PwgRasterEncoder` and `EscprEncoder.kt:EscprEncoder` write binary raster/control frames to caller-supplied `OutputStream`s.

## Verification
- Run: `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon --console=plain`
