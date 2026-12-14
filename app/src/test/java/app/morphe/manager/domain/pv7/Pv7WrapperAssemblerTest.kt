package app.morphe.manager.domain.pv7

import android.content.res.AssetManager
import com.reandroid.apk.ApkModule
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import sun.misc.Unsafe
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Pv7WrapperAssemblerTest {
    @Test
    fun wrapperPreservesPermissionsAndProvider() {
        val root = Files.createTempDirectory("pv7-wrapper-test").toFile()
        try {
            val template = sequenceOf(
                File("src/main/assets/pv7/templates/pv7-host-template.apk"),
                File("app/src/main/assets/pv7/templates/pv7-host-template.apk")
            ).firstOrNull(File::isFile)
            assertNotNull(template)

            val guestRoot = File(root, "guest")
            val data = File(guestRoot, "assets/bin/Data")
            val managed = File(data, "Managed").apply { mkdirs() }
            File(data, "mainData").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf(1)) }
            File(managed, "mscorlib.dll").writeBytes(byteArrayOf(1))
            val libMain = File(guestRoot, "assets/guest/libmain.so").apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(1))
            }
            val libUnity = File(guestRoot, "assets/guest/libunity.so").apply {
                writeBytes(byteArrayOf(1))
            }
            val libMono = File(guestRoot, "assets/guest/libmono.so").apply {
                writeBytes(byteArrayOf(1))
            }

            val originalModAsset = File(guestRoot, "assets/CNRModManager.dll").apply {
                writeBytes(byteArrayOf(1, 2, 3, 4))
            }

            val module = Pv7ModuleManifest(
                id = "test-provider",
                name = "Test provider",
                version = "1",
                kind = Pv7ModuleKind.GAME,
                description = "test",
                operations = listOf(
                    Pv7PatchOperation(
                        type = "wrapper.addDocumentsProvider",
                        value = buildJsonObject {
                            put("className", "app.projectv7.wrapper.CNRModsDocumentsProvider")
                            put("authoritySuffix", ".documents")
                        }
                    )
                )
            )

            val output = File(root, "output.apk")
            Pv7WrapperAssembler().assembleFromTemplate(
                templateApk = template,
                guestPayload = Pv7GuestPayload(guestRoot, libMain, libUnity, libMono, data),
                outputApk = output,
                config = Pv7WrapperConfig(
                    packageName = "com.example.pv7",
                    launcherLabel = "PV7 Test",
                    requestedPermissions = setOf(
                        "android.permission.INTERNET",
                        "android.permission.WRITE_EXTERNAL_STORAGE",
                        "android.permission.READ_EXTERNAL_STORAGE",
                        "android.permission.RECORD_AUDIO"
                    ),
                    permissionDeclarations = listOf(
                        Pv7PermissionDeclaration("android.permission.INTERNET", "uses-permission", null, null),
                        Pv7PermissionDeclaration("android.permission.WRITE_EXTERNAL_STORAGE", "uses-permission", 28, null),
                        Pv7PermissionDeclaration("android.permission.READ_EXTERNAL_STORAGE", "uses-permission", 32, null),
                        Pv7PermissionDeclaration("android.permission.RECORD_AUDIO", "uses-permission-sdk-23", null, null),
                        Pv7PermissionDeclaration("android.permission.BLUETOOTH_SCAN", "uses-permission", null, 65536)
                    )
                ),
                assets = uninitializedAssetManager(),
                selectedModules = listOf(module, Pv7ModuleManifest(id = Pv7GuestBackend.ARMBAT_MODULE, name = "ARMbat", version = "1", kind = Pv7ModuleKind.GENERAL, description = "test"))
            )

            assertTrue(output.isFile)
            ZipFile(output).use { zip ->
                val entry = assertNotNull(zip.getEntry("assets/CNRModManager.dll"))
                assertTrue(zip.getInputStream(entry).use { it.readBytes() }
                    .contentEquals(originalModAsset.readBytes()))
            }
            val apk = ApkModule.loadApkFile(output)
            try {
                val manifest = apk.androidManifestBlock
                val httpLibrary = assertNotNull(manifest.listApplicationElementsByTag("uses-library")
                    .singleOrNull { com.reandroid.arsc.chunk.xml.AndroidManifestBlock.getAndroidNameValue(it) == "org.apache.http.legacy" })
                assertEquals(0, httpLibrary.searchAttributeByName("required")?.data)
                assertTrue("android.permission.WRITE_EXTERNAL_STORAGE" in manifest.usesPermissions)
                assertTrue("android.permission.READ_EXTERNAL_STORAGE" in manifest.usesPermissions)
                val declared = Pv7WrapperAssembler().readGuestPermissions(output).associateBy { it.name }
                assertEquals(28, declared["android.permission.WRITE_EXTERNAL_STORAGE"]?.maxSdkVersion)
                assertEquals(32, declared["android.permission.READ_EXTERNAL_STORAGE"]?.maxSdkVersion)
                assertEquals("uses-permission-sdk-23", declared["android.permission.RECORD_AUDIO"]?.tag)
                assertEquals(65536, declared["android.permission.BLUETOOTH_SCAN"]?.flags)
                assertTrue("android.permission.POST_NOTIFICATIONS" in manifest.usesPermissions)

                assertEquals("app.projectv7.wrapper.AbiLaunchActivity", manifest.mainActivityClassName)
                val gate = assertNotNull(manifest.mainActivity)
                val metadata = gate.listElements("meta-data").associate {
                    val e = it as com.reandroid.arsc.chunk.xml.ResXmlElement
                    com.reandroid.arsc.chunk.xml.AndroidManifestBlock.getAndroidNameValue(e) to
                        e.searchAttributeByName("value")?.valueAsString
                }
                assertEquals("app.projectv7.wrapper.MainActivity", metadata["pv7.launch.arm32"])
                assertEquals("app.projectv7.wrapper.MainActivity", metadata["pv7.launch.arm64"])
                assertEquals(setOf("android.permission.INTERNET", "android.permission.READ_EXTERNAL_STORAGE",
                    "android.permission.WRITE_EXTERNAL_STORAGE", "android.permission.RECORD_AUDIO", "android.permission.BLUETOOTH_SCAN"),
                    metadata["pv7.guest.permissions"]?.split(",")?.toSet())

                val recovery = assertNotNull(manifest.listApplicationElementsByTag("activity")
                    .singleOrNull { com.reandroid.arsc.chunk.xml.AndroidManifestBlock
                        .getAndroidNameValue(it) == "app.projectv7.wrapper.GuestRestartActivity" })
                assertEquals(":pv7_recovery", recovery.searchAttributeByName("process")?.valueAsString)
                val mainActivity = assertNotNull(manifest.listApplicationElementsByTag("activity")
                    .singleOrNull { com.reandroid.arsc.chunk.xml.AndroidManifestBlock
                        .getAndroidNameValue(it) == "app.projectv7.wrapper.MainActivity" })
                assertEquals(mainActivity.searchAttributeByName("screenOrientation")?.data
                    ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_BEHIND,
                    recovery.searchAttributeByName("screenOrientation")?.data)
                val provider = manifest.listApplicationElementsByTag("provider")
                    .singleOrNull {
                        com.reandroid.arsc.chunk.xml.AndroidManifestBlock.getAndroidNameValue(it) ==
                            "app.projectv7.wrapper.CNRModsDocumentsProvider"
                    }
                assertNotNull(provider)
                assertEquals(
                    "com.example.pv7.documents",
                    provider.searchAttributeByName("authorities")?.valueAsString
                )
            } finally {
                apk.close()
            }
        } finally {
            root.deleteRecursively()
        }
    }

    private fun uninitializedAssetManager(): AssetManager {
        val field = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null) as Unsafe
        return unsafe.allocateInstance(AssetManager::class.java) as AssetManager
    }
}
