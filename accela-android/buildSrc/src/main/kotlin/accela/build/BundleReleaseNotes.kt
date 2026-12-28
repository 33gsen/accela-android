package accela.build

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * Bundles the release notes of the version being built, for the app's "What's new":
 *
 *   assets/release-notes/en.md       (from release/notes/<versionName>.en.md)
 *   assets/release-notes/pt-BR.md    (from release/notes/<versionName>.pt-BR.md)
 *
 * Every version ships its own summary, so a missing, empty or oversized file stops the build of
 * every variant. Notes of other versions are not packaged.
 */
abstract class BundleReleaseNotes : DefaultTask() {
    @get:Input
    abstract val versionName: Property<String>

    /** Read through [notes]: only the current version's files count as inputs. */
    @get:Internal
    abstract val notesDir: DirectoryProperty

    /** Declared as a list, which Gradle accepts with files that don't exist: [bundle] explains it better. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    val notes: Provider<List<File>>
        get() = notesDir.zip(versionName) { dir, version -> LANGUAGES.map { dir.file("$version.$it.md").asFile } }

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun bundle() {
        val version = versionName.get()
        val texts = LANGUAGES.zip(notes.get()).map { (language, file) -> Triple(language, file, if (file.isFile) file.readText().trim() else null) }
        val problems = texts.mapNotNull { (_, file, text) ->
            when {
                text == null -> "missing: $file"
                text.isEmpty() -> "empty: $file"
                text.length > MAX_CHARS -> "too long (${text.length} characters, the limit is $MAX_CHARS): $file"
                else -> null
            }
        }
        if (problems.isNotEmpty()) {
            throw GradleException(
                "ACCELA $version can't be built without its release notes.\n" +
                    problems.joinToString("\n") { "  - $it" } +
                    "\nWrite a short summary of what changed in $version, in English (.en.md) and Portuguese (.pt-BR.md). " +
                    "The app shows it as \"What's new\" after updating.",
            )
        }
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val target = out.resolve("release-notes").apply { mkdirs() }
        texts.forEach { (language, _, text) -> target.resolve("$language.md").writeText(text + "\n") }
        logger.info("ACCELA release notes: $version -> assets/release-notes/")
    }

    private companion object {
        val LANGUAGES = listOf("en", "pt-BR")

        /** Same limit as `latest.json` (AppUpdateCodec.MAX_NOTES and release/make_release.py). */
        const val MAX_CHARS = 20_000
    }
}
