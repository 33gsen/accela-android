package com.tachibanalabs.accela.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** One file of a depot, as its manifest lists it. */
data class DepotFile(
    /** Relative to the game's folder, with `/`. */
    val path: String,
    /** SHA-1 of the content, in hex; null when the manifest leaves it out. */
    val sha: String? = null,
) {
    /** Windows doesn't tell cases apart, and manifests of the same game don't always agree on them. */
    val key: String get() = path.lowercase()
}

/** What a package has for one depot: the names of its files, as [DepotFile.key], and when it was made. */
data class PackedDepot(val files: Set<String>, val createdAtSec: Long?)

/** What has to happen in a game's folder for some of its depots to be gone. */
data class DepotRemoval(
    /** Theirs alone: deleted. */
    val delete: List<DepotFile>,
    /** Depots that stay and whose own version of a shared file was replaced by the ones that go. */
    val restore: Set<String>,
)

/**
 * Which file belongs to which depot of an installed game. The manifests that came in the package say it, so
 * they are kept with the game (`.accela/manifests.zip`): Hubcap only has the ones of the latest build.
 */
object DepotFiles {
    private const val KEPT = ".accela/manifests.zip"
    private const val CHANGING = ".accela/changing"
    private val ENTRY = Regex("""(?:^|/)(\d+)_(\d+)\.manifest$""")
    private const val MAX_MANIFEST = 64L * 1024 * 1024

    /** Lists of files by depot, read from the package [zip]. Only the exact manifests in [installed] count. */
    fun read(zip: File, installed: Collection<InstalledDepot>): Map<String, List<DepotFile>> {
        val wanted = installed.mapNotNull { depot -> depot.manifestId?.takeIf { it.isNotBlank() }?.let { depot.id to it } }.toMap()
        if (!zip.isFile || wanted.isEmpty()) return emptyMap()
        return runCatching {
            ZipFile(zip).use { source ->
                source.manifests().filter { (id, gid, _) -> wanted[id] == gid }.mapNotNull { (id, _, entry) ->
                    if (entry.size > MAX_MANIFEST) return@mapNotNull null
                    val files = runCatching { source.getInputStream(entry).use { DepotManifest.files(it.readBytes()) } }.getOrNull()
                    files?.let { id to it }
                }.toMap()
            }
        }.getOrDefault(emptyMap())
    }

    /** The file lists of [ids] in the package [zip]. One that can't be read is left out. */
    fun packed(zip: File, ids: Collection<String>): Map<String, PackedDepot> {
        if (!zip.isFile || ids.isEmpty()) return emptyMap()
        return runCatching {
            ZipFile(zip).use { source ->
                source.manifests().filter { (id, _, entry) -> id in ids && entry.size <= MAX_MANIFEST }.mapNotNull { (id, _, entry) ->
                    val data = source.getInputStream(entry).use { it.readBytes() }
                    val files = DepotManifest.files(data)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    id to PackedDepot(files.mapTo(HashSet(files.size * 2)) { it.key }, DepotManifest.createdAt(data))
                }.toMap()
            }
        }.getOrDefault(emptyMap())
    }

    /** What the package [zip] has, whether or not it is in a game. */
    fun offered(zip: File): List<InstalledDepot> =
        runCatching { ZipFile(zip).use { source -> source.manifests().map { (id, gid, _) -> InstalledDepot(id, gid) } } }.getOrDefault(emptyList())

    /** The lists kept with the game. */
    fun kept(gameDir: File, installed: Collection<InstalledDepot>): Map<String, List<DepotFile>> = read(File(gameDir, KEPT), installed)

    /** Keeps the manifests of what is [installed], from the package it came in and from what was kept before. */
    @Throws(IOException::class)
    fun keep(gameDir: File, zip: File, installed: Collection<InstalledDepot>) {
        val target = File(gameDir, KEPT)
        // With a single depot there is nothing to take out of the game.
        if (installed.size < 2) {
            target.delete()
            return
        }
        val wanted = installed.associate { it.id to it.manifestId }
        val tmp = File(target.path + ".tmp")
        val done = HashSet<String>()
        try {
            ZipOutputStream(tmp.outputStream().buffered()).use { out ->
                for (source in listOf(zip, target).filter { it.isFile }) {
                    ZipFile(source).use { from ->
                        for ((id, gid, entry) in from.manifests()) {
                            if (wanted[id] != gid || !done.add(id)) continue
                            out.putNextEntry(ZipEntry("${id}_$gid.manifest"))
                            from.getInputStream(entry).use { it.copyTo(out) }
                            out.closeEntry()
                        }
                    }
                }
            }
            if (done.isEmpty()) return
            if (!tmp.renameTo(target)) tmp.copyTo(target, overwrite = true)
        } finally {
            tmp.delete()
        }
    }

