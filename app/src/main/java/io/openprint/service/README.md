# Android System PrintService (`io.openprint.service`)

## Overview
Android system `PrintService` plugin (`OpenPrintService`) bridging Android's Print Spooler IPC (`PrinterDiscoverySession`, `PrintJob`) to OpenPrint's discovery and transport engine so any Android app can print directly to Wi-Fi LAN (IPP/IPPS, Raw TCP 9100 ESC/P-R) and USB OTG (ESC/P-R) printers.

Manifest & XML boundary (read-only context):
- [AndroidManifest.xml](../../../../AndroidManifest.xml) exports `.service.OpenPrintService` under `android.permission.BIND_PRINT_SERVICE` with `@xml/printservice` metadata.
- [printservice.xml](../../../../res/xml/printservice.xml) registers `io.openprint.ui.AddPrintersActivity` (`addPrintersActivity`) and `io.openprint.ui.PrintSettingsActivity` (`settingsActivity`).

## Interface
- `OpenPrintService.kt:OpenPrintService : PrintService` — OS-bound system service:
  - `onCreatePrinterDiscoverySession(): PrinterDiscoverySession` — creates per-session `OpenPrintDiscoverySession` collecting `PrinterDiscoveryCoordinator.scanAll(...)`, validating IDs (`onValidatePrinters`, supporting `snmp:`, `mdns:`, `ipp:`, `usb:`, and `manual:`), and tracking live status (`onStartPrinterStateTracking`).
  - `onPrintJobQueued(printJob: PrintJob)` — resolves target `DiscoveredPrinter`, opens spool `ParcelFileDescriptor`, transitions job state, and launches `PrintCoordinator.printSystemSpoolPdf(...)` (`Dispatchers.IO`).
  - `onRequestCancelPrintJob(printJob: PrintJob)` — cancels the coroutine `Job` (causing `PrintCoordinator` / `PageRenderer` cancellation unwind) and calls `printJob.cancel()`.
  - `onDestroy()` — marks `serviceDestroyed = true`, cancels `activeJobs` and `serviceScope`, and clears `mainHandler` callbacks.

## Invariants
- **Thread & Spooler IPC Contract**: `PrinterDiscoveryCoordinator.scanAll` and `PrintCoordinator` emit off-main-thread; `OpenPrintService` executes `serviceScope` on `Dispatchers.Main.immediate` and coalesces progress updates onto `mainHandler` (`Looper.getMainLooper()`) so all `PrintService`/`PrinterDiscoverySession`/`PrintJob` calls happen on the main thread.
- **State & Capability Preservation**: `onStartPrinterDiscovery` preserves previously resolved `PrinterCapabilities` in `knownPrinters` rather than overwriting them with `null` during ongoing scans; `safeAddPrinters`/`safeRemovePrinters` check `!isDestroyed`.
- **File Descriptor Cleanup**: `printJob.document.data` (`spoolPfd`) is closed immediately if cancelled or `start()` fails, and always closed in `finally` under `NonCancellable + Dispatchers.IO` before removing from `activeJobs`.
- **Saved vs. Ephemeral Printers**: Saved manual printers (`discoverySource == "Saved"` / `manual:`) stay visible as `STATUS_UNAVAILABLE` when offline until removed from `PrinterStore`; unreachable ephemeral LAN printers are removed, and `parsePrinterIdFallback` reconstructs `snmp:`, `mdns:`, `ipp:`, and `usb:` printer IDs.
- **Cancellation Note**: Cancelling a system print job cancels the local coroutine and spool transfer (`PrintCoordinator`), whereas remote `IppClient.cancelJob` is invoked explicitly only from the companion UI (`MainActivity`).

## Side Effects
- Mutates `knownPrinters` and `activeJobs` (`ConcurrentHashMap`), reads `PrinterStore`, reads/closes spool `ParcelFileDescriptor`s, invokes Android Print Spooler IPC callbacks, and executes discovery/TCP/IPP/USB print I/O via `engine`.

## Verification
- Pure mapping/ID/alias unit tests live in `ServiceAndUiHelpersTest` (`.\gradlew.bat testDebugUnitTest --tests "io.openprint.ui.ServiceAndUiHelpersTest" --no-daemon --console=plain`); OS `PrintSpooler` binder discovery, job queueing, and cancellation require enabling **OpenPrint LAN Service** in Android System Printing settings on a device/emulator.
