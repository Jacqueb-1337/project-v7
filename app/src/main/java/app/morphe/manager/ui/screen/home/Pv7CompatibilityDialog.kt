package app.morphe.manager.ui.screen.home

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import app.morphe.manager.domain.pv7.Pv7CatalogLoader
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.morphe.manager.domain.pv7.Pv7AppTarget
import app.morphe.manager.domain.pv7.isRuntimeBackend
import app.morphe.manager.domain.pv7.Pv7GuestBackend
import app.morphe.manager.domain.pv7.Pv7ModuleKind
import app.morphe.manager.domain.pv7.Pv7ModuleBadge
import app.morphe.manager.domain.pv7.Pv7PatchOperation
import app.morphe.manager.domain.pv7.Pv7ResolutionPlan
import app.morphe.manager.domain.pv7.pv7OptionKey
import app.morphe.manager.ui.screen.shared.AppDialog
import app.morphe.manager.ui.screen.shared.AppDialogButtonRow
import app.morphe.manager.ui.screen.shared.AppDialogTextField
import app.morphe.manager.ui.screen.shared.DialogPadding
import app.morphe.manager.ui.screen.shared.SemanticTone
import app.morphe.manager.ui.screen.shared.StatusBadge
import app.morphe.manager.util.IMAGE_MIMETYPE
import app.morphe.manager.util.rememberAdaptiveFilePicker

