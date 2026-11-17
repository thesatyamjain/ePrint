# OpenPrint Package (`io.openprint`)

## Overview
Root Android application package grouping OpenPrint Studio's headless print/scan engine, Jetpack Compose user interface, and Android `PrintService` integration.

## Subdirectories & Boundaries
- `engine`: [./engine/README.md](./engine/README.md) - Domain models, LAN/USB/eSCL discovery, IPP/ESC/P-R/PWG codecs, raster pipeline, and job execution coordinator.
- `ui`: [./ui/README.md](./ui/README.md) - Jetpack Compose companion app screens (`MainActivity`, `AddPrintersActivity`, `PrintSettingsActivity`, `ScanAndCaptureSheet`, `PrinterToolsSheet`) and visual design system.
- `service`: [./service/README.md](./service/README.md) - Android system `OpenPrintService` plugin bridging OS print dialogs to OpenPrint discovery and `PrintCoordinator`.
