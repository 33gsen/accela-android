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
 * Bundles the list of games with an Android version (from recomps/recomps.json) as
 * assets/android-versions.json. The app reads a newer one from the network; this is what it knows
 * on the first run and without a connection, so no variant builds without it.
 */
abstract class BundleAndroidVersions : DefaultTask() {
    /** Declared as files, which Gradle accepts when missing: [bundle] explains it better. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val list: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun bundle() {
        val source = list.get().asFile
        if (!source.isFile || source.length() == 0L) {
            throw GradleException("The list of Android versions is missing: $source\nMake it with recomps/update.py.")
        }
        val out = outputDir.get().asFile
        out.deleteRecursively()
        source.copyTo(out.resolve("android-versions.json"))
    }
}
