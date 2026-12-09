package app.morphe.manager.domain.pv7

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test
import org.junit.Assert.*

class Pv7InputGuardTest {
    private val signature = listOf("assets/host.apk", "assets/plugin.apk", "assets/adPlugin.apk", "assets/orig.apk")
    private val message = "Unofficial installer detected"
    private val core = Pv7ModuleManifest("core-compat", "Core", "1", Pv7ModuleKind.GENERAL, description = "Core",
        inputRejections = listOf(Pv7InputRejectionRule("fake", signature, message)))

    @Test fun rejectExactLoaderCombination() {
        val apk = File.createTempFile("pv7-guard", ".apk")
        try {
            ZipOutputStream(apk.outputStream()).use { zip ->
                signature.forEach { zip.putNextEntry(ZipEntry(it)); zip.write(1); zip.closeEntry() }
            }
            assertEquals(message, Pv7InputGuard.rejection(Pv7InputGuard.entries(apk), listOf(core)))
            assertNull(Pv7InputGuard.rejection(signature.dropLast(1).toSet(), listOf(core)))
            assertNull(Pv7InputGuard.rejection(setOf("assets/plugin.apk"), listOf(core)))
            assertNull(Pv7InputGuard.rejection(setOf("lib/armeabi-v7a/libmain.so"), listOf(core)))
            val target = Pv7AppTarget("com.example", "2.0.9", setOf("armeabi-v7a"), archiveEntries = signature.toSet())
            val plan = Pv7CatalogResolver.resolve(target, listOf(core), emptyList(), setOf(core.id))
            assertEquals(message, plan.inputRejection)
            assertTrue(plan.selectedModuleIds.isEmpty())
            assertFalse(Pv7GuestBackend.canProceed(target, plan))
        } finally { apk.delete() }
    }
}