    /**
     * Takes [gone] out of a game with the depots in [lists]. Null when a list is missing: without every one of
     * them nobody can say which files are shared.
     */
    fun removal(gameDir: File, lists: Map<String, List<DepotFile>>, installed: Collection<String>, gone: Set<String>): DepotRemoval? {
        if (!lists.keys.containsAll(installed) || !lists.keys.containsAll(gone)) return null
        val staying = HashMap<String, MutableList<Pair<String, DepotFile>>>()
        for (id in installed) if (id !in gone) lists.getValue(id).forEach { staying.getOrPut(it.key) { ArrayList(1) } += id to it }
        val delete = LinkedHashMap<String, DepotFile>()
        val restore = LinkedHashSet<String>()
        for (file in gone.flatMap { lists.getValue(it) }) {
            val owners = staying[file.key]
            when {
                owners == null -> delete[file.key] = file
                owners.any { (_, own) -> own.sha == file.sha } -> Unit
                owners.any { (_, own) -> own.sha != null && own.sha == shaOf(gameDir, own) } -> Unit
                owners.none { (id, _) -> id in restore } -> restore += owners.first().first
            }
        }
        return DepotRemoval(delete.values.toList(), restore)
    }

    /** Deletes [files] and the folders they leave empty. Nothing outside [gameDir], and never through a link. */
    fun delete(gameDir: File, files: Collection<DepotFile>): Boolean {
        val root = runCatching { gameDir.canonicalFile }.getOrNull() ?: return false
        val folders = HashSet<File>()
        val known = HashMap<File, Map<String, String>>()
        var clean = true
        for (file in files) {
            val target = locate(root, file, known) ?: continue
            // What the compatibility kept aside for it has no use either.
            for (victim in listOf(target, File(target.path + ".valve"))) {
                if (victim.isFile && !victim.delete()) clean = false
            }
            var folder = target.parentFile
            while (folder != null && folder != root) {
                folders += folder
                folder = folder.parentFile
            }
        }
        // Deepest first; one that still holds something refuses to go.
        folders.sortedByDescending { it.path.length }.forEach { it.delete() }
        return clean
    }

    // ---- changes that can be undone ----------------------------------------------------------------

    /**
     * Before [incoming] is written over an installed game: notes what will be new in the folder and sets aside
     * what will be replaced. [undo] brings the folder back to this, [settle] forgets it.
     */
    @Throws(IOException::class)
    fun begin(gameDir: File, incoming: Collection<DepotFile>) {
        undo(gameDir)
        val root = gameDir.canonicalFile
        val known = HashMap<File, Map<String, String>>()
        val notes = File(gameDir, CHANGING)
        val before = File(notes, "before")
        if (!before.isDirectory && !before.mkdirs()) throw IOException("Cannot create ${before.path}")
        val new = ArrayList<String>()
        for (file in incoming.distinctBy { it.key }) {
            val target = locate(root, file, known)
            if (target == null) {
                if ('\n' !in file.path) new += file.path
                continue
            }
            if (file.sha != null && !File(target.path + ".valve").isFile && file.sha == shaOf(gameDir, file)) continue
            for (own in listOf(target, File(target.path + ".valve"))) {
                if (own.isFile) own.copyTo(File(before, own.relativeTo(root).path), overwrite = true)
            }
        }
        // Written last: without it nothing was touched yet.
        File(notes, "new.txt").writeText(new.joinToString("\n"))
    }

    /** True when a change to this game was cut short, by the system or by a flat battery. */
    fun isChanging(gameDir: File): Boolean = File(gameDir, CHANGING).isDirectory

    /** The folder as it was before [begin]. */
    fun undo(gameDir: File) {
        val notes = File(gameDir, CHANGING)
        if (!notes.isDirectory) return
        val new = File(notes, "new.txt")
        if (new.isFile) {
            delete(gameDir, new.readLines().filter { it.isNotBlank() }.map { DepotFile(it) })
            val before = File(notes, "before")
            before.walkTopDown().filter { it.isFile }.forEach { it.copyTo(File(gameDir, it.relativeTo(before).path), overwrite = true) }
        }
        notes.deleteRecursively()
    }

    fun settle(gameDir: File) {
        File(gameDir, CHANGING).deleteRecursively()
    }

