# Engine Discovery (`io.openprint.engine.discovery`)

## Overview
LAN and local printer/scanner discovery, capability enrichment, preference persistence, and Wi-Fi Direct diagnostics. Combines Android `NsdManager` mDNS browsing, SNMPv1/v2c UDP/161 probes and Printer-MIB supply/diagnostics queries, USB OTG hotplug listening, and `SharedPreferences`-backed manual printer storage.

## Interface
- `PrinterDiscoveryCoordinator.kt:PrinterDiscoveryCoordinator.scanAll(context)` — returns a cold `Flow<List<DiscoveredPrinter>>` merging saved manual printers, USB OTG printers, mDNS announcements, and SNMPv1/v2c responses while enriching endpoints with IPP capabilities and SNMP ink fallback.
- `PrinterDiscoveryCoordinator.kt:PrinterDiscoveryCoordinator.mergePrinter(existing, incoming)` (internal) — deduplicates by host (or USB `id`) following `Saved > mDNS (IPP > IPPS) > SNMP > Raw9100` priority while preserving fetched `capabilities`, `makeAndModel`, and `uuid`.
- `MdnsDiscovery.kt:MdnsDiscovery.discoverPrinters()` — streams `DiscoveredPrinter` from `_ipps._tcp.`, `_ipp._tcp.`, and `_pdl-datastream._tcp.` via `NsdManager`.
- `MdnsDiscovery.kt:MdnsDiscovery.discoverScanners()` — streams `EsclScannerEndpoint` from `_uscans._tcp.` and `_uscan._tcp.` via `NsdManager`.
- `SnmpDiscovery.kt:SnmpPrinterDiagnostics` — `totalPageCount`, `alertMessages`, and `serialNumber`.
- `SnmpDiscovery.kt:SnmpDiscovery.discover(timeoutMs)` — broadcasts SNMPv1 and SNMPv2c `GetRequest` packets to active IPv4 broadcast addresses and `255.255.255.255` on UDP/161.
- `SnmpDiscovery.kt:SnmpDiscovery.queryHost(host, timeoutMs, port)` — unicast SNMPv1 printer probe with `noSuchName` OID stripping.
- `SnmpDiscovery.kt:SnmpDiscovery.queryInkSupplies(host, port, community, timeoutMs)` — walks RFC 3805 Printer-MIB v2 colorant/supply tables (`43.12.1.1.4`, `43.11.1.1.6/8/9`) via `GetNextRequest`.
- `SnmpDiscovery.kt:SnmpDiscovery.queryPrinterDiagnostics(host, port, community, timeoutMs)` — queries `prtMarkerLifeCount`, `prtGeneralSerialNumber`, and walks `prtAlertDescription`.
- `SnmpDiscovery.kt:SnmpDiscovery.buildSnmpGetPacket` / `buildSnmpGetNextPacket` / `parseSnmpGetResponse` — BER TLV ASN.1 SNMPv1/v2c packet codec.
- `PrinterStore.kt:PrinterStore` — `loadManualPrinters(context)`, `saveManualPrinter(context, printer)`, `removeManualPrinter(context, printer)`, `isSnmpDiscoveryEnabled(context)`, `setSnmpDiscoveryEnabled(context, enabled)`, `isEscprFallbackEnabled(context)` / `setEscprFallbackEnabled(context, enabled)`.
- `PrinterDiagnostics.kt:WifiQrPayload` & `PrinterDiagnostics.kt:PrinterDiagnostics` — `webConfigUrl(printer)`, `parseWifiQrPayload(raw)`, `connectWifiDirectSsid(context, payload)`, and `openWifiSettingsIntent()`.

## Invariants
- `MdnsDiscovery.kt:MdnsDiscovery.discoverServices` serializes `NsdManager.resolveService` calls through an unlimited `Channel` in a single IO coroutine (`2500L` ms timeout per resolution) for Android API 26–33 compatibility, deduplicating by transport/host/port/path (printers) or TLS/host/port/rootPath (scanners).
- `PrinterDiscoveryCoordinator.kt:PrinterDiscoveryCoordinator.enrichInBackground` preserves `Saved` `RAW_ESCPR` choices without upgrading them to IPP, whereas mDNS `_pdl-datastream._tcp.` printers probe `/ipp/print`, `/ipp/printer`, and `/` on port 631 first.
- `SnmpDiscovery.kt:SnmpDiscovery` strips offending OIDs on SNMPv1 `errorStatus == 2` (`noSuchName`) and bounds `walkIntIndexedSubtree` to 24 `GetNext` steps while rethrowing `CancellationException`.
- `PrinterStore.kt:PrinterStore` synchronizes writes (`@Synchronized`), strips `|`, `\r`, and `\n` from serialized fields, and rejects blank hosts or ports outside `1..65535`.
- `PrinterDiagnostics.kt:PrinterDiagnostics.webConfigUrl` returns `null` for USB printers, blank hosts, or hosts containing whitespace/control characters; `connectWifiDirectSsid` requires API 29+ (`Build.VERSION_CODES.Q`) and refuses WEP auto-suggestion.

## Side Effects
- `MdnsDiscovery.kt:MdnsDiscovery` acquires a non-reference-counted `WifiManager.MulticastLock` (`"openprint-mdns"`) and registers `NsdManager` discovery listeners until the flow closes.
- `PrinterDiscoveryCoordinator.kt:PrinterDiscoveryCoordinator.scanAll` registers and unregisters a `BroadcastReceiver` for `UsbManager.ACTION_USB_DEVICE_ATTACHED` / `ACTION_USB_DEVICE_DETACHED` on `applicationContext` and performs background network I/O (`IppClient.getCapabilities`, `SnmpDiscovery`).
- `SnmpDiscovery.kt:SnmpDiscovery` sends and receives UDP/161 broadcast and unicast datagrams via `DatagramSocket`.
- `PrinterStore.kt:PrinterStore` reads and asynchronously applies (`edit().apply()`) entries in `openprint_prefs` `SharedPreferences`.
- `PrinterDiagnostics.kt:PrinterDiagnostics.connectWifiDirectSsid` calls `WifiManager.addNetworkSuggestions` on API 29+.

## Verification
- Run: `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon --console=plain`
