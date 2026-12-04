package app.morphe.manager.domain.pv7

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Pv7WrapperGuardTest {
    private fun check(expected: Boolean, vararg paths: String) {
        val file = File.createTempFile("pv7-guard-", ".apk")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                paths.forEach { name ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(byteArrayOf(1))
                    zip.closeEntry()
                }
            }
            assertEquals(expected, Pv7WrapperGuard.isWrapped(file))
        } finally { file.delete() }
    }

    @Test fun legacyUnity() = check(true, "assets/pv7/compat.properties",
        "lib/arm64-v8a/libpv7host.so")
    @Test fun cocos() = check(true, "assets/pv7/compat.properties",
        "lib/arm64-v8a/libpv7cocosprobe.so")
    @Test fun fullApkBackend() = check(true, "assets/pv7/compat.properties",
        "assets/guest/original.apk")
    @Test fun dualAbi() = check(true, "assets/pv7/host.properties",
        "assets/pv7/compat.properties", "lib/armeabi-v7a/libunity.so")
    @Test fun oldHost() = check(true, "assets/pv7/splash-logo.png",
        "lib/arm64-v8a/libpv7host.so")
    @Test fun stockUnity() = check(false, "lib/armeabi-v7a/libunity.so")
    @Test fun unrelatedAssets() = check(false, "assets/guest/original.apk",
        "lib/arm64-v8a/libother.so")
}
