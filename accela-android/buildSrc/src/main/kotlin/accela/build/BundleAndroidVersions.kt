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
 * Bundles the lists of games with an Android version as assets: recomps/recomps.json (games on Steam) as
 * android-versions.json and recomps/others.json (the rest) as android-versions-others.json. The app reads
 * newer ones from the network; this is what it knows on the first run and without a connection, so no
 * variant builds without them.
 */
abstract class BundleAndroidVersions : DefaultTask() {
    /** Declared as files, which Gradle accepts when missing: [bundle] explains it better. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val list: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val others: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun bundle() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        for ((source, name) in listOf(list to "android-versions.json", others to "android-versions-others.json")) {
            val file = source.get().asFile
            if (!file.isFile || file.length() == 0L) {
                throw GradleException("A list of Android versions is missing: $file\nMake it with recomps/update.py.")
            }
            file.copyTo(out.resolve(name))
        }
    }
}