    private fun shaOf(gameDir: File, file: DepotFile): String? = runCatching {
        val target = locate(gameDir.canonicalFile, file, HashMap()) ?: return null
        // The original, when the compatibility put its own in its place.
        val original = File(target.path + ".valve").takeIf { it.isFile } ?: target
        val digest = MessageDigest.getInstance("SHA-1")
        original.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /** The file on disk, whatever the case of its folders. Null when it isn't there or would be outside [root]. */
    private fun locate(root: File, file: DepotFile, known: MutableMap<File, Map<String, String>>): File? {
        var at = root
        val parts = file.path.split('/')
        for ((index, part) in parts.withIndex()) {
            if (part.isEmpty() || part == "." || part == "..") return null
            val exact = File(at, part)
            at = if (exact.exists()) exact else {
                val names = known.getOrPut(at) { at.list().orEmpty().associateBy { it.lowercase() } }
                File(at, names[part.lowercase()] ?: return null)
            }
            if (index < parts.lastIndex && !at.isDirectory) return null
        }
        val real = runCatching { at.canonicalFile }.getOrNull() ?: return null
        return at.takeIf { it.isFile && real.path.startsWith(root.path + File.separator) && real.name == it.name && real.parentFile == it.parentFile?.canonicalFile }
    }

    private fun ZipFile.manifests(): List<Triple<String, String, ZipEntry>> = entries().asSequence().mapNotNull { entry ->
        ENTRY.find(entry.name)?.destructured?.let { (id, gid) -> Triple(id, gid, entry) }
    }.toList()
}

/** Reader of Steam's depot manifests: the same format the engine reads in `manifestinfo.py`. */
internal object DepotManifest {
    private const val PAYLOAD = 0x71F617D0
    private const val METADATA = 0x1F4812BE
    private const val DIRECTORY = 0x40L

    /** Null when it isn't one, or when its names can't be read without the depot's key. */
    fun files(data: ByteArray): List<DepotFile>? = runCatching {
        val reader = Reader(data)
        if (reader.int(0) != PAYLOAD) return null
        val end = 8 + reader.int(4)
        if (end < 8 || end > data.size || reader.encrypted(end)) return null
        val files = ArrayList<DepotFile>()
        reader.fields(8, end) { field, wire, from, to, _ ->
            if (field != 1 || wire != 2) return@fields
            var name = ""
            var flags = 0L
            var sha: String? = null
            reader.fields(from, to) { f, w, a, b, value ->
                when {
                    f == 1 && w == 2 -> name = String(data, a, b - a, Charsets.UTF_8)
                    f == 3 && w == 0 -> flags = value
                    f == 5 && w == 2 -> sha = (a until b).joinToString("") { "%02x".format(data[it]) }
                }
            }
            val path = name.trimEnd('\u0000').replace('\\', '/').trim('/')
            if (path.isNotEmpty() && flags and DIRECTORY == 0L && !name.endsWith("\\")) files += DepotFile(path, sha)
        }
        files
    }.getOrNull()

    /** Epoch seconds. */
    fun createdAt(data: ByteArray): Long? = runCatching {
        val reader = Reader(data)
        val at = 8 + reader.int(4)
        if (reader.int(at) != METADATA) return null
        var created: Long? = null
        reader.fields(at + 8, at + 8 + reader.int(at + 4)) { field, wire, _, _, value -> if (field == 3 && wire == 0) created = value }
        created?.takeIf { it > 0L }
    }.getOrNull()

    private class Reader(private val data: ByteArray) {
        private var at = 0

        fun int(from: Int): Int =
            (0..3).fold(0) { sum, i -> sum or ((data[from + i].toInt() and 0xFF) shl (8 * i)) }

        fun encrypted(from: Int): Boolean {
            if (from + 8 > data.size || int(from) != METADATA) return false
            var found = false
            fields(from + 8, from + 8 + int(from + 4)) { field, wire, _, _, value -> if (field == 4 && wire == 0 && value != 0L) found = true }
            return found
        }

        fun fields(from: Int, end: Int, each: (field: Int, wire: Int, from: Int, to: Int, value: Long) -> Unit) {
            require(from <= end && end <= data.size)
            var pos = from
            while (pos < end) {
                val tag = varint(pos, end).toInt()
                pos = at
                when (val wire = tag and 7) {
                    0 -> {
                        val value = varint(pos, end)
                        pos = at
                        each(tag ushr 3, wire, pos, pos, value)
                    }
                    1 -> pos += 8
                    2 -> {
                        val length = varint(pos, end)
                        pos = at
                        require(length >= 0 && length <= end - pos)
                        each(tag ushr 3, wire, pos, pos + length.toInt(), 0L)
                        pos += length.toInt()
                    }
                    5 -> pos += 4
                    else -> error("Unknown wire type $wire")
                }
            }
            require(pos == end)
        }

        private fun varint(from: Int, end: Int): Long {
            var pos = from
            var shift = 0
            var result = 0L
            while (true) {
                require(pos < end && shift < 70)
                val byte = data[pos++].toInt()
                result = result or ((byte and 0x7F).toLong() shl shift)
                if (byte and 0x80 == 0) break
                shift += 7
            }
            at = pos
            return result
        }
    }
}

/** [checked] with the lists of the package [zip]. They are only read when there is a copy to look at. */
suspend fun DepotList.checkedIn(zip: File): DepotList {
    val ids = depots.filter { it.copyOf != null }.flatMap { listOfNotNull(it.id, it.copyOf) }.toSet()
    return if (ids.isEmpty()) this else withContext(Dispatchers.IO) { checked(DepotFiles.packed(zip, ids)) }
}
