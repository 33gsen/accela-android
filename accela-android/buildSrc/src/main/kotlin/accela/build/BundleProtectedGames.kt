package accela.build

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Bundles protection/games.json as protected-games.json: the games the app warns about before it downloads
 * them. It reads newer ones from the network, and has to know this one without a connection, so no variant
 * builds without it.
 */
abstract class BundleProtectedGames : DefaultTask() {
    /** Declared as files, which Gradle accepts when missing: [bundle] explains it better. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val list: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun bundle() {
        val file = list.get().asFile
        if (!file.isFile || file.length() == 0L) {
            throw GradleException("The list of protected games is missing: $file\nMake it with protection/update.py.")
        }
        val out = outputDir.get().asFile
        out.deleteRecursively()
        file.copyTo(out.resolve("protected-games.json"))
    }
}
