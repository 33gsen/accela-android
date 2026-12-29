package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.ui.i18n.tr
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * Varredura da biblioteca de jogos em `/sdcard/Games/Pc` (ou destino configurado).
 *
 * Regras:
 *  - só diretórios de primeiro nível contam como jogos; arquivos soltos (`*.pcgame`, `*.steam`,
 *    `.gamenative`, `Read_Me_Instructions.txt`, ...) e pastas ocultas são ignorados;
 *  - a pasta de um download que ainda não terminou ([UnfinishedDownload]) não é um jogo instalado;
 *  - lê `<jogo>/.accela/meta.json` (tolerante a aliases; inválido → ignora o meta, não falha);
 *  - detecta Goldberg por `steam_settings/`, `steam_appid.txt` e `*.dll.valve`/`*.so.valve`
 *    (procura recursiva, como `_find_steam_api_backup_dirs` do ACCELA desktop);
 *  - capa: `.accela/cover.(jpg|png|webp)` → `coverh.*` → `cover.*` → `coverv.*` (convenção GameNative);
 *  - appId/capa: do meta; para jogos pré-existentes sem meta, enriquece com `<pasta>.steam`
 *    (Steam AppID) e detecta registro no GameNative (`.gamenative` / export `.pcgame`/`.steam`);
 *  - tolerante a permissão negada: retorna `accessible=false` + `errors` em vez de lançar;
 *  - ignora `.accela/` no cálculo de tamanho/detecção (é metadado do ACCELA).
 */
object GameLibraryScanner {

    internal const val ACCELA_DIR = ".accela"
    private const val META_FILE = "meta.json"
    private const val MAX_DEPTH = 14

    private val STEAM_API_NAMES = setOf(
        "steam_api.dll",
        "steam_api64.dll",
        "libsteam_api.so",
        "libsteam_api64.so",
    )
    private val COVER_NAMES = listOf("coverh", "cover", "coverv")
    private val COVER_EXTS = listOf("png", "jpg", "jpeg", "webp")

    /** Varre [root] (default `/sdcard/Games/Pc`) e devolve os jogos ordenados por nome. */
    fun scan(root: File = File(AppSettings.DEFAULT_DESTINATION)): LibraryScanResult {
        val now = System.currentTimeMillis()
        if (!root.exists()) {
            return LibraryScanResult(
                root = root.absolutePath,
                games = emptyList(),
                errors = listOf(tr("Destination folder not found: ${root.absolutePath}", "Pasta destino não encontrada: ${root.absolutePath}")),
                accessible = false,
                scannedAtMillis = now,
            )
        }
        if (!root.isDirectory) {
            return LibraryScanResult(
                root = root.absolutePath,
                games = emptyList(),
                errors = listOf(tr("Destination is not a folder: ${root.absolutePath}", "O destino não é uma pasta: ${root.absolutePath}")),
                accessible = false,
                scannedAtMillis = now,
            )
        }
        val entries: Array<File>? = try {
            root.listFiles()
        } catch (e: SecurityException) {
            null
        }
        if (entries == null) {
            return LibraryScanResult(
                root = root.absolutePath,
                games = emptyList(),
                errors = listOf(tr("No permission to read the destination folder: ${root.absolutePath}", "Sem permissão para ler a pasta destino: ${root.absolutePath}")),
                accessible = false,
                scannedAtMillis = now,
            )
        }

        val errors = ArrayList<String>()
        val games = ArrayList<GameItem>()
        for (entry in entries) {
            if (!GameFolders.isGame(entry, root)) continue
            if (UnfinishedDownload.isUnfinished(entry)) continue
            val item = runCatching { scanGame(entry, root) }.getOrElse { e ->
                errors += tr("Failed to read ${entry.name}: ${e.message ?: e::class.java.simpleName}", "Falha ao ler ${entry.name}: ${e.message ?: e::class.java.simpleName}")
                null
            }
            if (item != null) games += item
        }
        return LibraryScanResult(
            root = root.absolutePath,
            games = games.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
            errors = errors,
            accessible = true,
            scannedAtMillis = now,
        )
    }

    /** Lista os diretórios candidatos a jogo em [root] (sem ler metadados). */
    fun findGameDirs(root: File): List<File> {
        val entries = runCatching { root.listFiles() }.getOrNull() ?: return emptyList()
        return entries
            .filter { GameFolders.isGame(it, root) }
            .sortedBy { it.name.lowercase() }
    }

