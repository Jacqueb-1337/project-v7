package app.morphe.manager.domain.pv7

import java.io.File
import java.util.zip.ZipFile
import kotlinx.serialization.Serializable

@Serializable
data class Pv7InputRejectionRule(
    val id: String,
    val requiredEntries: List<String>,
    val reason: String
)

object Pv7InputGuard {
    fun entries(apk: File): Set<String> = ZipFile(apk).use { zip ->
        zip.entries().asSequence().filterNot { it.isDirectory }.map { it.name }.toSet()
    }

    fun rejection(entries: Set<String>, modules: List<Pv7ModuleManifest>): String? =
        modules.asSequence().flatMap { it.inputRejections.asSequence() }
            .firstOrNull { rule -> rule.requiredEntries.isNotEmpty() &&
                rule.reason.isNotBlank() && rule.requiredEntries.all(entries::contains) }
            ?.reason
}
