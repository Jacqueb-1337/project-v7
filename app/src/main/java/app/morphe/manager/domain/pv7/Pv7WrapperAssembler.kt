package app.morphe.manager.domain.pv7

import android.content.res.AssetManager
import com.reandroid.apk.ApkModule
import com.reandroid.archive.FileInputSource
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile

data class Pv7WrapperConfig(
    val packageName: String,
    val launcherLabel: String,
    val versionName: String? = null,
    val versionCode: Int? = null,
    val launcherIcon: File? = null,
    val guestPackageName: String? = null,
    val requestedPermissions: Set<String> = emptySet(),
    val permissionDeclarations: List<Pv7PermissionDeclaration>? = null
)

data class Pv7PermissionDeclaration(
    val name: String,
    val tag: String,
    val maxSdkVersion: Int?,
    val flags: Int?
)

interface Pv7StagedGuest { val root: File }

data class Pv7ApkGuest(override val root: File, val apk: File) : Pv7StagedGuest

data class Pv7GuestPayload(
    override val root: File,
    val libMain: File,
    val libUnity: File,
    val libMono: File,
    val dataDir: File
) : Pv7StagedGuest

data class Pv7LayoutGuest(
    override val root: File,
    val filesByDestination: Map<String, File>
) : Pv7StagedGuest

class Pv7WrapperAssembler {
    companion object {
        const val LAUNCHER_ICON_APK_PATH = "res/drawable/pv7_launcher_icon.png"
        const val COMPAT_PROPERTIES_APK_PATH = "assets/pv7/compat.properties"
    }

    fun stageGuestLayout(inputApk: File, stagingRoot: File, layout: Pv7GuestLayout): Pv7LayoutGuest {
        val staged = linkedMapOf<String, File>()
        fun stage(zip: ZipFile, entry: java.util.zip.ZipEntry, destination: String) {
            val prefix = destination.split('/')
            if (prefix.any { it.isBlank() || it == "." || it == ".." || '\\' in it } ||
                prefix.first() != "assets" || prefix.size < 2 || prefix[1] == "pv7"
            ) throw IOException("Invalid guest asset destination: $destination")
            if (destination in staged) throw IOException("Duplicate guest asset destination: $destination")
            val output = safeChild(File(stagingRoot, "layout"), destination)
            output.parentFile?.mkdirs()
            zip.getInputStream(entry).use { input -> output.outputStream().use(input::copyTo) }
            staged[destination] = output
        }
        ZipFile(inputApk).use { zip ->
            layout.requiredEntries.forEach { path ->
                if (zip.getEntry(path)?.isDirectory != false) {
                    throw IOException("Required guest APK entry missing: $path")
                }
            }
            layout.files.forEach { rule ->
                val entry = rule.sources.asSequence().mapNotNull(zip::getEntry)
                    .firstOrNull { !it.isDirectory }
                    ?: throw IOException("Required guest file missing: ${rule.sources.joinToString()}")
                if (rule.arm32Elf) {
                    val header = ByteArray(20)
                    zip.getInputStream(entry).use { stream ->
                        java.io.DataInputStream(stream).readFully(header)
                    }
                    val signature = byteArrayOf(0x7f, 0x45, 0x4c, 0x46, 1, 1)
                    if (entry.size !in 20L..(192L * 1024 * 1024) ||
                        !header.copyOf(6).contentEquals(signature) ||
                        header[18] != 40.toByte() || header[19] != 0.toByte()
                    ) throw IOException("Invalid ARM32 guest library: ${entry.name}")
                }
                stage(zip, entry, rule.destination)
            }
            if (layout.copyAssets) {
                zip.entries().asSequence().filter { !it.isDirectory && it.name.startsWith("assets/") }
                    .filterNot { it.name.split('/').getOrNull(1) in setOf("pv7", "guest", "bootstrap") }
                    .filterNot { it.name in staged }
                    .forEach { stage(zip, it, it.name) }
            }
        }
        return Pv7LayoutGuest(stagingRoot, staged)
    }

    fun prepareTemplate(assets: AssetManager, backendModule: Pv7ModuleManifest?, destination: File, coreModule: Pv7ModuleManifest? = null) {
        val module = backendModule?.takeIf { it.backend?.wrapperTemplate != null } ?: coreModule
        val relative = module?.backend?.wrapperTemplate ?: module?.wrapperTemplate
        if (relative == null) {
            assets.open("pv7/templates/pv7-host-template.apk").use { input ->
                destination.outputStream().use(input::copyTo)
            }
            return
        }
        requireNotNull(module)
        if (relative !in module.payloadFiles ||
            relative.split('/').any { it.isBlank() || it == "." || it == ".." || '\\' in it }
        ) throw IOException("Wrapper template must be a declared module payload")
        val source = module.sourceAssetPath
        val input = when {
            source.startsWith("file:") ->
                safeChild(File(source.removePrefix("file:"), "payload"), relative).inputStream()
            source.startsWith("asset:") ->
                assets.open(source.removePrefix("asset:").trimEnd('/') + "/payload/" + relative)
            else -> throw IOException("Backend module has no validated payload source")
        }
        input.use { stream -> destination.outputStream().use(stream::copyTo) }
    }

