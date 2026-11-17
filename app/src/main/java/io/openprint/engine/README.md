# Print Engine (`io.openprint.engine`)

## Overview
Headless printing, discovery coordination, and hardware maintenance engine shared by `io.openprint.ui` and `io.openprint.service`. `PrintCoordinator` negotiates wire plans (`IPP_PDF -> IPP_PWG_RASTER -> IPP_JPEG -> RAW_9100_ESCPR` or `USB_ESCPR`), while consumer packages also invoke subpackage entrypoints (`discovery`, `ipp`, `raster`, `usb`, `scan`, `model`) directly for capability probing, cancellation, diagnostics, and eSCL scanning.

## Interface
- `PrintCoordinator.kt:PrintCoordinator.WirePlan` — transport/format plan enum (`IPP_PDF`, `IPP_PWG_RASTER`, `IPP_JPEG`, `RAW_9100_ESCPR`, `USB_ESCPR`).
- `PrintCoordinator.kt:PrintCoordinator.selectWirePlan(printer, isPdfSource, capabilities, allowEscprFallback, preferredTransport)` — chooses initial `WirePlan` from transport overrides and queried `PrinterCapabilities`.
- `PrintCoordinator.kt:PrintCoordinator.printDocumentInfo(context, printer, docInfo, options, secondaryIdBackBitmap = null, onState: (JobState) -> Unit)` (`suspend`) — executes a staged `PageRenderer.DocumentInfo` job (`Dispatchers.IO`), emitting `JobState` updates.
- `PrintCoordinator.kt:PrintCoordinator.printBitmaps(context, printer, bitmaps, options, onState: (JobState) -> Unit)` (`suspend`) — prints in-memory `Bitmap` pages via raster wire plans (`IPP_PWG_RASTER`, `IPP_JPEG`, `RAW_9100_ESCPR`, `USB_ESCPR`).
- `PrintCoordinator.kt:PrintCoordinator.printSystemSpoolPdf(context, printer, pfd, options, isCancelled, onProgress): Result<String>` (`suspend`) — executes an Android `PrintSpooler` PDF `ParcelFileDescriptor` job on `Dispatchers.IO`.
- `PrintCoordinator.kt:PrintCoordinator.runMaintenance(context, printer, action): MaintenanceResult` (`suspend`) — executes `NOZZLE_CHECK`, `HEAD_CLEANING`, `POWER_CLEAN`, or `PRINTHEAD_ALIGNMENT` on `Dispatchers.IO` via USB OTG REMOTE1, TCP 9100 REMOTE1, or IPP test-sheet printing.
- Subpackages:
  - [model](./model/README.md) — Domain models, enums, media/layout/maintenance types, and PWG/pixel geometry helpers.
  - [discovery](./discovery/README.md) — mDNS (`NsdManager`), SNMPv1/v2c probes & Printer-MIB diagnostics, `PrinterStore`, and Wi-Fi Direct QR helpers.
  - [ipp](./ipp/README.md) — `IppCodec` (RFC 8010/8011) and `IppClient` HTTP/IPPS client.
  - [raster](./raster/README.md) — `PageRenderer`, `PwgRasterEncoder`, and `EscprEncoder` (`ESC/P-R`, `EJL`, `REMOTE1`).
  - [usb](./usb/README.md) — `UsbPrinterTransport` (`USB_CLASS_PRINTER == 7` bulk-OUT & `UsbPermissionReceiver`).
  - [scan](./scan/README.md) — `EsclScannerClient` and `DocumentScanProcessor` (Mopria eSCL scanning & PDF/JPEG export).

## Invariants
- `PrintCoordinator.kt:printDocumentInfo` bypasses raw `IPP_PDF` passthrough whenever transforms are active (`pageRangeSpec`, non-`STANDARD` `layoutMode`, non-`AUTO` `orientation`, rotation, BCS adjustments, `borderless`, `!fitToPage`, or non-null `secondaryIdBackBitmap`), jumping directly to `IPP_PWG_RASTER`, `IPP_JPEG`, or `RAW_9100_ESCPR` if enabled.
- `PrintCoordinator.kt:resolveIppPrinterAndCaps` skips IPP probing for USB, explicit `USB_ESCPR`, or explicit `RAW_ESCPR` preferences, probes IPPS on HTTP `426 Upgrade Required`, and aborts IPP/IPPS probe loops early on `isUnreachableSocketError`.
- `PrintCoordinator.kt:executeWithPlanFallbacks` rethrows `CancellationException` immediately, skips `IPP_JPEG` after socket-unreachable errors, and falls back to `RAW_9100_ESCPR` only for non-`USB_ESCPR` initial plans when `PrinterStore.isEscprFallbackEnabled(context)` is `true` and `preferredTransport == null`.
- `PrintCoordinator.kt`: PWG-Raster stages to temp files (retrying at `300` DPI on `OutOfMemoryError` if `dpi > 300`), clamps PWG and ESC/P-R options against `PrinterCapabilities` via `IppClient.clampOptionsToCapabilities`, forces `EscprEncoder.ESCPR_BASE_DPI` (`360`) for ESC/P-R, and recycles rendered page bitmaps in `finally`.
- `PrintCoordinator.kt`: All `suspend` entrypoints preserve and rethrow `CancellationException` (`printSystemSpoolPdf`, `runMaintenance`, `IppClient` calls). Note: `awaitIppJobCompletion` polls up to 15s during `printDocumentInfo`/`printBitmaps`; `printSystemSpoolPdf` completes upon IPP acceptance without waiting for paper-out spool completion.

## Side Effects
- Creates and deletes temporary files (`openprint_pwg_*.bin`, `openprint_sys_pdf_*.pdf`, `openprint_sys_pwg_*.bin`) in `context.cacheDir`.
- Opens IPP/IPPS HTTP requests (`IppClient`), raw TCP `9100` sockets (`5` s connect, `30` s read timeout; `3` s / `10` s for maintenance), and USB OTG bulk-OUT streams (`UsbPrinterTransport`).
- `awaitIppJobCompletion` polls `IppClient.getJobStatus` up to 15 times at 1 s intervals on `Dispatchers.IO`.

## Verification
- Unit tests (`LoopbackMockPrinterTest`, `IppCodecTest`, `SnmpCodecTest`, `EscprEncoderTest`, `PwgRasterEncoderTest`, `PageLayoutTest`, `PageFormatSniffTest`, `EsclScannerTest`): `.\gradlew.bat testDebugUnitTest --no-daemon --console=plain` (or `./gradlew testDebugUnitTest --no-daemon --console=plain` on macOS/Linux).