    /** Lê e monta um [GameItem] para a pasta [gameDir]; `null` se não for diretório. */
    fun scanGame(gameDir: File, rootDir: File? = gameDir.parentFile): GameItem? {
        if (!gameDir.exists() || !gameDir.isDirectory) return null
        val name = gameDir.name
        val meta = readMeta(gameDir)
        val walk = walkGameDir(gameDir)

        val registration = runCatching { GameNativeRegistrationDetector.detect(gameDir, rootDir) }.getOrNull()

        // Steam AppID: meta > registro STEAM (export `.steam` / GameNative Steam). O id de um
        // custom game (`CUSTOM_GAME_<hash>`) NÃO é usado como AppID da Steam.
        val appId: String? = meta?.appId?.trim()?.takeIf { it.isNotEmpty() }
            ?: registration?.takeIf { it.source == "STEAM" }?.appId?.toString()

        val headerUrl = meta?.headerUrl?.takeIf { it.isNotBlank() }
            ?: appId?.let { steamHeaderUrl(it) }

        val installed = if (meta?.installedAtMillis != null) {
            meta.installedAtMillis to (meta.installedAt ?: DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(meta.installedAtMillis)))
        } else if (meta?.installedAt != null) {
            val parsed = parseTimestamp(kotlinx.serialization.json.JsonPrimitive(meta.installedAt))
            (parsed?.second ?: gameDir.lastModified()) to (parsed?.first ?: meta.installedAt)
        } else {
            gameDir.lastModified() to DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(gameDir.lastModified()))
        }

        val detection = walk.detection
        val hasExecutable = walk.hasExecutable
        val hasMeta = meta != null
        val readyToPlay = hasMeta || hasExecutable || walk.totalFiles > 0

        return GameItem(
            path = gameDir.absolutePath,
            name = meta?.name?.trim()?.takeIf { it.isNotEmpty() } ?: name,
            appId = appId,
            headerUrl = headerUrl,
            coverPath = findCoverPath(gameDir),
            sizeBytes = walk.sizeBytes,
            installedAt = installed.second,
            installedAtMillis = installed.first,
            goldberg = if (detection.applied) GoldbergStatus.APPLIED else GoldbergStatus.NOT_APPLIED,
            goldbergDetection = detection,
            steamless = meta?.steamless,
            depots = meta?.depots.orEmpty(),
            manifests = meta?.manifests.orEmpty(),
            buildId = meta?.buildId,
            hasMeta = hasMeta,
            hasExecutable = hasExecutable,
            readyToPlay = readyToPlay,
            gameNative = registration,
            meta = meta,
        )
    }

    // ---- meta.json ----------------------------------------------------------------------------

    /** Lê `<jogo>/.accela/meta.json`; `null` se ausente/inválido/sem permissão. */
    fun readMeta(gameDir: File): GameMeta? {
        val file = File(File(gameDir, ACCELA_DIR), META_FILE)
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        return runCatching { GameMetaCodec.decode(text) }.getOrNull()
    }

    /** Escreve `<jogo>/.accela/meta.json` de forma atômica (tmp + rename). */
    fun writeMeta(gameDir: File, meta: GameMeta): Boolean {
        val accelaDir = File(gameDir, ACCELA_DIR)
        return try {
            if (!accelaDir.exists() && !accelaDir.mkdirs()) return false
            val target = File(accelaDir, META_FILE)
            val tmp = File(accelaDir, "$META_FILE.tmp")
            tmp.writeText(GameMetaCodec.encode(meta))
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            true
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    /**
     * Atualiza o flag `goldberg` no `meta.json` após o engine aplicar/remover o Goldberg.
     * Se o jogo ainda não tinha meta (jogo pré-existente), cria um meta mínimo com nome/appid
     * detectados. Retorna o meta salvo, ou `null` se não foi possível escrever.
     */
    fun updateGoldbergMeta(gameDir: File, applied: Boolean): GameMeta? {
        if (!gameDir.isDirectory) return null
        val now = System.currentTimeMillis()
        val existing = readMeta(gameDir)
        val registration = runCatching { GameNativeRegistrationDetector.detect(gameDir) }.getOrNull()
        val base = existing ?: GameMeta(
            appId = registration?.takeIf { it.source == "STEAM" }?.appId?.toString().orEmpty(),
            name = gameDir.name,
            headerUrl = registration?.takeIf { it.source == "STEAM" }?.appId?.let { steamHeaderUrl(it.toString()) },
            installedAt = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(gameDir.lastModified())),
            installedAtMillis = gameDir.lastModified(),
            source = "accela",
        )
        val updated = base.copy(
            goldberg = applied,
            updatedAt = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(now)),
        )
        return if (writeMeta(gameDir, updated)) updated else null
    }

    /** Atualiza o flag `steamless` no `meta.json` após o engine rodar o Steamless. */
    fun updateSteamlessMeta(gameDir: File, applied: Boolean): GameMeta? {
        if (!gameDir.isDirectory) return null
        val now = System.currentTimeMillis()
        val existing = readMeta(gameDir) ?: return null
        val updated = existing.copy(
            steamless = applied,
            updatedAt = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(now)),
        )
        return if (writeMeta(gameDir, updated)) updated else null
    }

    /** Detecta Goldberg na pasta (caminhada recursiva; ignora `.accela`). */
    fun detectGoldberg(gameDir: File): GoldbergDetection = walkGameDir(gameDir).detection

    /** Tamanho total em bytes da pasta do jogo (ignora `.accela`). */
    fun computeSize(gameDir: File): Long = walkGameDir(gameDir).sizeBytes

    /**
     * O que já foi gravado de um download pela metade. O motor cria cada arquivo com o tamanho final
     * antes de preenchê-lo, então o tamanho dos arquivos diria que o jogo está inteiro. [occupied] é o
     * espaço que o arquivo ocupa, ou `null` quando o sistema não informa.
     */
    fun writtenSize(gameDir: File, occupied: (File) -> Long? = ::occupiedBytes): Long =
        gameDir.walkTopDown().onEnter { it.name != ACCELA_DIR }.filter { it.isFile }
            .sumOf { file -> minOf(file.length(), occupied(file) ?: Long.MAX_VALUE) }

    private fun occupiedBytes(file: File): Long? =
        runCatching { android.system.Os.stat(file.path).st_blocks * 512L }.getOrNull()

    // ---- Caminhada ----------------------------------------------------------------------------

    private class WalkResult(
        var sizeBytes: Long = 0L,
        var totalFiles: Int = 0,
        var hasExecutable: Boolean = false,
        var steamSettingsDir: Boolean = false,
        var steamAppIdTxt: Boolean = false,
        val valveBackups: MutableList<String> = ArrayList(),
        val steamApiFiles: MutableList<String> = ArrayList(),
    ) {
        val detection: GoldbergDetection
            get() = GoldbergDetection(
                steamSettingsDir = steamSettingsDir,
                steamAppIdTxt = steamAppIdTxt,
                valveBackups = valveBackups.toList(),
                steamApiFiles = steamApiFiles.toList(),
            )
    }

    private fun walkGameDir(root: File): WalkResult {
        val result = WalkResult()
        val visited = HashSet<String>()
        walkRecursive(root, root, 0, visited, result)
        return result
    }

    private fun walkRecursive(
        root: File,
        dir: File,
        depth: Int,
        visited: MutableSet<String>,
        out: WalkResult,
    ) {
        if (depth > MAX_DEPTH) return
        val canonical = runCatching { dir.canonicalPath }.getOrNull()
        if (canonical != null && !visited.add(canonical)) return // evita loop de symlink
        val entries = try {
            dir.listFiles()
        } catch (e: SecurityException) {
            null
        } ?: return

        for (entry in entries) {
            val name = entry.name
            if (entry.isDirectory) {
                if (name == ACCELA_DIR) continue
                if (name.equals("steam_settings", ignoreCase = true)) out.steamSettingsDir = true
                walkRecursive(root, entry, depth + 1, visited, out)
                continue
            }
            if (!entry.isFile) continue
            val lower = name.lowercase()
            val relative = runCatching { entry.relativeTo(root).path }.getOrDefault(name)
            out.totalFiles++
            out.sizeBytes += runCatching { entry.length() }.getOrDefault(0L)
            when {
                lower == "steam_appid.txt" -> out.steamAppIdTxt = true
                lower.endsWith(".dll.valve") || lower.endsWith(".so.valve") -> out.valveBackups += relative
                lower in STEAM_API_NAMES -> out.steamApiFiles += relative
                lower.endsWith(".exe") && !lower.startsWith("unins") && !lower.startsWith("uninstall") -> out.hasExecutable = true
            }
        }
    }

    // ---- Capa ---------------------------------------------------------------------------------

    /** Primeiro arquivo de capa existente: `.accela/cover.*` → `coverh.*` → `cover.*` → `coverv.*`. */
    fun findCoverPath(gameDir: File): String? {
        val accelaDir = File(gameDir, ACCELA_DIR)
        for (ext in COVER_EXTS) {
            val f = File(accelaDir, "cover.$ext")
            if (f.isFile) return f.absolutePath
        }
        for (base in COVER_NAMES) {
            for (ext in COVER_EXTS) {
                val f = File(gameDir, "$base.$ext")
                if (f.isFile) return f.absolutePath
            }
        }
        return null
    }
}