    fun prepareDualAbiTemplate(originalApk: File, wrapperApk: File, outputApk: File): String {
        val base = File(outputApk.parentFile, "dual-abi-unconfigured.apk")
        val dexName = Regex("^classes([0-9]*)[.]dex$")
        java.util.zip.ZipOutputStream(base.outputStream().buffered()).use { output ->
            val copied = mutableSetOf<String>()
            var nextDex = 1
            fun copy(zip: ZipFile, entry: java.util.zip.ZipEntry, name: String) {
                if (!copied.add(name)) throw IOException("Conflicting dual ABI APK entry: $name")
                output.putNextEntry(java.util.zip.ZipEntry(name))
                zip.getInputStream(entry).use { it.copyTo(output) }
                output.closeEntry()
            }
            ZipFile(originalApk).use { original ->
                val entries = original.entries().asSequence().filterNot { it.isDirectory }.toList()
                if (entries.none { it.name.startsWith("lib/armeabi-v7a/") }) {
                    throw IOException("Native fallback requires original ARMv7 libraries")
                }
                entries.forEach { entry ->
                    val name = entry.name
                    val abi = if (name.startsWith("lib/")) name.split('/').getOrNull(1) else null
                    if (!name.startsWith("META-INF/", ignoreCase = true) &&
                        (abi == null || abi in setOf("armeabi", "armeabi-v7a"))
                    ) copy(original, entry, name)
                    dexName.matchEntire(name)?.let { match ->
                        nextDex = maxOf(nextDex, (match.groupValues[1].toIntOrNull() ?: 1) + 1)
                    }
                }
            }
            ZipFile(wrapperApk).use { wrapper ->
                wrapper.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
                    when {
                        dexName.matches(entry.name) -> copy(wrapper, entry, "classes${nextDex++}.dex")
                        entry.name.startsWith("lib/arm64-v8a/") || entry.name.startsWith("assets/pv7/") ->
                            copy(wrapper, entry, entry.name)
                    }
                }
            }
        }

        val apk = ApkModule.loadApkFile(base)
        try {
            val manifest = apk.androidManifestBlock
            val packageName = manifest.packageName
            manifest.setMinSdkVersion(maxOf(manifest.minSdkVersion ?: 1, 23))
            val native = manifest.mainActivity
                ?: throw IOException("Original APK has no launcher activity")
            val nativeName = manifest.mainActivityClassName
                ?: throw IOException("Original APK has no launcher class")
            val app = manifest.orCreateApplicationElement
            val launcher = app.newElement("activity")
            fun name(element: com.reandroid.arsc.chunk.xml.ResXmlElement, value: String) {
                element.getOrCreateAndroidAttribute("name", android.R.attr.name).setValueAsString(value)
            }
            name(launcher, "app.projectv7.wrapper.AbiLaunchActivity")
            launcher.getOrCreateAndroidAttribute("exported", android.R.attr.exported).setValueAsBoolean(true)
            // Keep all other original intent filters and activities intact.
            native.removeElementsIf { node ->
                val filter = node as? com.reandroid.arsc.chunk.xml.ResXmlElement ?: return@removeElementsIf false
                filter.listElements("category").any {
                    AndroidManifestBlock.getAndroidNameValue(it as com.reandroid.arsc.chunk.xml.ResXmlElement) ==
                        "android.intent.category.LAUNCHER"
                }
            }
            val filter = launcher.newElement("intent-filter")
            name(filter.newElement("action"), "android.intent.action.MAIN")
            name(filter.newElement("category"), "android.intent.category.LAUNCHER")
            val supervisor = app.newElement("activity")
            name(supervisor, "app.projectv7.wrapper.MainActivity")
            supervisor.getOrCreateAndroidAttribute("exported", android.R.attr.exported).setValueAsBoolean(false)
            supervisor.getOrCreateAndroidAttribute("screenOrientation", android.R.attr.screenOrientation).apply {
                setValueType(com.reandroid.arsc.value.ValueType.DEC)
                setData(native.searchAttributeByName("screenOrientation")?.data
                    ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
            }
            val fullNativeName = when {
                nativeName.startsWith(".") -> packageName + nativeName
                '.' !in nativeName -> "$packageName.$nativeName"
                else -> nativeName
            }
            for ((key, target) in mapOf("pv7.launch.arm32" to fullNativeName,
                "pv7.launch.arm64" to "app.projectv7.wrapper.MainActivity")) {
                val metadata = launcher.newElement("meta-data")
                name(metadata, key)
                metadata.getOrCreateAndroidAttribute("value", android.R.attr.value).setValueAsString(target)
            }
            // Added entries are written compressed. Let Android extract the chosen ABI.
            app.getOrCreateAndroidAttribute("extractNativeLibs", android.R.attr.extractNativeLibs)
                .setValueAsBoolean(true)
            apk.refreshManifest()
            apk.writeApk(outputApk)
            return packageName
        } finally {
            runCatching { apk.close() }
        }
    }

