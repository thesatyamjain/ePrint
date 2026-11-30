# OpenPrint

**Driverless LAN printing and scanning for Android — no cloud, no accounts, no vendor binaries.**

`Version 1.0.0` · `~1.6 MB APK` · `Android 8.0+ (API 26)` · `Apache-2.0`

OpenPrint implements the standard IPP and eSCL (AirScan) protocols directly on-device. It discovers AirPrint and Mopria-compatible printers on your local network via mDNS, connects over Wi-Fi or USB OTG, and exports scanned documents to PDF — all without leaving your LAN.

---

## Features

### Print
- **LAN discovery** via mDNS (`_ipp._tcp`, `_ipps._tcp`) — Bonjour / Avahi compatible
- **Manual printer entry** by host and port
- **IPP / IPPS** (RFC 8010 / 8011) over plain HTTP or LAN-scoped TLS
- **Raster & legacy formats**: PWG Raster (5102.4), PDF, Apple URF, ESC/P-R (Epson), PCL5, PostScript, and ESC/POS (thermal)
- **USB OTG & Bluetooth**: ESC/P-R via Raw TCP 9100 and USB OTG (`bInterfaceClass == 7`), plus Bluetooth SPP for ESC/POS thermal printers
- **Duplex** (long-edge / short-edge) with live 3D flip-side preview
- **Page range selection**, N-up layouts (2-up / 4-up), ID-card 2-in-1
- **Brightness / Contrast / Saturation** adjustments; borderless and fit-to-page
- **Real-time job cancellation** via IPP `Cancel-Job`
- **SNMP printer discovery** (RFC 3805) — ink/toner levels, serial number, page counts
- **Vernier printhead calibration** and nozzle-check patterns (ESC/P-R)

### Scan
- **eSCL / AirScan** (Mopria PWG/eSCL 2.6) — flatbed platen and ADF
- **Camera capture** as an alternative input (no scanner required)
- **4-point perspective crop** and deskew per page
- **Brightness / Contrast / Saturation** per-page correction
- **Multi-page batch**: reorder pages with Move Up / Move Down before export
- **PDF export** via Android Storage Access Framework

---

## Build

**Requirements**: JDK 17+, Android SDK `compileSdk = 35`, Build-Tools `35.0.0`.

```bat
# Windows
.\gradlew.bat assembleRelease

# macOS / Linux
./gradlew assembleRelease
```

Release APK: `app/build/outputs/apk/release/app-release.apk`

**Run unit tests** (codecs, loopback IPP/SNMP/eSCL servers, layout math, UI helpers):

```bat
.\gradlew.bat testDebugUnitTest
```

Covered test suites: `IppCodecTest`, `EsclScannerTest`, `PageFormatSniffTest`, `ServiceAndUiHelpersTest`, `LoopbackMockPrinterTest`, `EscprEncoderTest`, `LegacyAndThermalEncodersTest`, `UserFacingErrorTest`, `SnmpCodecTest`, `PageLayoutTest`, `PwgRasterEncoderTest`.

---

## Install & Enable

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

To use OpenPrint as a system print service (accessible from any app's Print dialog):

**Android Settings → Connected devices → Connection preferences → Printing → enable OpenPrint LAN Service**

The companion app (dynamic Print / Scan studio with floating Job Queue Manager & Tools modal) also works standalone without enabling the system service.

---

## Architecture

Three packages with a strict one-way dependency rule:

```
io.openprint.ui          io.openprint.service
  MainActivity             OpenPrintService (BIND_PRINT_SERVICE)
  AddPrintersActivity      PrintSpooler integration
  PrintSettingsActivity
        |                        |
        +----------+-------------+
                   ↓
         io.openprint.engine
           PrintCoordinator
           discovery / ipp / raster / scan / usb / model
```

- `ui` and `service` both depend on `engine`; they never depend on each other.
- `engine` has no UI or `PrintService` imports.
- Suspend entry-points switch to `Dispatchers.IO` internally. Progress and discovery callbacks are off-main-thread; callers marshal onto the main thread via `runOnUiThread` / `Dispatchers.Main`.

**Stack**: 100% Jetpack Compose + Kotlin · `compose-bom:2024.12.01` · zero external runtime dependencies · zero proprietary `.so` binaries.

**Rasterization policy**: `PrintCoordinator` bypasses PDF passthrough and rasterizes whenever transforms are active — page range, non-standard layout, explicit orientation, BCS adjustments, borderless, ID-card 2-in-1. ESC/P-R is always rendered at 360 DPI. Capabilities are clamped against the printer's IPP `printer-attributes` before submission.

**LAN security**: TLS trust-all is restricted by `IppClient.isPrivateOrLocalHost` to RFC 1918, link-local, and `.local` addresses. eSCL XML parsing rejects `DOCTYPE`/`ENTITY` declarations (XXE hardening). USB bulk transfers bind to an exact `deviceName` with no cross-device fallback.

---

## Permissions

| Permission | Purpose |
|---|---|
| `INTERNET` | IPP, eSCL, SNMP over LAN |
| `CAMERA` | Document capture |
| `CHANGE_WIFI_MULTICAST_STATE` | mDNS multicast lock for discovery |
| `CHANGE_WIFI_STATE` | Wi-Fi network suggestions (API 29+) |
| `BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT` | Bluetooth ESC/POS thermal printer discovery & printing (`neverForLocation`) |
| USB host feature (optional) | ESC/P-R over USB OTG |

No location permission. No background service after the print/scan job completes.

---

## License

Apache License 2.0 — see [LICENSE](LICENSE).
