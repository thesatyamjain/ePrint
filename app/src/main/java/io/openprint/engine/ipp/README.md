# Engine IPP (`io.openprint.engine.ipp`)

## Overview
Clean-room [RFC 8010](https://datatracker.ietf.org/doc/html/rfc8010) / [RFC 8011](https://datatracker.ietf.org/doc/html/rfc8011) Internet Printing Protocol (IPP/1.1 and IPP/2.0) binary codec and `suspend` HTTP/HTTPS (`IPPS`) client supporting capability querying, `Print-Job`, `Create-Job` + `Send-Document`, job status polling, and job cancellation.

## Interface
- `IppCodec.kt:IppCodec` — IPP constants (`OP_*`, group/value tags, `CAPABILITY_ATTRIBUTES`, `JOB_STATUS_ATTRIBUTES`), `IppValue`, `IppResponse`, `IppJobStatus`, packet builders (`buildGetPrinterAttributesRequest`, `buildPrintJobHeader`, `buildCreateJobRequest`, `buildSendDocumentHeader`, `buildCancelJobRequest`, `buildGetJobAttributesRequest`), and parsers (`parseResponse`, `parseCapabilities`, `parseJobStatus`).
- `IppClient.kt:IppClient.IppHttpException`, `IppClient.IppStatusException`, `IppClient.PrintJobResult`.
- `IppClient.kt:IppClient.getCapabilities(printer: DiscoveredPrinter): Result<PrinterCapabilities>` (`suspend`).
- `IppClient.kt:IppClient.printDocument(printer: DiscoveredPrinter, documentFormat: String, options: PrintJobOptions, payloadLength: Long = -1L, streamWriter: (OutputStream) -> Unit): Result<PrintJobResult>` (`suspend`).
- `IppClient.kt:IppClient.getJobStatus(printer: DiscoveredPrinter, jobId: Int): Result<IppCodec.IppJobStatus>` (`suspend`).
- `IppClient.kt:IppClient.cancelJob(printer: DiscoveredPrinter, jobId: Int): Result<Boolean>` (`suspend`).
- `IppClient.kt:IppClient.clampOptionsToCapabilities(options, caps)` & `IppClient.isPrivateOrLocalHost(rawHost)` (`internal`).

## Invariants
- `IppCodec.kt:parseResponse` requires `>= 9` bytes, major version `1..2`, a non-zero group tag, and terminating `TAG_END_OF_ATTRIBUTES` (`0x03`); honors response `attributes-charset` and ignores nested collection member attributes at top level.
- `IppCodec.kt:buildJobCreationHeader` truncates `job-name` to `<= 127` UTF-8 bytes without splitting code points, clamps `copies` to `1..maxCopies.coerceIn(1, 999)`, and emits `media-col` (PWG 5100.3, zero margins when `borderless`, `media-type`, `media-source`) only when extended media options are active and `"media-col"` is allowed.
- `IppClient.kt`: All `suspend` functions switch to `Dispatchers.IO` internally and preserve/rethrow `CancellationException` (`runCatchingCancellable`) instead of converting cancellation into `Result.failure`.
- `IppClient.kt:printDocument` clamps color/duplex via `clampOptionsToCapabilities`, never retries `0x040A` (`document-format-not-supported`), and falls back on `0x0503` (version), `0x040B` (`client-error-attributes-or-values-not-supported`), `0x040E` (`client-error-conflicting-attributes`), and `Create-Job` + `Send-Document`.
- `IppClient.kt:postIpp` caps response bodies at `8 MiB` (`MAX_IPP_RESPONSE_BYTES`), and `configureLanSelfSignedTls` installs a per-connection trust-all `X509TrustManager` **only** when `printer.isIpps && isPrivateOrLocalHost(url.host)` (LAN RFC 1918 / link-local / `.local` hosts; public hosts use standard platform TLS verification).

## Side Effects
- Executes synchronous HTTP/HTTPS `POST` requests (`Content-Type: application/ipp`, `Connection: close`, 5 s connect, 10–60 s read timeouts) inside `withContext(Dispatchers.IO)`.
- `IppClient.nextRequestId` increments a process-wide `AtomicInteger` per IPP request.

## Verification
- Unit & loopback HTTP server tests (`IppCodecTest`, `LoopbackMockPrinterTest`): `.\gradlew.bat testDebugUnitTest --tests "io.openprint.engine.ipp.*" --tests "io.openprint.engine.LoopbackMockPrinterTest" --no-daemon --console=plain`.
