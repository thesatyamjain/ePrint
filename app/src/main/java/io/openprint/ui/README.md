# OpenPrint UI (`io.openprint.ui`)

## Overview
Jetpack Compose companion app hosting three top-level workspace tabs under `MainActivity` (**Print**, **Scan & Camera**, and **Tools & Wi-Fi**), plus manual printer onboarding (`AddPrintersActivity`) and settings (`PrintSettingsActivity`).

## Interface
- Subdirectories:
  - [theme](./theme/README.md) — Light-only Material 3 design system (`OpenPrintTheme`, `StudioPalette`, `enableStudioEdgeToEdge()`, and custom geometric `Canvas` `StudioIcons`).
- `MainActivity.kt:MainActivity` — Entry `ComponentActivity` handling `ACTION_VIEW` / `ACTION_SEND` / `ACTION_SEND_MULTIPLE` share intents, Android SAF (`Storage Access Framework`) document/photo/ID-back picking, live page/layout/BCS preview (`PageRenderer.renderComposedPageBitmap`), print job progress & cancellation (`PrintCoordinator` + `IppClient.cancelJob`), and maintenance confirmation dialogs (`HEAD_CLEANING`, `POWER_CLEAN`). Also declares `FileProvider` integration (`${applicationId}.fileprovider` -> `@xml/file_paths`) for camera captures.
- `ScanAndCaptureSheet.kt:ScanAndCaptureSheet(...)` & `CapturedScanPage` — Tab content composable (named `*Sheet` by convention) for LAN eSCL scanner discovery (`MdnsDiscovery.discoverScanners`), manual eSCL host setup, runtime `CAMERA` permission + `FileProvider` `TakePicture`, gallery photo import, monochrome/contrast enhancement & rotation (`DocumentScanProcessor`), multi-page PDF export, and direct bitmap printing (`PrintCoordinator.printBitmaps`).
- `PrinterToolsSheet.kt:PrinterToolsSheet(...)` — Tab content composable for printhead maintenance triggers (`NOZZLE_CHECK`, `HEAD_CLEANING`, `POWER_CLEAN`, `PRINTHEAD_ALIGNMENT`), SNMP Printer-MIB diagnostics (`SnmpDiscovery.queryPrinterDiagnostics`), printer embedded web console launch, and Wi-Fi Direct `WIFI:` QR parsing/connection suggestion (`PrinterDiagnostics`).
- `AddPrintersActivity.kt:AddPrintersActivity` — Standalone & PrintService `addPrintersActivity` returning `Activity.RESULT_OK` when a manual IPv4/IPv6/URI printer is verified (`TCP`/`SNMP`/`IPP`) and saved in `PrinterStore`.
- `PrintSettingsActivity.kt:PrintSettingsActivity` — Standalone & PrintService `settingsActivity` toggling SNMP UDP/161 discovery and ESC/P-R Raw 9100 fallback flags in `PrinterStore`.

## Invariants
- **Threading & Cancellation**: UI actions launch coroutines in Compose `rememberCoroutineScope()`, dispatching blocking work onto `Dispatchers.IO` or `engine` `suspend` functions while updating Compose UI state on the main thread (`runOnUiThread` / main dispatcher); `MainActivity` guards `jobState` updates with `activePrintJob === currentJob`. (Note: job state lives in Activity Compose state/rememberSaveable rather than a `ViewModel`, so destroying the Activity cancels active foreground jobs while `PrintOptionsSaver` preserves user options across configuration changes.)
- **Capability Clamping & Validation**: `MainActivity` clamps options (`colorSupported`, `duplexSupported`, `maxCopies`) before submission; `AddPrintersActivity` and `ScanAndCaptureSheet` validate hostnames/ports before probing (`1..65535`).
- **Resource & Temp Caches**: `MainActivity` prunes `cacheDir/openprint_shared` after 15 minutes; `ScanAndCaptureSheet` downsamples decoded captures/scans (`<= 2048px` / `2200px`) and deletes exported cache PDFs on share cleanup (orphaned `camera_captures/` files after process death rely on OS cache eviction).

## Side Effects
- Launches Android SAF pickers, `ACTION_VIEW` browser URLs, Wi-Fi Settings, runtime `CAMERA` permission prompts, and background discovery/print/scan/diagnostics network I/O via `io.openprint.engine`.
- Persists saved printers & settings via `PrinterStore` and writes/deletes temporary files in `context.cacheDir`.

## Verification
- Pure state-saver, clamping, layout-aspect, and input-parser unit tests: `.\gradlew.bat testDebugUnitTest --tests "io.openprint.ui.ServiceAndUiHelpersTest" --no-daemon --console=plain` (Compose UI interaction, SAF, camera capture, and printer confirmation dialogs are verified manually on-device).