    fun extractLegacyUnityGuest(inputApk: File, stagingRoot: File): Pv7GuestPayload {
        if (!inputApk.isFile) throw IOException("Input APK does not exist: " + inputApk)

        val target = Pv7AppTarget(
            packageId = "",
            versionName = null,
            abis = Pv7EngineDetector.detectAbis(inputApk),
            engine = Pv7EngineDetector.detect(inputApk)
        )
        if (!Pv7GuestBackend.isUnity(target)) {
            throw IOException("Unsupported PV7 guest format. " + Pv7GuestBackend.explanation(target))
        }

        if (stagingRoot.exists()) stagingRoot.deleteRecursively()
        if (!stagingRoot.mkdirs() && !stagingRoot.isDirectory) {
            throw IOException("Could not create PV7 staging directory: " + stagingRoot)
        }

        val guestDir = File(stagingRoot, "assets/guest").apply { mkdirs() }
        val dataDir = File(stagingRoot, "assets/bin/Data").apply { mkdirs() }
        val libMain = File(guestDir, "libmain.so")
        val libUnity = File(guestDir, "libunity.so")
        val libMono = File(guestDir, "libmono.so")

        ZipFile(inputApk).use { zip ->
            extractRequired(
                zip,
                listOf("lib/armeabi-v7a/libmain.so", "lib/armeabi/libmain.so"),
                libMain
            )
            extractRequired(
                zip,
                listOf("lib/armeabi-v7a/libunity.so", "lib/armeabi/libunity.so"),
                libUnity
            )
            extractRequired(
                zip,
                listOf("lib/armeabi-v7a/libmono.so", "lib/armeabi/libmono.so"),
                libMono
            )

            val dataEntries = zip.entries().asSequence()
                .filterNot { it.isDirectory }
                .filter { it.name.startsWith("assets/bin/Data/") }
                .toList()

            if (dataEntries.isEmpty()) {
                throw IOException("APK has no legacy Unity assets/bin/Data payload")
            }

            // Preserve guest assets at their original APK paths. The host's
            // private namespaces must never be supplied by an untrusted guest.
            val assetRoot = File(stagingRoot, "assets")
            zip.entries().asSequence()
                .filterNot { it.isDirectory }
                .filter { it.name.startsWith("assets/") }
                .filterNot { entry ->
                    val relative = entry.name.removePrefix("assets/")
                    relative.substringBefore('/') in setOf("pv7", "guest", "bootstrap")
                }
                .forEach { entry ->
                    val relative = entry.name.removePrefix("assets/")
                    if (relative.isBlank()) return@forEach
                    val target = safeChild(assetRoot, relative)
                    target.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(target).use(input::copyTo)
                    }
                }
        }

        val managed = File(dataDir, "Managed")
        // Unity 4.6 Data uses mainData; Unity 5.x Data uses
        // globalgamemanagers instead (Guns and Spurs 5.6.1f1 has no
        // mainData). Accept either marker according to the detected
        // Unity version; mscorlib.dll is still required for both.
        val dataMarker = if (target.engine?.version?.startsWith("5.6.") == true) {
            "globalgamemanagers"
        } else {
            "mainData"
        }
        if (!File(dataDir, dataMarker).isFile) {
            throw IOException("Unity Data payload is missing $dataMarker")
        }
        if (!File(managed, "mscorlib.dll").isFile) {
            throw IOException("Unity Managed payload is missing mscorlib.dll")
        }