@Composable
internal fun Pv7CompatibilityDialog(
    packageName: String,
    version: String?,
    target: Pv7AppTarget,
    catalogRepository: String,
    resolution: Pv7ResolutionPlan,
    explicitModuleIds: Set<String>,
    optionValues: Map<String, String>,
    catalogIssues: List<String>,
    downloadingModules: Boolean,
    moduleDownloadError: String?,
    onCatalogChange: (String) -> Unit,
    onToggleModule: (String) -> Unit,
    onOptionChange: (String, String, String) -> Unit,
    onCustomIconPicked: (String, String, Uri) -> Unit,
    onProceed: () -> Unit,
    onDismiss: () -> Unit
) {
    val shownModules = resolution.visibleModules.filter {
        it.selected || it.badge != Pv7ModuleBadge.UNTESTED || it.manifest.kind == Pv7ModuleKind.GENERAL ||
            (resolution.profile == null && it.manifest.isRuntimeBackend)
    }
    val loader = Pv7CatalogLoader(LocalContext.current)
    val needsDownload = shownModules.filter { it.selected && !loader.isModuleDownloaded(it.manifest) }
    var editingCatalog by remember(catalogRepository) { mutableStateOf(catalogRepository) }
    val testedRecommendations = resolution.profile?.takeIf { it.tested }?.recommendedModules.orEmpty().toSet()
    val missingOptions = shownModules
        .filter { it.selected }
        .flatMap { row ->
            row.manifest.operations.mapNotNull { operation ->
                val optionKey = operation.option?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                when (operation.type) {
                    "wrapper.setPackageId",
                    "wrapper.setLauncherLabel",
                    "wrapper.setLauncherIcon",
                    "guest.setPackageId" -> pv7OptionKey(row.manifest.id, optionKey)
                    else -> null
                }
            }
        }
        .any { optionValues[it].isNullOrBlank() }

    AppDialog(
        onDismissRequest = onDismiss,
        title = "Project V7 compatibility",
        description = buildString {
            append(packageName)
            if (!version.isNullOrBlank()) append(" | ").append(version)
        },
        padding = DialogPadding.Compact,
        scrollable = false,
        footer = {
            AppDialogButtonRow(
                primaryText = if (downloadingModules) "Downloading..." else if (needsDownload.isNotEmpty()) "Download & continue" else "Continue",
                onPrimaryClick = onProceed,
                primaryEnabled = !downloadingModules && Pv7GuestBackend.canProceed(target, resolution) &&
                    !missingOptions &&
                    resolution.selectedModuleIds.isNotEmpty() &&
                    (catalogIssues + resolution.issues).isEmpty(),
                secondaryText = "Cancel",
                onSecondaryClick = onDismiss
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (downloadingModules) Pv7CatalogStatus()
            else if (needsDownload.isNotEmpty()) Text("Required downloads: " + needsDownload.joinToString { it.manifest.name })
            moduleDownloadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val profile = resolution.profile
            if (resolution.inputRejection != null) {
                Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.errorContainer) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Unofficial installer detected", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                        Text(resolution.inputRejection, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            } else if (profile != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = if (profile.tested) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            text = if (profile.tested) "Maintainer-tested profile" else "Playable - compatibility unconfirmed",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = profile.notes?.takeIf { it.isNotBlank() }
                                ?: "The selected defaults have been tested for this app/version.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Experimental, untested game",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold)
                        Text(
                            "No maintainer-tested module profile matches this APK. You can try " +
                                "the general compatibility modules, but they might fail to build, " +
                                "launch, render, or play correctly. These suggestions are not " +
                                "proof of game support.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Detected: " + (target.engine?.let {
                                it.id + " " + (it.version ?: "(unknown version)")
                            } ?: "unknown engine") + " ? " +
                                (target.abis.takeIf { it.isNotEmpty() }?.joinToString()
                                    ?: "unknown ABI"),
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (Pv7GuestBackend.isCocos(target)) {
                            Text("Cocos2d-x backend available. Select Cocos2d-x Compatibility to build an experimental wrapper. Other games may need additional JNI, native-library or graphics support.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (resolution.profile == null && !resolution.visibleModules.any { it.selected && it.manifest.isRuntimeBackend }) {
                            Text(
                                Pv7GuestBackend.explanation(target),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                "Continue is disabled because this APK has no supported guest backend.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            target.runtimeAudit?.let { audit ->
                var expanded by remember(audit) { mutableStateOf(false) }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Runtime compatibility audit", style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold)
                        Text("Static Unity ARM32 import coverage (advisory only)", style = MaterialTheme.typography.bodySmall)
                        if (audit.abi != null) {
                            Text("${audit.importCount} imports | ${audit.guestResolved} guest-resolved | ${audit.handlerMatches} bridge matches",
                                style = MaterialTheme.typography.bodySmall)
                            Text("${audit.gaps.size} potential missing handlers | ${audit.dataSymbols.size} data symbols to review",
                                color = if (audit.gaps.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        if (audit.sourceCandidates.isNotEmpty())
                            Text("${audit.sourceCandidates.size} source-only handler candidates (binary unconfirmed)",
                                style = MaterialTheme.typography.bodySmall)
                        if (!audit.complete) Text("Inspection incomplete", color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                        audit.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        Text("A symbol match does not guarantee correct behavior. Dynamic lookups and JNI calls are not audited.",
                            style = MaterialTheme.typography.bodySmall)
                        if (audit.gaps.isNotEmpty() || audit.dataSymbols.isNotEmpty() || audit.sourceCandidates.isNotEmpty()) {
                            OutlinedButton(onClick = { expanded = !expanded }) {
                                Text(if (expanded) "Hide symbol details" else "View symbol details")
                            }
                            if (expanded) {
                                (audit.gaps.map { it to "Missing handler" } + audit.dataSymbols.map { it to "Data / untyped" } + audit.sourceCandidates.map { it to "Source-only candidate" })
                                    .forEach { (gap, kind) ->
                                        Text(gap.symbol, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                        Text(kind + (if (gap.weak) " (weak import)" else "") + " | " + gap.libraries.joinToString(),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                            }
                        }
                    }
                }
            }
            Text("Catalog repository (advanced)", style = MaterialTheme.typography.titleSmall)
            Text(
                "Defaults to the official PV7 catalog. To test a fork, enter owner/repository " +
                    "and reload. Only use catalogs you trust: modules may include APK payloads.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppDialogTextField(
                modifier = Modifier.fillMaxWidth(),
                value = editingCatalog,
                onValueChange = { editingCatalog = it },
                label = { Text("GitHub owner/repository") }
            )
            OutlinedButton(
                enabled = editingCatalog.trim() != catalogRepository,
                onClick = { onCatalogChange(editingCatalog) }
            ) { Text("Load catalog from repository") }

            val allIssues = (catalogIssues + resolution.issues).distinct().filterNot { it == resolution.inputRejection }
            if (allIssues.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Catalog warnings",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        allIssues.forEach { issue ->
                            Text(
                                text = "- " + issue,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            shownModules.forEachIndexed { index, row ->
                val module = row.manifest
                val isExplicit = module.id in explicitModuleIds
                val isRequired = row.selected && !isExplicit
                val isRecommended = module.id in testedRecommendations
                val isSuggested = !isRecommended && row.badge == Pv7ModuleBadge.ENGINE_SUGGESTED
                val canToggle = !isRequired && !downloadingModules

                Surface(
                    onClick = { if (canToggle) onToggleModule(module.id) },
                    enabled = canToggle,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = if (row.selected) {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = row.selected,
                            onCheckedChange = if (canToggle) {
                                { onToggleModule(module.id) }
                            } else null,
                            enabled = canToggle
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = module.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(if (loader.isModuleDownloaded(module)) "Available offline" else "Download required",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (module.description.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = module.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                when {
                                    isRequired -> StatusBadge("Required", tone = SemanticTone.Warning)
                                    isRecommended -> StatusBadge("Recommended", tone = SemanticTone.Primary)
                                    isSuggested -> StatusBadge("Experimental", tone = SemanticTone.Warning)
                                    else -> StatusBadge("Optional", tone = SemanticTone.Neutral)
                                }
                                StatusBadge(module.version, tone = SemanticTone.Neutral)
                            }
                        }
                    }
                }

                if (row.selected) {
                    module.operations.forEach { operation ->
                        Pv7OperationOptionEditor(
                            moduleId = module.id,
                            operation = operation,
                            optionValues = optionValues,
                            onOptionChange = onOptionChange,
                            onCustomIconPicked = onCustomIconPicked
                        )
                    }
                }

                if (index != shownModules.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                }
            }

            if (missingOptions) {
                Text(
                    text = "Configure the selected options before continuing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (shownModules.isEmpty()) {
                Text(
                    text = "No Project V7 compatibility modules matched this APK.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Pv7OperationOptionEditor(
    moduleId: String,
    operation: Pv7PatchOperation,
    optionValues: Map<String, String>,
    onOptionChange: (String, String, String) -> Unit,
    onCustomIconPicked: (String, String, Uri) -> Unit
) {
    val optionKey = operation.option?.takeIf { it.isNotBlank() } ?: return
    val label = when (operation.type) {
        "wrapper.setPackageId" -> "Wrapper package ID"
        "wrapper.setLauncherLabel" -> "Launcher name"
        "guest.setPackageId" -> "Guest package ID"
        "wrapper.setLauncherIcon" -> "Wrapper launcher icon"
        else -> return
    }
    val storageKey = pv7OptionKey(moduleId, optionKey)
    val value = optionValues[storageKey].orEmpty()

    if (operation.type == "wrapper.setLauncherIcon") {
        val picker = rememberAdaptiveFilePicker(
            mimeTypes = arrayOf(IMAGE_MIMETYPE),
            onResult = { uri -> uri?.let { onCustomIconPicked(moduleId, optionKey, it) } }
        )
        AppDialogTextField(
            modifier = Modifier.fillMaxWidth(),
            value = value,
            onValueChange = { onOptionChange(moduleId, optionKey, it) },
            label = { Text(label) },
            placeholder = { Text("Choose an image") },
            isError = value.isBlank(),
            showClearButton = true,
            onFilePickerClick = picker
        )
    } else {
        AppDialogTextField(
            modifier = Modifier.fillMaxWidth(),
            value = value,
            onValueChange = { onOptionChange(moduleId, optionKey, it) },
            label = { Text(label) },
            isError = value.isBlank(),
            showClearButton = true
        )
    }
}
