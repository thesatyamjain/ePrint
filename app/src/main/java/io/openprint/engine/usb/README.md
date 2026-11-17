# Engine USB (`io.openprint.engine.usb`)

## Overview
Android USB On-The-Go (OTG) Host transport for USB Printer Class (`USB_CLASS_PRINTER`, `bInterfaceClass == 7`) printers accepting Epson ESC/P-R byte streams over bulk-OUT endpoints.

## Interface
- `UsbPrinterTransport.kt:UsbPrinterTransport.discoverPrinters(context: Context): List<DiscoveredPrinter>` (synchronous) — enumerates attached USB Printer Class devices with bulk-OUT endpoints, producing IDs `"usb:<vid>:<pid>:<deviceName>"`.
- `UsbPrinterTransport.kt:UsbPrinterTransport.hasPermission(context: Context, printer: DiscoveredPrinter): Boolean` (synchronous) — checks `UsbManager.hasPermission`.
- `UsbPrinterTransport.kt:UsbPrinterTransport.ensurePermission(context: Context, printer: DiscoveredPrinter): Boolean` (`suspend`) — sends an explicit permission `PendingIntent` targeted at `UsbPermissionReceiver` and awaits up to 30 seconds for user approval.
- `UsbPrinterTransport.kt:UsbPrinterTransport.withOutputStream(context: Context, printer: DiscoveredPrinter, block: (OutputStream) -> T): T` (blocking I/O — call from `Dispatchers.IO` or worker thread) — claims the USB printer interface, streams buffered 16 KiB bulk-OUT transfers, flushes on normal return, and releases/closes in `finally`.
- `UsbPrinterTransport.kt:UsbPermissionReceiver` — manifest-declared (`android:exported="false"`) `BroadcastReceiver` completing pending permission requests on Android 14+ (`targetSdk = 35`).

## Invariants
- `UsbPrinterTransport.kt:findPrinterBinding` requires `interfaceClass == UsbConstants.USB_CLASS_PRINTER` (7) with a `USB_ENDPOINT_XFER_BULK` + `USB_DIR_OUT` endpoint, preferring `interfaceProtocol` 1 or 2 (raw uni/bi-directional printer class) over protocol 4 (IPP-over-USB).
- `UsbPrinterTransport.kt:resolveDevice` matches strictly by `usbDeviceName` or `usbPrinterId(...)`; it never falls back to a different plugged-in USB printer (preventing misdirected print jobs or maintenance commands).
- `UsbPrinterTransport.kt:withOutputStream` throws `IOException` if USB service, device, permission, endpoint, or `claimInterface(iface, true)` fails, throws if `bulkTransfer(..., 15_000)` returns `<= 0`, and avoids flushing on exception unwind in `UsbBulkOutputStream.close()`.

## Side Effects
- `ensurePermission` triggers an Android `UsbManager.requestPermission` dialog via explicit `UsbPermissionReceiver` `PendingIntent`.
- `withOutputStream` opens a `UsbDeviceConnection`, forcibly claims/releases the `UsbInterface`, and writes synchronous USB bulk-OUT transfers.

## Verification
- Pure interface predicate / ID helper checks covered in `ServiceAndUiHelpersTest`; physical USB OTG bulk transfers and `UsbPermissionReceiver` permission dialogs require a real Android device and USB printer (`adb install`).
