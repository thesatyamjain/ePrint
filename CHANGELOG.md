# Changelog

All notable changes to **OpenPrint** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.1.0] - 2026-12-07

### Added
- **Over-the-Air (OTA) Updates:** GitHub Releases updater with SemVer comparison, 24-hour rate-limited background checks, manual update check & auto-check toggle in Print Settings, SHA-256 checksum verification, APK signing-certificate verification, and Android `FileProvider` install flow.
- **Real-Time Printhead Preview:** Live printhead carriage and progressive ink-reveal animation over the selected paper size and orientation during printing (`Preparing`, `Sending`, `PrinterProcessing`), with reduced-motion support.
- **Multi-Protocol Print & Scan Engines:** IPP/IPPS, ESC/P-R, URF (Apple Raster), PCL5, PostScript, ESC/POS, USB OTG, Bluetooth SPP, and eSCL network scanning with page reordering.
- **Android System Print Service:** System-wide `OpenPrintService` integration for printing from Chrome, Drive, Files, and Photos.
- **Dynamic Print & Scan Stage:** Collapsible controls sheet, pinch-to-zoom document preview, 3D paper turn/duplex flip preview, and printer tools/maintenance sheet.
- **CI/CD & Release Automation:** Automated build checks and GitHub Release publishing workflow with SHA-256 binary checksums.

### Changed
- **Studio Theme & Icons:** Migrated `StudioIcons` to vector drawables and refined surface, motion, and WCAG touch-target rhythm.
- **Print Progress UI:** Consolidated duplicate stage progress overlay into `JobProgressConsole` while keeping live carriage feedback on the stage.

### Fixed
- **Stage Layout & Recomposition:** Replaced nested `BoxWithConstraints` subcomposition wrappers in `PrintStageAndSheet` with `Box` + `onSizeChanged` so document loading, `Cancel`, and `Clear` updates render immediately without collapsing the sheet.
- **Printer Dropdown:** Fixed printer/scanner dropdown toggle when no device is currently discovered.
- **IPP Job Attributes:** Separated `includeSides` flag and capability-gated IPP job attributes for broader printer compatibility.

### Performance
- **ESC/P-R Raster Encoding:** Trimmed leading/trailing white bands and optimized page rendering.

[unreleased]: https://github.com/thesatyamjain/ePrint/compare/v0.1.0...HEAD
[0.1.0]: https://github.com/thesatyamjain/ePrint/releases/tag/v0.1.0
