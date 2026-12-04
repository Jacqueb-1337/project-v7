package app.morphe.manager.domain.pv7

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** Recognizes PV7 output by its reserved APK entries, never by its name or package ID. */
object Pv7WrapperGuard {
    fun isWrapped(apk: File): Boolean = try {
        ZipFile(apk).use { zip ->
            fun has(path: String) = zip.getEntry(path)?.isDirectory == false
            val compat = has("assets/pv7/compat.properties")
            val host = has("assets/pv7/host.properties")
            val original = has("assets/guest/original.apk")
            val runtime = listOf("arm64-v8a", "x86_64").any { abi ->
                listOf("libpv7host.so", "libpv7cocosprobe.so").any { lib ->
                    has("lib/$abi/$lib") || has("lib/$abi/$lib.pv7z")
                }
            }
            // Older Unity/Cocos wrappers may lack host.properties; APK backends may
            // use a different runtime. All use PV7-owned entries.
            (compat && (host || original || runtime)) ||
                (runtime && (host || has("assets/pv7/splash-logo.png")))
        }
    } catch (_: IOException) {
        // Invalid/unreadable APKs still go through normal input validation.
        false
    }
}
