# Changelog

All notable updates to **OpenPrint** are listed here in plain, easy-to-read language.

## [Unreleased]

## [0.1.5] - 2027-01-01

### Improvements & Fixes
- Fixed garbled characters (`·`, `×`, `…`, `—`) across the print UI.
- Improved Wi-Fi two-sided printing fallback for multi-page JPEG jobs in both the app and Android's print service.
- Added content-aware orientation (`Auto` follows portrait/landscape documents) and layout suggestions/gating.
- Moved the close document button into the top header and centered the document filename and Reset Zoom button.

## [0.1.0] - 2026-12-07

### What's New
- **Automatic App Updates:** OpenPrint can now check for new versions and let you download and install updates right inside the app (with built-in security verification). You can also check manually anytime in **Print Settings**.
- **Live Printing Preview:** While printing, you can watch a live printhead sweep across your selected paper size as each page prints.
- **Broad Printer & Scanner Support:** Print over Wi-Fi, USB, or Bluetooth across popular home and office printers, and scan multi-page documents from network scanners with easy page reordering.
- **Print from Any App:** Use OpenPrint directly from Android's system print menu in Chrome, Drive, Files, and Photos.
- **Interactive Document Preview:** Pinch to zoom, flip through pages with realistic page-turn animations, and collapse or expand the print controls whenever you need more space.

### Improvements & Fixes
- **Instant Document Loading & Clearing:** Fixed an issue where opening, cancelling, or clearing a document didn't update on screen until you dragged the bottom controls sheet down.
- **Printer List Toggle:** Fixed the printer dropdown button so you can open and close the printer list even when no printer is connected yet.
- **Cleaner Print Progress:** Removed duplicate progress bars while printing so status and page counts stay clear in one place.
- **Better Two-Sided & Faster Printing:** Improved printer compatibility for two-sided jobs and sped up page preparation by skipping blank white margins.

[unreleased]: https://github.com/thesatyamjain/ePrint/compare/v0.1.0...HEAD
[0.1.0]: https://github.com/thesatyamjain/ePrint/releases/tag/v0.1.0
