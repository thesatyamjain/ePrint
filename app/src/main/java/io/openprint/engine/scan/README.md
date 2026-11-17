# Engine Scan (`io.openprint.engine.scan`)

## Overview
Clean-room Mopria / PWG eSCL (`AirScan` HTTP/HTTPS document scanning) client (`EsclScannerClient`) and bitmap post-processing / PDF & JPEG export utilities (`DocumentScanProcessor`).

## Interface
- `EsclScannerClient.kt:EsclScannerEndpoint` (`id`, `name`, `host`, `port`, `rootPath`, `useTls`, `model`, `discoverySource`), `EsclCapabilities` (`makeAndModel`, `colorModes`, `resolutionsDpi`, `sources`, `formatsSupported`, `maxWidth300ths`, `maxHeight300ths` in `ThreeHundredthsOfInches` [1/300 in]), and `EsclScannerClient.EsclHttpException`.
- `EsclScannerClient.kt:EsclScannerClient.parseCapabilitiesXml(xml: String): EsclCapabilities` & `buildScanSettingsXml(...)`.
- `EsclScannerClient.kt:EsclScannerClient.getCapabilities(endpoint: EsclScannerEndpoint): Result<EsclCapabilities>` (`suspend`).
- `EsclScannerClient.kt:EsclScannerClient.scanPage(endpoint, dpi = 300, colorMode = "RGB24", source = "Platen", format = "image/jpeg", width300ths = 2480, height300ths = 3508): Result<ByteArray>` (`suspend`).
- `EsclScannerClient.kt:EsclScannerClient.resolveJobUrl(scanJobsUrl, locationHeader, endpoint): String` (`internal`).
- `DocumentScanProcessor.kt:DocumentScanProcessor.enhanceDocumentBitmap(source: Bitmap, highContrastMono: Boolean, rotationDegrees: Int = 0): Bitmap`.
- `DocumentScanProcessor.kt:DocumentScanProcessor.saveBitmapsAsPdf(context: Context, bitmaps: List<Bitmap>, outFile: File): File` & `saveBitmapAsJpeg(bitmap: Bitmap, outFile: File, quality: Int = 92): File`.

## Invariants
- `EsclScannerClient.kt:parseCapabilitiesXml` blocks XXE (XML External Entity) attacks by rejecting `<!DOCTYPE`/`<!ENTITY` and configuring `FEATURE_SECURE_PROCESSING` + `disallow-doctype-decl` on `DocumentBuilderFactory`.
- `EsclScannerClient.kt:buildScanSettingsXml` clamps `dpi >= 75`, dimensions `>= 16` (`ThreeHundredthsOfInches`), and XML-escapes string values.
- `EsclScannerClient.kt:resolveJobUrl` enforces that the `Location` URL matches `endpoint.useTls` scheme (`http`/`https`), `endpoint.host`, and `endpoint.port` (preventing scheme or port escalation).
- `EsclScannerClient.kt`: `getCapabilities` and `scanPage` switch internally to `Dispatchers.IO`, bound reads to `2 MiB` XML / `64 MiB` scan payload (`readBounded`), retry `503 Retry-After` up to 8 attempts, and clean up `ScanJobs` via `DELETE` inside `NonCancellable` while rethrowing `CancellationException`.
- `EsclScannerClient.kt:executeHttp`: Self-signed TLS trust-all bypass applies strictly when `IppClient.isPrivateOrLocalHost(targetUrl.host)` is `true` (local LAN scanners only).
- `DocumentScanProcessor.kt:saveBitmapsAsPdf` requires a non-empty bitmap list, draws aspect-fitted A4 (`595x842` pt) pages, and always closes `PdfDocument` in `finally`.

## Side Effects
- `EsclScannerClient` executes HTTP/HTTPS `GET`, `POST`, and `DELETE` network requests on `Dispatchers.IO`.
- `DocumentScanProcessor` creates parent directories and writes PDF/JPEG output files to disk.

## Verification
- Unit & loopback HTTP eSCL server tests (`EsclScannerTest`): `.\gradlew.bat testDebugUnitTest --tests "io.openprint.engine.scan.EsclScannerTest" --no-daemon --console=plain`.
