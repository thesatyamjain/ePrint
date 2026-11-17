# OpenPrint Studio

[![Build & Test](https://github.com/OWNER/REPO/actions/workflows/build.yml/badge.svg)](https://github.com/OWNER/REPO/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-API%2026%2B%20%7C%20Target%2035-3DDC84.svg?logo=android&logoColor=white)](https://developer.android.com)
[![APK Size](https://img.shields.io/badge/Release%20APK-1.38%20MB-success.svg)](https://github.com/OWNER/REPO/releases)
[![Tests](https://img.shields.io/badge/Unit%20Tests-102%20passed-brightgreen.svg)](app/src/test)

## System Overview
OpenPrint Studio (`io.openprint`) is a clean-room Android application (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`) and Android system `PrintService` plugin (`OpenPrintService`) for Wi-Fi LAN and USB On-The-Go (OTG) printing, printhead maintenance, printer diagnostics, and LAN eSCL/camera document scanning without proprietary vendor binaries.

### Architecture & Package Dependencies
```text
+--------------------------+        +-----------------------------+
|  io.openprint.ui         |        |  io.openprint.service       |
|  MainActivity (3 tabs)   |        |  OpenPrintService (Binder)  |
|  AddPrinters / Settings  |        |  PrintSpooler PDF sessions  |
+------------+-------------+        +--------------+--------------+
             |                                     |
             +------------------+------------------+
                                v
                  +---------------------------+
                  |  io.openprint.engine      |
                  |  PrintCoordinator         |
                  |  discovery / ipp / scan / |
                  |  raster / usb / model     |
                  +---------------------------+
```

- **Dependency Rule**: `ui` and `service` depend on `engine` (both via `PrintCoordinator`/`PrinterDiscoveryCoordinator` and directly on `discovery`, `ipp`, `raster`, `scan`, and `usb` subpackages) and **never** depend on each other; `engine` must remain free of UI and `PrintService` dependencies.
- **Canonical `DiscoveredPrinter.id` Formats**: `manual:<host>:<port>:<transport>` (`PrinterStore`), `mdns:<host>:<transport>` / `ipp:<host>:<port>` (`MdnsDiscovery` / `PrinterDiscoveryCoordinator`), `snmp:<host>` (`SnmpDiscovery`), and `usb:<vid>:<pid>:<deviceName>` (`UsbPrinterTransport`).
- **Threading & Cancellation**: `engine` suspend entrypoints switch to `Dispatchers.IO` internally; progress and discovery callbacks fire off-main-thread, so `ui` (`runOnUiThread` / Compose state) and `service` (`mainHandler` / `Dispatchers.Main.immediate`) marshal framework calls onto the main thread. Coroutines preserve and rethrow `CancellationException` across `IppClient`, `SnmpDiscovery`, `EsclScannerClient`, `PrintCoordinator`, and `OpenPrintService`.

## Protocol Scope & Glossary
- **IPP / IPPS** ([RFC 8010](https://datatracker.ietf.org/doc/html/rfc8010) / [RFC 8011](https://datatracker.ietf.org/doc/html/rfc8011)): Internet Printing Protocol (over plain HTTP or TLS/HTTPS) used for AirPrint/Mopria LAN printers, capability queries, job submission, status polling, and cancellation. Self-signed TLS trust-all bypass is restricted by `IppClient.isPrivateOrLocalHost` strictly to RFC 1918 / link-local / `.local` LAN endpoints.
- **PWG 5100.3 / PWG 5102.4 (`RaS2`)**: Printer Working Group IPP `media-col` job attributes and PWG Raster v2 page stream encoding.
- **ESC/P-R (`EJL`, `REMOTE1`, `dsnd`)**: Epson ESC/P-R raster protocol over Raw TCP `9100` or USB OTG Printer Class (`bInterfaceClass == 7`). `EJL` (Epson Job Language) and `REMOTE1` frame printer setup and hardware maintenance (`NC` nozzle check, `CH` head cleaning); `dsnd` frames PackBits/raw RGB24 raster bands. Raw TCP `9100` and USB OTG target **Epson ESC/P-R** printers rather than arbitrary PCL/PostScript printers.
- **eSCL / Mopria AirScan (`PWG/eSCL 2.6`)**: HTTP/HTTPS scanner control protocol (`ScannerCapabilities`, `ScanJobs`, `NextDocument`) using `ThreeHundredthsOfInches` scan dimensions, XML External Entity (XXE) hardening, and LAN-scoped TLS.
- **SNMP / Printer-MIB ([RFC 3805](https://datatracker.ietf.org/doc/html/rfc3805))**: UDP port `161` probes for printer discovery, ink/toner supply levels, serial numbers, life page counts, and active alerts.
- **UI & Imaging Terms**: **BCS** = Brightness / Contrast / Saturation adjustments; **N-up** = multiple logical pages placed on one sheet (`2-up`, `4-up`); **SAF** = Android Storage Access Framework; **CMYK+K** = Cyan/Magenta/Yellow/Black nozzle-check test bars; **Vernier calibration** = numbered staggered horizontal/vertical lines used to visually align bidirectional printheads.

## Subdirectories & System Boundaries
- `:app` Module ([./app/README.md](./app/README.md)): Android Gradle module, [AndroidManifest.xml](./app/src/main/AndroidManifest.xml) (`INTERNET`, `CAMERA`, `CHANGE_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, optional USB host/camera features, `FileProvider`, `UsbPermissionReceiver`), and XML configs (`printservice.xml`, `file_paths.xml`, `network_security_config.xml`).
- `io.openprint.engine` ([./app/src/main/java/io/openprint/engine/README.md](./app/src/main/java/io/openprint/engine/README.md)): Headless print execution coordinator (`PrintCoordinator`) and subpackages (`model`, `discovery`, `ipp`, `raster`, `usb`, `scan`).
- `io.openprint.ui` ([./app/src/main/java/io/openprint/ui/README.md](./app/src/main/java/io/openprint/ui/README.md)): 3-tab Jetpack Compose companion app (`Print`, `Scan & Camera`, `Tools & Wi-Fi`), manual printer onboarding (`AddPrintersActivity`), settings (`PrintSettingsActivity`), and Compose visual design system ([theme](./app/src/main/java/io/openprint/ui/theme/README.md)).
- `io.openprint.service` ([./app/src/main/java/io/openprint/service/README.md](./app/src/main/java/io/openprint/service/README.md)): System `OpenPrintService` (`BIND_PRINT_SERVICE`) integrating OpenPrint discovery and `PrintCoordinator` into Android's Print Spooler.

## Global Invariants
- Clean-room Kotlin implementation with zero proprietary vendor `.so` binaries and zero third-party HTTP/IPP/SNMP runtime dependencies.
- `PrintCoordinator` bypasses raw `IPP_PDF` passthrough and rasterizes whenever transforms are active (`pageRangeSpec`, non-`STANDARD` layout, explicit `orientation`, rotation, BCS adjustments, `borderless`, `!fitToPage`, or 2-sided `ID_CARD_2IN1`), forces `360` DPI on ESC/P-R, and clamps options against printer capabilities across IPP, PWG-Raster, and ESC/P-R.
- Bounded I/O & OOM recovery: document decodes and eSCL/IPP reads enforce explicit memory/file byte bounds; PWG-Raster >300 DPI automatically retries at 300 DPI on `OutOfMemoryError` (note: JPEG and ESC/P-R paths currently allocate single-page buffers without automatic DPI downshift).
- LAN security boundaries: trust-all TLS is scoped to `isPrivateOrLocalHost` addresses; eSCL `Location` URLs must match the endpoint's scheme, host, and port; eSCL XML parsing rejects `DOCTYPE`/`ENTITY` declarations; USB bulk transfers match exact `deviceName` / `usbPrinterId` without cross-device fallback and use an explicit manifest `UsbPermissionReceiver` for `targetSdk = 35`.

## Global Side Effects
- LAN/USB hardware I/O: UDP/161 SNMP, mDNS `NsdManager` (`MulticastLock`), HTTP/IPPS (TCP/631/443), Raw TCP `9100`, eSCL HTTP/HTTPS, USB OTG bulk-OUT (`UsbPrinterTransport`), and API 29+ `WifiManager.addNetworkSuggestions` (`PrinterDiagnostics`).
- Local filesystem & IPC: `SharedPreferences` printer/setting persistence (`PrinterStore`), staged/camera/export files in `context.cacheDir`, runtime `CAMERA` captures via `FileProvider`, `ContentResolver` PDF exports, and Android `PrintService` IPC (`OpenPrintService`).

## System Verification & Usage
- **Prerequisites**: JDK 17 (`JAVA_HOME`), Android SDK with `compileSdk = 35` / Build-Tools `35.0.0`, and `ANDROID_HOME` (or `local.properties`).
- **Build APK & Run JVM Unit Tests** (covers codecs, loopback IPP/SNMP/eSCL servers, layouts, range parsing, and UI helpers under `app/src/test/`):
  - Windows: `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon --console=plain`
  - macOS/Linux: `./gradlew testDebugUnitTest assembleDebug --no-daemon --console=plain`
- **Install & Enable System Print Service** (physical Android device on the same LAN or USB OTG; instrumented/hardware tests are manual):
  - Install: `adb install -r app/build/outputs/apk/debug/app-debug.apk`
  - Activate OS Plugin: Android Settings -> **Connected devices** -> **Connection preferences** -> **Printing** -> enable **OpenPrint LAN Service**.
