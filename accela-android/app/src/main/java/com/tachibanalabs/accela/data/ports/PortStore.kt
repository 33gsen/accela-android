package com.tachibanalabs.accela.data.ports

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What ACCELA has to remember about Android versions: the size of each app it installed, to tell its own
 * from one that was updated elsewhere, and the files [com.tachibanalabs.accela.service.PortFilesProvider]
 * may show, and what the projects answered about their newest app. Everything blocks.
 */
class PortStore(private val file: File) {
    @Serializable
    private data class Stored(
        val installed: Map<String, Long> = emptyMap(),
        /** Where each of those apps came from. */
        val from: Map<String, String> = emptyMap(),
        val files: List<String> = emptyList(),
        /** When each app was asked about, by [PortReleases.key]. */
        val asked: Map<String, Long> = emptyMap(),
        val releases: Map<String, PortRelease> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun installedSizes(): Map<String, Long> = read().installed

    /** Address of the APK each app came from, by package. */
    @Synchronized
    fun sources(): Map<String, String> = read().from

    @Synchronized
    fun installed(packageName: String, size: Long, url: String) =
        write(read().let { it.copy(installed = it.installed + (packageName to size), from = it.from + (packageName to url)) })

    @Synchronized
    fun asked(): Map<String, Long> = read().asked

    @Synchronized
    fun releases(): Map<String, PortRelease> = read().releases

    /** True when [release] is news. Null (nothing usable there) keeps what was known. */
    @Synchronized
    fun answered(key: String, at: Long, release: PortRelease?): Boolean {
        val stored = read()
        val news = release != null && stored.releases[key] != release
        write(stored.copy(asked = stored.asked + (key to at), releases = if (news) stored.releases + (key to release!!) else stored.releases))
        return news
    }

    @Synchronized
    fun files(): List<File> = read().files.map(::File).filter { it.isFile }

    /** True when the list changed. */
    @Synchronized
    fun offer(files: List<String>): Boolean {
        val stored = read()
        if (stored.files == files) return false
        write(stored.copy(files = files))
        return true
    }

    private fun read(): Stored = runCatching { json.decodeFromString(Stored.serializer(), file.readText()) }.getOrDefault(Stored())

    private fun write(next: Stored) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.encodeToString(Stored.serializer(), next))
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    companion object {
        fun of(filesDir: File) = PortStore(File(filesDir, "ports.json"))
    }
}
