package accela.build

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Stages the optional ACCELA engine payload into the APK assets, under `assets/engine/`:
 *
 *   assets/engine/engine-payload.tgz        (gzip tar, from engine/dist/engine-payload.tar.gz or -Paccela.enginePayload)
 *   assets/engine/engine-manifest.json      (from engine/dist/engine-manifest.json, when present)
 *
 * NOTE: the asset is named `.tgz` on purpose. AGP's mergeAssets transparently gunzips any asset
 * whose name ends in `.gz`, which would turn the 91 MB payload into a 254 MB `.tar` inside the APK
 * and break the app's `assets.open("engine/engine-payload.tgz")`.
 *
 * The task is only wired into variants when `-Paccela.withEngine=true` or `-Paccela.enginePayload`
 * is passed (see app/build.gradle.kts), so normal UI/QA builds stay lean. Runtime extraction of
 * the payload into `filesDir/engine` is the app's responsibility (engine/INTEGRATION.md).
 */
abstract class StageEngineAssets : DefaultTask() {
    /** Engine distribution directory (may be missing/empty when disabled). */
    @get:InputFiles
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val distFiles: ConfigurableFileCollection

    /** Explicit payload override (`-Paccela.enginePayload=<file>`); takes precedence over [distFiles]. */
    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val payloadOverride: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun stage() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        val dist = distFiles.files.firstOrNull { it.isDirectory }
        val payload = payloadOverride.orNull?.asFile?.takeIf { it.isFile }
            ?: dist?.resolve("engine-payload.tar.gz")?.takeIf { it.isFile }
        if (payload == null) {
            logger.lifecycle(
                "ACCELA engine assets: nenhum payload encontrado em ${dist ?: "<dist ausente>"} — APK sem assets/engine",
            )
            return
        }
        val engineDir = out.resolve("engine").apply { mkdirs() }
        payload.copyTo(engineDir.resolve("engine-payload.tgz"), overwrite = true)
        val manifest = dist?.resolve("engine-manifest.json")?.takeIf { it.isFile }
        manifest?.copyTo(engineDir.resolve("engine-manifest.json"), overwrite = true)
        logger.lifecycle(
            "ACCELA engine assets: engine-payload.tgz (${payload.length() / 1024 / 1024} MiB) + " +
                (manifest?.name ?: "sem engine-manifest.json") + " -> assets/engine/",
        )
    }
}