        return Pv7GuestPayload(
            root = stagingRoot,
            libMain = libMain,
            libUnity = libUnity,
            libMono = libMono,
            dataDir = dataDir
        )
    }

    fun assembleFromTemplate(
        templateApk: File,
        guestPayload: Pv7StagedGuest,
        outputApk: File,
        config: Pv7WrapperConfig,
        assets: AssetManager,
        selectedModules: List<Pv7ModuleManifest>
    ) {
        if (!templateApk.isFile) {
            throw IOException("PV7 host template is missing: " + templateApk)
        }

        val module = ApkModule.loadApkFile(templateApk)
        try {
            module.setLoadDefaultFramework(false)
            module.setPackageName(config.packageName)

            val manifest = module.androidManifestBlock
            manifest.setApplicationLabel(config.launcherLabel)
            config.versionName?.takeIf { it.isNotBlank() }?.let(manifest::setVersionName)
            config.versionCode?.takeIf { it > 0 }?.let(manifest::setVersionCode)

            config.permissionDeclarations?.let { applyGuestPermissionDeclarations(manifest, it) }
            ((if (config.permissionDeclarations == null) config.requestedPermissions else emptySet()) + "android.permission.POST_NOTIFICATIONS")
                .filter { it.isNotBlank() }
                .forEach { permission ->
                    if (manifest.getUsesPermission(permission) == null) {
                        manifest.addUsesPermission(permission)
                    }
                }
            applyDocumentsProviders(manifest, selectedModules, config.packageName)
            applyGuestPermissionLauncher(manifest, config)
            applyGuestRecoveryActivity(manifest)
            if (selectedModules.any { it.id == Pv7GuestBackend.ARMBAT_MODULE }) {
                applyLegacyHttpLibrary(manifest)
            }

            when (guestPayload) {
                is Pv7GuestPayload -> {
                    replaceFile(module, guestPayload.libMain, "assets/guest/libmain.so")
                    replaceFile(module, guestPayload.libUnity, "assets/guest/libunity.so")
                    replaceFile(module, guestPayload.libMono, "assets/guest/libmono.so")
                }
                is Pv7CocosGuestPayload -> {
                    validateCocosPayload(guestPayload.nativeLibrary, config, selectedModules)
                    replaceFile(module, guestPayload.nativeLibrary, "assets/guest/libgame.so")
                    // Use the existing proven Android AssetManager bridge; keep original.apk
                    // in scratch only, never bundle a second copy of the APK.
                    copyCocosAssets(guestPayload)
                }
                is Pv7LayoutGuest -> {
                    if (selectedModules.any { it.id == Pv7GuestBackend.COCOS_MODULE }) {
                        val library = guestPayload.filesByDestination["assets/guest/libgame.so"]
                            ?: throw IOException("The selected guest layout did not stage the Cocos library")
                        validateCocosPayload(library, config, selectedModules)
                    }
                    guestPayload.filesByDestination.forEach { (path, file) -> replaceFile(module, file, path) }
                }
                is Pv7ApkGuest -> replaceFile(module, guestPayload.apk, "assets/guest/original.apk")
                else -> throw IOException("Unknown guest backend")
            }
            // The staged asset root contains both Unity Data and other original
            // guest assets, such as a managed bootstrap at assets/CNRModManager.dll.
            val guestAssets = File(guestPayload.root, "assets")
            guestAssets.listFiles().orEmpty()
                .filterNot { it.name in setOf("pv7", "guest", "bootstrap") }
                .sortedBy { it.name }
                .forEach { asset ->
                    val apkPath = "assets/" + asset.name
                    if (asset.isDirectory) addDirectory(module, asset, apkPath)
                    else if (asset.isFile) replaceFile(module, asset, apkPath)
                }
            overlayModulePayloads(module, assets, selectedModules, guestPayload.root, config)
            applyModuleBackendDescriptors(module, selectedModules, guestPayload.root, config)
            applyWrapperModuleProperties(module, selectedModules, guestPayload.root, config)

            applyGenericGuestStoragePaths(module, config.guestPackageName?.takeIf { it.isNotBlank() } ?: config.packageName, guestPayload.root, config.versionCode)
            if (guestPayload is Pv7CocosGuestPayload) {
                val path = "assets/pv7/host.properties"
                val prior = module.getInputSource(path)?.openStream()?.bufferedReader()?.use { it.readText() }.orEmpty()
                val props = java.util.Properties()
                props.load(prior.reader())
                props.setProperty("guest.engine", "cocos2dx")
                props.setProperty("guest.package", config.guestPackageName ?: config.packageName)
                props.setProperty("guest.versionCode", (config.versionCode ?: 0).toString())
                props.setProperty("guest.bestPark", modulesContainBestPark(selectedModules).toString())
                val file = File(guestPayload.root, "generated/cocos-host.properties")
                file.parentFile?.mkdirs()
                file.writer(Charsets.UTF_8).use { props.store(it, null) }
                replaceFile(module, file, path)
                for (abi in listOf("arm64-v8a", "x86_64")) {
                    if (module.getInputSource("lib/$abi/libpv7cocosprobe.so") == null)
                        throw IOException("Missing Cocos runtime for $abi")
                }
            }

            config.launcherIcon
                ?.takeIf { it.isFile }
                ?.let { replaceFile(module, it, LAUNCHER_ICON_APK_PATH) }

            module.refreshManifest()
            module.refreshTable()
            outputApk.parentFile?.mkdirs()
            module.writeApk(outputApk)
        } finally {
            runCatching { module.close() }
        }
    }

    private fun applyWrapperModuleProperties(
        apk: ApkModule,
        modules: List<Pv7ModuleManifest>,
        scratchRoot: File,
        config: Pv7WrapperConfig
    ) {
        val ordered = modules.sortedWith(compareBy<Pv7ModuleManifest> { it.kind != Pv7ModuleKind.GENERAL }
            .thenBy { it.id })
        ordered.forEach { module ->
            module.requiredWrapperEntries.forEach { path ->
                if (apk.getInputSource(path) == null) {
                    throw IOException("Module ${module.id} requires wrapper entry $path")
                }
            }
        }
        if (ordered.none { it.wrapperProperties.isNotEmpty() }) return
        val path = "assets/pv7/host.properties"
        val props = java.util.Properties()
        apk.getInputSource(path)?.openStream()?.bufferedReader()?.use { props.load(it) }
        ordered.forEach { module ->
            module.wrapperProperties.forEach { (key, value) ->
                val prefix = "pv7.supervisor.settings."
                if (key.startsWith(prefix) && (key != prefix + module.id || value.length > 8192)) {
                    throw IOException("Invalid Supervisor settings registration from ${module.id}")
                }
                props.setProperty(key, value)
            }
        }
        props.setProperty("guest.package", config.guestPackageName ?: config.packageName)
        props.setProperty("guest.versionCode", (config.versionCode ?: 0).toString())
        val output = File(scratchRoot, "generated/module-host.properties")
        output.parentFile?.mkdirs()
        output.writer(Charsets.UTF_8).use { props.store(it, null) }
        replaceFile(apk, output, path)
    }

    private fun modulesContainBestPark(modules: List<Pv7ModuleManifest>) =
        modules.any { it.id == Pv7GuestBackend.BEST_PARK_MODULE }

    /**
     * Backend launch metadata is supplied by catalog modules. The core
     * assembler only merges declared properties and validates declared
     * payload paths, so adding a backend does not require a new core switch.
     */
    private fun applyModuleBackendDescriptors(
        apk: ApkModule,
        modules: List<Pv7ModuleManifest>,
        scratchRoot: File,
        config: Pv7WrapperConfig
    ) {
        val descriptors = modules.mapNotNull { it.backend }
        if (descriptors.isEmpty()) return

        val existing = apk.getInputSource("assets/pv7/host.properties")
            ?.openStream()?.bufferedReader()?.use { it.readText() }.orEmpty()
        val props = java.util.Properties()
        props.load(existing.reader())

        descriptors.forEach { descriptor ->
            if (descriptor.id.isBlank()) {
                throw IOException("Backend descriptor is missing an id")
            }
            props.setProperty("pv7.backend", descriptor.id)
            props.setProperty("pv7.backend.launchMode", descriptor.launchMode)
            props.setProperty("pv7.backend.dexAssets", descriptor.dexAssets.joinToString(","))
            if (props.getProperty("guest.package").isNullOrBlank()) {
                props.setProperty("guest.package", config.guestPackageName ?: config.packageName)
            }
            config.versionCode?.takeIf { it > 0 }?.let {
                props.setProperty("guest.versionCode", it.toString())
            }
            descriptor.hostProperties.forEach { (key, value) ->
                if (key.isNotBlank()) props.setProperty(key, value)
            }
            descriptor.nativeLibraries.forEach { relative ->
                if (apk.getInputSource(relative) == null) {
                    throw IOException("Backend payload was not overlaid: $relative")
                }
            }
            descriptor.dexAssets.forEach { relative ->
                if (apk.getInputSource(relative) == null) {
                    throw IOException("Backend DEX payload was not overlaid: $relative")
                }
            }
        }

        val output = File(scratchRoot, "generated/backend-host.properties")
        output.parentFile?.mkdirs()
        output.writer(Charsets.UTF_8).use { props.store(it, null) }
        replaceFile(apk, output, "assets/pv7/host.properties")
    }

    private fun validateCocosPayload(nativeLibrary: File, config: Pv7WrapperConfig,
                                        modules: List<Pv7ModuleManifest>) {
        if (modules.none { it.id == Pv7GuestBackend.COCOS_MODULE })
            throw IOException("Select Cocos2d-x Compatibility to build this APK")
        if (modules.any { it.targets.engines.isNotEmpty() && "cocos2dx" !in it.targets.engines })
            throw IOException("Unity or other engine module cannot be applied to Cocos")
        if (config.versionCode == null || config.versionCode <= 0)
            throw IOException("Original Cocos APK version code is required")
        if (!modulesContainBestPark(modules)) {
            if (config.guestPackageName == Pv7GuestBackend.BEST_PARK_PACKAGE &&
                config.versionCode == 16 && config.versionName in Pv7GuestBackend.BEST_PARK_VERSIONS)
                throw IOException("Select Best Park Cocos compatibility: this game requires its game-specific JNI bridge")
            return
        }
        if (config.guestPackageName != Pv7GuestBackend.BEST_PARK_PACKAGE ||
            config.versionCode != 16 || config.versionName !in Pv7GuestBackend.BEST_PARK_VERSIONS) {
            throw IOException("Best Park compatibility requires a verified version 16 APK (1.2.0 or 1.2.1)")
        }
        val sha = java.security.MessageDigest.getInstance("SHA-256")
        nativeLibrary.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                sha.update(buffer, 0, n)
            }
        }
        val digest = sha.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        // The native runtime includes binary-scoped compatibility workarounds.
        if (digest != "44a34f22239d436bea705f6e246469b54c4f0587e1981c0dd1c2c8a469aa1cf4")
            throw IOException("Unverified Best Park native library")
    }

    private fun copyCocosAssets(payload: Pv7CocosGuestPayload) {
        val assetRoot = File(payload.root, "assets")
        ZipFile(payload.originalApk).use { zip ->
            val seen = mutableSetOf<String>()
            zip.entries().asSequence().filterNot { it.isDirectory }
                .filter { it.name.startsWith("assets/") }
                .forEach { entry ->
                    val relative = entry.name.removePrefix("assets/")
                    if (relative.isBlank() || relative.substringBefore('/') in setOf("pv7","guest","bootstrap"))
                        return@forEach
                    if (!seen.add(relative)) throw IOException("Duplicate guest asset: $relative")
                    val target = safeChild(assetRoot, relative)
                    target.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input -> target.outputStream().use(input::copyTo) }
                }
        }
    }

    private fun applyLegacyHttpLibrary(manifest: AndroidManifestBlock) {
        val name = "org.apache.http.legacy"
        val existing = manifest.listApplicationElementsByTag("uses-library").firstOrNull {
            AndroidManifestBlock.getAndroidNameValue(it) == name
        }
        if (existing != null) return
        manifest.orCreateApplicationElement.newElement("uses-library").apply {
            getOrCreateAndroidAttribute("name", android.R.attr.name).setValueAsString(name)
            getOrCreateAndroidAttribute("required", android.R.attr.required).setValueAsBoolean(false)
        }
    }

    private val permissionTags = listOf("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m")

    fun readGuestPermissions(apkFile: File): List<Pv7PermissionDeclaration> {
        val apk = ApkModule.loadApkFile(apkFile)
        try {
            val root = apk.androidManifestBlock.manifestElement
            return permissionTags.flatMap { tag ->
                root.listElements(tag).mapNotNull {
                    val element = it as com.reandroid.arsc.chunk.xml.ResXmlElement
                    val name = AndroidManifestBlock.getAndroidNameValue(element)
                    if (name.isNullOrBlank()) null else Pv7PermissionDeclaration(
                        name, tag,
                        element.searchAttributeByResourceId(android.R.attr.maxSdkVersion)?.data,
                        element.searchAttributeByResourceId(android.R.attr.usesPermissionFlags)?.data
                    )
                }
            }.distinct()
        } finally {
            apk.close()
        }
    }

    private fun applyGuestPermissionDeclarations(manifest: AndroidManifestBlock, declarations: List<Pv7PermissionDeclaration>) {
        val root = manifest.manifestElement
        val names = declarations.map { it.name }.toSet() - "android.permission.POST_NOTIFICATIONS"
        root.removeElementsIf { node ->
            val e = node as? com.reandroid.arsc.chunk.xml.ResXmlElement ?: return@removeElementsIf false
            e.name in permissionTags && AndroidManifestBlock.getAndroidNameValue(e) in names
        }
        for (d in declarations.filter { it.name in names }.distinct()) {
            val e = root.newElement(d.tag)
            e.getOrCreateAndroidAttribute("name", android.R.attr.name).setValueAsString(d.name)
            d.maxSdkVersion?.let {
                e.getOrCreateAndroidAttribute("maxSdkVersion", android.R.attr.maxSdkVersion).apply {
                    setValueType(com.reandroid.arsc.value.ValueType.DEC)
                    setData(it)
                }
            }
            d.flags?.let {
                e.getOrCreateAndroidAttribute("usesPermissionFlags", android.R.attr.usesPermissionFlags).apply {
                    setValueType(com.reandroid.arsc.value.ValueType.HEX)
                    setData(it)
                }
            }
        }
    }
    private fun applyGuestPermissionLauncher(manifest: AndroidManifestBlock, config: Pv7WrapperConfig) {
        val gate = "app.projectv7.wrapper.AbiLaunchActivity"
        val host = "app.projectv7.wrapper.MainActivity"
        val existing = manifest.listApplicationElementsByTag("activity").firstOrNull {
            AndroidManifestBlock.getAndroidNameValue(it) == gate
        }
        fun name(e: com.reandroid.arsc.chunk.xml.ResXmlElement, v: String) {
            e.getOrCreateAndroidAttribute("name", android.R.attr.name).setValueAsString(v)
        }
        val launcher = existing ?: manifest.orCreateApplicationElement.newElement("activity").also {
            val main = manifest.listApplicationElementsByTag("activity").first { e ->
                AndroidManifestBlock.getAndroidNameValue(e) == host
            }
            name(it, gate)
            it.getOrCreateAndroidAttribute("exported", android.R.attr.exported).setValueAsBoolean(true)
            main.removeElementsIf { node ->
                val f = node as? com.reandroid.arsc.chunk.xml.ResXmlElement ?: return@removeElementsIf false
                f.listElements("category").any { c ->
                    AndroidManifestBlock.getAndroidNameValue(c as com.reandroid.arsc.chunk.xml.ResXmlElement) == "android.intent.category.LAUNCHER"
                }
            }
            val filter = it.newElement("intent-filter")
            name(filter.newElement("action"), "android.intent.action.MAIN")
            name(filter.newElement("category"), "android.intent.category.LAUNCHER")
            addPermissionLauncherTargets(it, host)
        }
        addPermissionLauncherMetadata(launcher, config)
    }

    private fun addPermissionLauncherTargets(
        launcher: com.reandroid.arsc.chunk.xml.ResXmlElement, host: String
    ) {
        for (key in listOf("pv7.launch.arm32", "pv7.launch.arm64")) {
            val entry = launcher.newElement("meta-data")
            entry.getOrCreateAndroidAttribute("name", android.R.attr.name).setValueAsString(key)
            entry.getOrCreateAndroidAttribute("value", android.R.attr.value).setValueAsString(host)
        }
    }

    private fun addPermissionLauncherMetadata(
        launcher: com.reandroid.arsc.chunk.xml.ResXmlElement, config: Pv7WrapperConfig
    ) {
        val key = "pv7.guest.permissions"
        val declared = (config.permissionDeclarations?.map { it.name } ?: config.requestedPermissions.toList()).filter { it.isNotBlank() }.sorted().joinToString(",")
        if (declared.isEmpty()) return
        val entry = launcher.listElements("meta-data").firstOrNull {
            AndroidManifestBlock.getAndroidNameValue(it as com.reandroid.arsc.chunk.xml.ResXmlElement) == key
        } as? com.reandroid.arsc.chunk.xml.ResXmlElement ?: launcher.newElement("meta-data")
        entry.getOrCreateAndroidAttribute("name", android.R.attr.name).setValueAsString(key)
        entry.getOrCreateAndroidAttribute("value", android.R.attr.value).setValueAsString(declared)
    }

    private fun applyGuestRecoveryActivity(manifest: AndroidManifestBlock) {
        val name = "app.projectv7.wrapper.GuestRestartActivity"
        val activities = manifest.listApplicationElementsByTag("activity")
        val main = activities.firstOrNull {
            AndroidManifestBlock.getAndroidNameValue(it) == "app.projectv7.wrapper.MainActivity"
        }
        val orientation = main?.searchAttributeByName("screenOrientation")
        val activity = activities.firstOrNull {
            AndroidManifestBlock.getAndroidNameValue(it) == name
        } ?: manifest.orCreateApplicationElement.newElement("activity")
        // Match the host's manifest orientation before Android draws the recovery window.
        // An unspecified host uses behind instead of forcing portrait.
        activity.getOrCreateAndroidAttribute("screenOrientation", android.R.attr.screenOrientation).apply {
            setValueType(com.reandroid.arsc.value.ValueType.DEC)
            setData(orientation?.data ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_BEHIND)
        }
        activity.getOrCreateAndroidAttribute("name", android.R.attr.name).setValueAsString(name)
        activity.getOrCreateAndroidAttribute("exported", android.R.attr.exported).setValueAsBoolean(false)
        activity.getOrCreateAndroidAttribute("process", android.R.attr.process).setValueAsString(":pv7_recovery")
        activity.getOrCreateAndroidAttribute("noHistory", android.R.attr.noHistory).setValueAsBoolean(true)
        activity.getOrCreateAndroidAttribute("excludeFromRecents", android.R.attr.excludeFromRecents).setValueAsBoolean(true)
    }

    private fun applyDocumentsProviders(
        manifest: AndroidManifestBlock,
        selectedModules: List<Pv7ModuleManifest>,
        packageName: String
    ) {
        // Always expose a SAF root for user-managed guest saves, cache, and OBB.
        // Its class is bundled in the generic host template as a secondary DEX.
        // Game-specific providers (e.g. CNRMods) continue to work alongside it.
        val genericProvider = "app.projectv7.wrapper.Pv7GameStorageDocumentsProvider" to ".gamefiles"
        val providers = listOf(genericProvider) + selectedModules.flatMap { module ->
            module.operations.mapNotNull { operation ->
                if (operation.type != "wrapper.addDocumentsProvider") return@mapNotNull null
                val value = operation.value as? JsonObject
                    ?: throw IOException("Module " + module.id + " has invalid documents-provider config")
                val className = value["className"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?: throw IOException("Module " + module.id + " documents provider is missing className")
                val authoritySuffix = value["authoritySuffix"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?: ".documents"
                className to authoritySuffix
            }
        }

        val application = manifest.orCreateApplicationElement
        providers.distinct().forEach { (className, authoritySuffix) ->
            if (manifest.listApplicationElementsByTag("provider").any {
                    AndroidManifestBlock.getAndroidNameValue(it) == className
                }) {
                return@forEach
            }

            val provider = application.newElement("provider")
            provider.createAndroidAttribute("name", android.R.attr.name)
                .setValueAsString(className)
            provider.createAndroidAttribute("authorities", android.R.attr.authorities)
                .setValueAsString(packageName + authoritySuffix)
            provider.createAndroidAttribute("exported", android.R.attr.exported)
                .setValueAsBoolean(true)
            provider.createAndroidAttribute("grantUriPermissions", android.R.attr.grantUriPermissions)
                .setValueAsBoolean(true)
            provider.createAndroidAttribute("permission", android.R.attr.permission)
                .setValueAsString("android.permission.MANAGE_DOCUMENTS")

            val intentFilter = provider.newElement("intent-filter")
            val action = intentFilter.newElement("action")
            action.createAndroidAttribute("name", android.R.attr.name)
                .setValueAsString("android.content.action.DOCUMENTS_PROVIDER")
        }
    }
    private fun applyGenericGuestStoragePaths(
        apk: ApkModule,
        guestPackageName: String,
        scratchRoot: File,
        guestVersionCode: Int?
    ) {
        if (!Regex("^[a-zA-Z_][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)+$")
                .matches(guestPackageName)) {
            throw IOException("Invalid original guest package for PV7 storage mapping")
        }
        val existing = apk.getInputSource(COMPAT_PROPERTIES_APK_PATH)
            ?.openStream()?.bufferedReader()?.use { it.readText() }.orEmpty()

        // The native PV7 compatibility runtime already accepts path.alias.N
        // and turns toFilesRelative into the wrapper's private filesDir.
        // Skip indices defined by other compatibility modules.
        var index = (Regex("(?m)^path\\.alias\\.(\\d+)\\.")
            .findAll(existing)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .maxOrNull() ?: -1) + 1
        val pathAliases = mutableListOf<Pair<String, String>>()
        val externalRoots = listOf(
            "/storage/emulated/0", "/sdcard", "/mnt/sdcard",
            "/storage/sdcard0", "/mnt/shell/emulated/0"
        )
        for (storageRoot in externalRoots) {
            val obb = "$storageRoot/Android/obb/$guestPackageName"
            pathAliases += obb to "GuestSharedStorage/obb"
            val androidData = "$storageRoot/Android/data/$guestPackageName"
            for (kind in listOf("files", "cache", "data")) {
                pathAliases += "$androidData/$kind" to "GuestSharedStorage/$kind"
            }
            pathAliases += androidData to "GuestSharedStorage/data"
        }
        for (appRoot in listOf(
            "/data/data/$guestPackageName",
            "/data/user/0/$guestPackageName",
            "/data/user_de/0/$guestPackageName"
        )) {
            for (kind in listOf("obb", "files", "cache", "data")) {
                pathAliases += "$appRoot/$kind" to "GuestSharedStorage/$kind"
            }
            pathAliases += appRoot to "GuestSharedStorage/data"
        }
        pathAliases += "/Android/obb/$guestPackageName" to "GuestSharedStorage/obb"
        pathAliases += "/Android/data/$guestPackageName/files" to "GuestSharedStorage/files"
        pathAliases += "/Android/data/$guestPackageName/cache" to "GuestSharedStorage/cache"
        pathAliases += "/Android/data/$guestPackageName/data" to "GuestSharedStorage/data"

        val text = buildString {
            append(existing.trimEnd())
            if (isNotEmpty()) append('\n')
            append("guest.package=").append(guestPackageName).append('\n')
            guestVersionCode?.takeIf { it > 0 }?.let {
                append("property.pv7.guestVersionCode=").append(it).append('\n')
            }
            // Do not let the former private-path handler take precedence
            // over the explicit shared files/cache/data aliases.
            append("path.rewritePrivate=false\n")
            for ((from, target) in pathAliases) {
                append("path.alias.").append(index).append(".from=").append(from).append('\n')
                append("path.alias.").append(index).append(".toFilesRelative=")
                    .append(target).append('\n')
                index++
            }
        }
        val generated = File(scratchRoot, "generated/compat.properties")
        generated.parentFile?.mkdirs()
        generated.writeText(text, Charsets.UTF_8)
        replaceFile(apk, generated, COMPAT_PROPERTIES_APK_PATH)
    }
    private fun overlayModulePayloads(
        apk: ApkModule,
        assets: AssetManager,
        selectedModules: List<Pv7ModuleManifest>,
        scratchRoot: File,
        config: Pv7WrapperConfig
    ) {
        val compatLayers = mutableListOf<String>()
        val ordered = selectedModules.sortedWith(
            compareBy<Pv7ModuleManifest> {
                if (it.kind == Pv7ModuleKind.GENERAL) 0 else 1
            }.thenBy { it.id }
        )

        ordered.forEach { module ->
            val sourceRoot = module.sourceAssetPath
            if (sourceRoot.isBlank()) return@forEach

            if (sourceRoot.startsWith("file:")) {
                val payloadRoot = File(sourceRoot.removePrefix("file:"), "payload")
                module.payloadFiles.filterNot { it == module.backend?.wrapperTemplate || it == module.wrapperTemplate }.forEach { relative ->
                    val source = safeChild(payloadRoot, relative)
                    if (!source.isFile) {
                        throw IOException("PV7 module payload missing: " + module.id + "/" + relative)
                    }
                    if (relative == COMPAT_PROPERTIES_APK_PATH) {
                        compatLayers += source.readText(Charsets.UTF_8)
                    } else {
                        overlayPayloadFile(apk, source, relative, scratchRoot, module.id)
                    }
                }
                return@forEach
            }

            val assetModuleRoot = sourceRoot.removePrefix("asset:").trimEnd('/')
            val payloadRoot = assetModuleRoot + "/payload"
            if (module.payloadFiles.isNotEmpty()) {
                val moduleScratch = File(scratchRoot, "module-payloads/" + module.id)
                module.payloadFiles.filterNot { it == module.backend?.wrapperTemplate || it == module.wrapperTemplate }.forEach { relative ->
                    val target = safeChild(moduleScratch, relative)
                    target.parentFile?.mkdirs()
                    assets.open(payloadRoot + "/" + relative).use { input ->
                        FileOutputStream(target).use(input::copyTo)
                    }
                    if (relative == COMPAT_PROPERTIES_APK_PATH) {
                        compatLayers += target.readText(Charsets.UTF_8)
                    } else {
                        overlayPayloadFile(apk, target, relative, scratchRoot, module.id)
                    }
                }
                return@forEach
            }

            val children = assets.list(payloadRoot).orEmpty()
            if (children.isEmpty()) return@forEach
            val moduleScratch = File(scratchRoot, "module-payloads/" + module.id)
            children.forEach { child ->
                overlayAssetNode(
                    apk = apk,
                    assets = assets,
                    assetPath = payloadRoot + "/" + child,
                    apkPath = child,
                    scratchRoot = moduleScratch,
                    config = config
                )
            }
        }

        if (compatLayers.isNotEmpty()) {
            val templateText = apk.getInputSource(COMPAT_PROPERTIES_APK_PATH)
                ?.openStream()?.bufferedReader()?.use { it.readText() }.orEmpty()
            val merged = mergePv7CompatProperties(listOf(templateText) + compatLayers)
            val output = File(scratchRoot, "generated/merged-compat.properties")
            output.parentFile?.mkdirs()
            output.writeText(merged, Charsets.UTF_8)
            replaceFile(apk, output, COMPAT_PROPERTIES_APK_PATH)
        }
    }

    // Native libraries are distributed compressed in catalog modules to keep
    // remote refreshes small. The decompressed entry remains byte-identical to
    // the verified .so before it replaces the template's native library.
    private fun overlayPayloadFile(
        apk: ApkModule,
        source: File,
        relative: String,
        scratchRoot: File,
        moduleId: String
    ) {
        if (!relative.endsWith(".so.pv7z")) {
            replaceFile(apk, source, relative)
            return
        }
        val apkPath = relative.removeSuffix(".pv7z")
        val target = safeChild(File(scratchRoot, "inflated-native/" + moduleId), apkPath)
        target.parentFile?.mkdirs()
        GZIPInputStream(source.inputStream()).use { input ->
            target.outputStream().use(input::copyTo)
        }
        replaceFile(apk, target, apkPath)
    }

    private fun overlayAssetNode(
        apk: ApkModule,
        assets: AssetManager,
        assetPath: String,
        apkPath: String,
        scratchRoot: File,
        config: Pv7WrapperConfig
    ) {
        val children = assets.list(assetPath).orEmpty()
        if (children.isNotEmpty()) {
            children.forEach { child ->
                overlayAssetNode(
                    apk = apk,
                    assets = assets,
                    assetPath = assetPath + "/" + child,
                    apkPath = apkPath.trimEnd('/') + "/" + child,
                    scratchRoot = scratchRoot,
                    config = config
                )
            }
            return
        }

        val target = safeChild(scratchRoot, apkPath)
        target.parentFile?.mkdirs()
        assets.open(assetPath).use { input ->
            FileOutputStream(target).use(input::copyTo)
        }
        replaceFile(apk, target, apkPath)
    }

    private fun extractRequired(
        zip: ZipFile,
        candidates: List<String>,
        target: File
    ) {
        val entry = candidates.asSequence().mapNotNull(zip::getEntry).firstOrNull()
            ?: throw IOException(
                "Required legacy Unity library is missing. Tried: " + candidates.joinToString()
            )
        target.parentFile?.mkdirs()
        zip.getInputStream(entry).use { input ->
            FileOutputStream(target).use(input::copyTo)
        }
    }

    private fun replaceFile(module: ApkModule, file: File, alias: String) {
        module.removeInputSource(alias)
        module.add(FileInputSource(file, alias))
    }

    private fun addDirectory(module: ApkModule, root: File, aliasRoot: String) {
        root.walkTopDown()
            .filter(File::isFile)
            .forEach { file ->
                val relative = file.relativeTo(root).invariantSeparatorsPath
                replaceFile(module, file, aliasRoot.trimEnd('/') + "/" + relative)
            }
    }

    private fun safeChild(root: File, relative: String): File {
        val target = File(root, relative)
        val rootPath = root.canonicalFile.toPath()
        val targetPath = target.canonicalFile.toPath()
        if (!targetPath.startsWith(rootPath)) {
            throw IOException("Unsafe APK entry path: " + relative)
        }
        return target
    }
}
