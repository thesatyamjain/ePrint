# Engine Model (`io.openprint.engine.model`)

## Overview
Immutable domain models, enums, capability descriptors, and job-state types shared across printer discovery, IPP/ESC/P-R/USB transports, rasterization, and UI layers.

## Interface
- `PrinterModels.kt:PrinterTransport` — transport enum (`IPP`, `IPPS`, `RAW_ESCPR`, `USB_ESCPR`) with display labels.
- `PrinterModels.kt:PaperSize` — standard media sizes (`A4`, `LETTER`, `LEGAL`, `A5`, `PHOTO_4X6`, `PHOTO_5X7`, `CD_DVD`) with `pixelWidth(dpi)`, `pixelHeight(dpi)`, `effectiveWidth(dpi, orientation)`, `effectiveHeight(dpi, orientation)`, `milsWidth()`, `milsHeight()`, `resolvePwgMediaName(supportedMedia)`, and `PaperSize.fromPwgMedia(pwgName)`.
- `PrinterModels.kt:ColorMode` — `COLOR`, `MONOCHROME` mapped to IPP `print-color-mode` keywords.
- `PrinterModels.kt:DuplexMode` — `SIMPLEX`, `LONG_EDGE`, `SHORT_EDGE` mapped to IPP `sides` keywords.
- `PrinterModels.kt:PrintQuality` — `DRAFT` (3), `NORMAL` (4), `HIGH` (5) IPP enums.
- `PrinterModels.kt:MediaType` — `PLAIN`, `GLOSSY_PHOTO`, `MATTE_PHOTO`, `CD_DVD` with `ippValue` and `escprId`.
- `PrinterModels.kt:PaperSource` — `AUTO`, `FRONT_CASSETTE`, `REAR_FEED`, `CD_TRAY` with `ippValue`, `escprTrayType`, and `escprTrayNum`.
- `PrinterModels.kt:PageOrientation` — `AUTO`, `PORTRAIT`, `LANDSCAPE`.
- `PrinterModels.kt:PageLayoutMode` — `STANDARD`, `TWO_UP`, `FOUR_UP`, `ID_CARD_2IN1`, `PASSPORT_GRID`.
- `PrinterModels.kt:MaintenanceAction` & `PrinterModels.kt:MaintenanceResult` — maintenance action enum (`NOZZLE_CHECK`, `HEAD_CLEANING`, `POWER_CLEAN`, `PRINTHEAD_ALIGNMENT`) and outcome payload.
- `PrinterModels.kt:InkSupply` — ink marker name, optional ARGB color hex, and `levelPercent`.
- `PrinterModels.kt:PrinterCapabilities` — parsed printer capability record with `supportsPdf`, `supportsPwgRaster`, `supportsJpeg`, `prefersIpp2`, `supportsOperation(opId)`, `resolvePwgDpi(preferredDpi)`, and `supportsSides(sidesIppValue)`.
- `PrinterModels.kt:DiscoveredPrinter` — printer endpoint descriptor with `isIpps`, `isUsb`, `normalizedPath()`, `ippHttpUrl()`, and `ippPrinterUri()`.
- `PrinterModels.kt:PrintJobOptions` — job configuration (defaults: `copies = 1`, `paperSize = PaperSize.A4`, `dpi = 300`, `fitToPage = true`, `layoutMode = PageLayoutMode.STANDARD`).
- `PrinterModels.kt:JobState` — sealed job progress hierarchy (`Idle`, `Preparing`, `Sending`, `PrinterProcessing`, `Completed`, `Cancelled`, `Failed`).

## Invariants
- `PrinterModels.kt:PaperSize.pixelWidth` and `pixelHeight` coerce results to `>= 1` px; `effectiveWidth` / `effectiveHeight` enforce `min`/`max` ordering for `PORTRAIT` and `LANDSCAPE` orientations.
- `PrinterModels.kt:PaperSize.resolvePwgMediaName` matches trimmed case-insensitive aliases and falls back to the enum's `pwgMediaName` when `supportedMedia` is null, empty, or unmatched.
- `PrinterModels.kt:PrinterCapabilities.prefersIpp2` is `true` when `ippVersionsSupported` is empty or contains `"2.*"`; `supportsOperation(opId)` returns `true` when `operationsSupported` is empty.
- `PrinterModels.kt:PrinterCapabilities.resolvePwgDpi` selects the closest supported DPI, breaking ties in favor of the higher DPI.
- `PrinterModels.kt:DiscoveredPrinter.isIpps` is `true` when `transport == PrinterTransport.IPPS || port == 443`; `isUsb` is `true` when `transport == PrinterTransport.USB_ESCPR || !usbDeviceName.isNullOrBlank()`.
- `PrinterModels.kt:DiscoveredPrinter.ippHttpUrl` and `ippPrinterUri` bracket IPv6 hosts containing `:` and normalize `normalizedPath()` to start with `/`.

## Side Effects
- None (pure immutable data types and geometry/URI helpers).

## Verification
- Run: `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon --console=plain`
