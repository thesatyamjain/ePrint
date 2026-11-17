# ePrint ProGuard / R8 Configuration for Production Release

# Keep Android Application & Core Components
-keep public class io.openprint.service.OpenPrintService { *; }
-keep public class io.openprint.ui.MainActivity { *; }
-keep public class io.openprint.ui.AddPrintersActivity { *; }
-keep public class io.openprint.ui.PrintSettingsActivity { *; }
-keep public class io.openprint.engine.usb.UsbPermissionReceiver { *; }

# Keep Engine Models and Codecs (IPP, SNMP, eSCL, ESC/P-R, Office, Web)
-keep class io.openprint.engine.model.** { *; }
-keep class io.openprint.engine.ipp.** { *; }
-keep class io.openprint.engine.discovery.** { *; }
-keep class io.openprint.engine.raster.** { *; }
-keep class io.openprint.engine.scan.** { *; }
-keep class io.openprint.engine.office.** { *; }
-keep class io.openprint.engine.web.** { *; }

# Preserve Enums used across Compose State and Serialization
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Preserve Compose Savers & State restoration
-keepclassmembers class * implements androidx.compose.runtime.saveable.Saver { *; }

# Suppress benign warnings
-dontwarn org.xmlpull.v1.**
-dontwarn android.print.**
-dontwarn android.printservice.**
