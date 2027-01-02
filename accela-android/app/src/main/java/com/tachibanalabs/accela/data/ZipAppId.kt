package com.tachibanalabs.accela.data

import java.io.InputStream
import java.util.zip.ZipInputStream

/** Which game a .zip is for, as the engine reads it: the first app of the script inside. The file's name may say anything. */
object ZipAppId {
    private val first = Regex("""addappid\(\s*"?(\d{1,10})""", RegexOption.IGNORE_CASE)
    private const val MAX_ENTRIES = 2_000
    private const val MAX_SCRIPT = 1024 * 1024

    fun read(zip: InputStream): String? {
        val stream = ZipInputStream(zip)
        generateSequence { stream.nextEntry }.take(MAX_ENTRIES).firstOrNull { it.name.endsWith(".lua", ignoreCase = true) } ?: return null
        val script = ByteArray(MAX_SCRIPT)
        var size = 0
        while (size < script.size) size += stream.read(script, size, script.size - size).takeIf { it > 0 } ?: break
        return first.find(String(script, 0, size))?.groupValues?.get(1)
    }
}
