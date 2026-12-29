package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.util.StoragePaths
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * What the engine says → what the user reads.
 *
 * The engine names its own parts and files in logs, errors and diagnostics. Nobody outside the code
 * needs those names, so everything it prints goes through here before it reaches the console, an
 * error card, a notification or the Status screen. Pure text: no behaviour depends on it, and the
 * untouched output still goes to the job's private events file.
 *
 * Only raw engine output belongs in [log], [failure] and [scrub]. Text written by the app is
 * already plain and may contain a game's name, which must never be rewritten.
 */
object EngineCopy {

    // ---- Content -------------------------------------------------------------------------------

    /** "1 content item" / "3 content items". */
    fun contentCount(n: Int): String =
        if (n == 1) tr("1 content item", "1 item de conteúdo") else tr("$n content items", "$n itens de conteúdo")

    /** "2 of 4 content items". */
    fun contentOf(done: Int, total: Int): String =
        if (total == 1) tr("$done of 1 content item", "$done de 1 item de conteúdo")
        else tr("$done of $total content items", "$done de $total itens de conteúdo")

    /** Short count for tight lines that already say what is being counted. */
    fun itemCount(n: Int): String = if (n == 1) tr("1 item", "1 item") else tr("$n items", "$n itens")

    fun contentLabel(id: String): String = tr("Content $id", "Conteúdo $id")

    /** Live detail while downloading. One item needs no numbering. */
    fun contentProgress(index: Int?, total: Int?): String =
        if (index != null && total != null && total > 1) {
            tr("Content ${index.coerceIn(1, total)} of $total", "Conteúdo ${index.coerceIn(1, total)} de $total")
        } else {
            tr("Downloading content…", "Baixando conteúdo…")
        }

    /**
     * Description of a content item as shown on its card; blank when it only repeats the number.
     * For display only: the automatic selection reads the original text.
     */
    fun contentDescription(raw: String): String =
        if (NUMBERED_CONTENT.matches(raw.trim())) "" else CONTENT_WORD.replace(raw.trim()) { tr("Content", "Conteúdo") }

    /** Before the content comes: files being created, or, over an existing folder, what is there being checked. */
    fun preparingFiles(count: Int, checking: Boolean): String =
        if (checking) tr("Checking files $count…", "Conferindo arquivos $count…") else tr("Preparing files $count…", "Preparando arquivos $count…")

    /** From the second attempt on it says which one it is: without a network they take about a minute. */
    fun connecting(attempt: Int): String =
        tr("Connecting to the server…", "Conectando ao servidor…") + if (attempt > 1) tr(" attempt $attempt", " tentativa $attempt") else ""

    // ---- Phases --------------------------------------------------------------------------------

    /** Detail line of every step except the download, which reports its own progress. */
    fun phaseDetail(phase: JobPhase): String = when (phase) {
        JobPhase.STEAMLESS -> tr("Preparing the game…", "Preparando o jogo…")
        JobPhase.GOLDBERG -> tr("Applying compatibility…", "Aplicando compatibilidade…")
        else -> phase.label
    }

    // ---- Console -------------------------------------------------------------------------------

    /** Name of a log source, short enough for the console column. */
    fun module(raw: String): String = when (raw) {
        "core.depot" -> "core.content"
        "core.steamless" -> "core.prepare"
        "core.goldberg" -> "core.compat"
        else -> raw
    }

    /** One engine log line in plain words, or null when it is only a tool talking to itself. */
    fun log(message: String): String? {
        val raw = message.trim()
        if (TOOL_CHATTER.containsMatchIn(raw)) return null
        for ((pattern, say) in LOG_LINES) {
            pattern.matchEntire(raw)?.let { return say(it.groupValues) }
        }
        return scrub(raw)
    }

    // ---- Failures ------------------------------------------------------------------------------

    data class Failure(val title: String, val message: String, val code: String)

    /**
     * Turns an engine error (`code`, `title`, `message`) into what happened and what to do. When the
     * engine knows why a download stopped it says so in [details], and that wins over the message.
     */
    fun failure(code: String?, title: String?, message: String?, details: JsonObject? = null): Failure {
        val id = code?.takeIf { it.isNotBlank() } ?: "E_ENGINE"
        knownCause(details)?.let { (title, message) -> return Failure(title, message, code(id)) }
        return Failure(title = failureTitle(id, title), message = failureMessage(id, message.orEmpty(), onCard(details)), code = code(id))
    }

    /** Error codes stay searchable, without naming a component: `E_DEPOT` → `E_CONTENT`. */
    fun code(raw: String): String = CODE_WORDS.fold(raw) { text, (from, to) ->
        text.replace(from, to).replace(from.uppercase(), to.uppercase())
    }

    private fun knownCause(details: JsonObject?): Pair<String, String>? = when (details?.text("cause")) {
        "space" -> {
            val card = onCard(details)
            val missing = (details["missing_bytes"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0L }
            tr("Not enough space", "Espaço insuficiente") to
                if (missing != null && card) {
                    tr("Free up ${formatBytes(missing)} on the SD card and try again.", "Libere ${formatBytes(missing)} no cartão SD e tente de novo.")
                } else if (missing != null) {
                    tr("Free up ${formatBytes(missing)} and try again.", "Libere ${formatBytes(missing)} e tente de novo.")
                } else {
                    noSpace(card)
                }
        }
        "denied" -> failureTitle("E_DOWNLOAD", null) to noPermission(onCard(details))
        "locked" -> failureTitle("E_DOWNLOAD", null) to tr(
            "This game's files are still in use by another download. Wait a moment and try again.",
            "Os arquivos deste jogo ainda estão em uso por outro download. Espere um pouco e tente de novo.",
        )
        "key" -> failureTitle("E_DOWNLOAD", null) to tr(
            "The key in this zip doesn't open the game's files. Get a new zip and try again.",
            "A chave deste zip não abre os arquivos do jogo. Baixe um zip novo e tente de novo.",
        )
        "filesize" -> failureTitle("E_DOWNLOAD", null) to tr(
            "This game has a file too big for the card's format (FAT32 stops at 4 GB). Use the internal storage or an exFAT card.",
            "Este jogo tem um arquivo grande demais para o formato do cartão (o FAT32 para em 4 GB). Use o armazenamento interno ou um cartão em exFAT.",
        )
        "refused" -> failureTitle("E_DOWNLOAD", null) to refused()
        "offline", "connection" -> failureTitle("E_STEAM", null) to noConnection()
        else -> null
    }

    private fun failureTitle(code: String, title: String?): String = when (code) {
        "E_USAGE" -> tr("Invalid request", "Pedido inválido")
        "E_ZIP", "E_LUA" -> tr("Couldn't read the zip", "Não consegui ler o zip")
        "E_DEPOT" -> tr("Content not available", "Conteúdo indisponível")
        "E_DOWNLOAD" -> tr("Couldn't download the content", "Falha ao baixar o conteúdo")
        "E_STEAM" -> tr("No connection to the server", "Sem conexão com o servidor")
        "E_STEAMLESS" -> tr("Preparation failed", "Falha na preparação")
        "E_GOLDBERG" -> tr("Compatibility failed", "Falha na compatibilidade")
        "E_RUNTIME" -> tr("Engine unavailable", "Motor indisponível")
        "E_CANCELLED" -> tr("Task cancelled", "Tarefa cancelada")
        "E_INTERNAL" -> tr("Internal engine error", "Erro interno do motor")
        else -> title?.takeIf { it.isNotBlank() }?.let(::scrub) ?: tr("Engine failure", "Falha no motor")
    }

    private fun failureMessage(code: String, raw: String, card: Boolean): String {
        if (NO_SPACE.containsMatchIn(raw)) {
            return noSpace(card)
        }
        if (NO_PERMISSION.containsMatchIn(raw)) {
            return noPermission(card)
        }
        if (raw.startsWith("Game directory not found")) {
            return tr("The game folder was not found.", "A pasta do jogo não foi encontrada.")
        }
        return when (code) {
            "E_USAGE" -> tr("The engine didn't accept this request.", "O motor não aceitou este pedido.")
            "E_ZIP", "E_LUA" -> if (raw.startsWith("Zip file not found")) {
                tr("The zip file was not found.", "O arquivo zip não foi encontrado.")
            } else {
                tr("The zip is damaged or isn't in the expected format.", "O zip está danificado ou não está no formato esperado.")
            }
            "E_DEPOT" -> if (raw.startsWith("appid mismatch")) {
                tr("This zip belongs to another game.", "Este zip é de outro jogo.")
            } else {
                tr(
                    "Part of the selected content isn't in this zip. Change the selection or choose another zip.",
                    "Parte do conteúdo selecionado não está neste zip. Mude a seleção ou escolha outro zip.",
                )
            }
            "E_DOWNLOAD" -> downloadFailure(raw)
            "E_STEAM" -> noConnection()
            "E_STEAMLESS" -> tr(
                "The game's files couldn't be prepared. Try again, or turn off “Prepare the game” in Settings.",
                "Não foi possível preparar os arquivos do jogo. Tente de novo ou desligue “Preparar o jogo” em Ajustes.",
            )
            "E_GOLDBERG" -> if ("removed" in raw) {
                tr("Compatibility couldn't be removed from this game.", "Não foi possível remover a compatibilidade deste jogo.")
            } else {
                tr("Compatibility couldn't be applied to this game.", "Não foi possível aplicar a compatibilidade neste jogo.")
            }
            "E_RUNTIME" -> tr(
                "Part of the engine didn't start. Open Status & diagnostics to see which one.",
                "Uma parte do motor não iniciou. Abra Status e diagnóstico para ver qual.",
            )
            "E_CANCELLED" -> tr("The task was cancelled.", "A tarefa foi cancelada.")
            else -> scrub(raw).ifBlank { tr("Unexpected engine failure.", "Falha inesperada no motor.") }
        }
    }

    private fun downloadFailure(raw: String): String {
        val exit = EXIT_CODE.find(raw)?.groupValues?.get(1)
        return when {
            REFUSED.containsMatchIn(raw) -> refused()
            NO_CONNECTION.containsMatchIn(raw) -> noConnection()
            exit != null -> tr("The download stopped before it finished (code $exit). Try again.", "O download parou antes de terminar (código $exit). Tente de novo.")
            else -> tr("The download stopped before it finished. Try again.", "O download parou antes de terminar. Tente de novo.")
        }
    }

    /** The engine says which folder it was writing to; on a card, "this device" would mislead. */
    private fun onCard(details: JsonObject?): Boolean =
        details?.text("dest")?.let(StoragePaths::removableRoot) != null

    private fun noSpace(card: Boolean): String =
        if (card) tr("There isn't enough free space on the SD card.", "Não há espaço livre suficiente no cartão SD.")
        else tr("There isn't enough free space on this device.", "Não há espaço livre suficiente neste aparelho.")

    private fun noPermission(card: Boolean): String =
        if (card) {
            tr(
                "ACCELA couldn't write to the SD card. Open the destination folder in Settings to check the access.",
                "O ACCELA não conseguiu gravar no cartão SD. Abra a pasta destino em Ajustes para conferir o acesso.",
            )
        } else {
            tr("ACCELA couldn't write to the folder. Check the storage permission.", "O ACCELA não conseguiu gravar na pasta. Confira a permissão de armazenamento.")
        }

    private fun refused(): String =
        tr("The server refused this content. The zip may be out of date.", "O servidor recusou este conteúdo. O zip pode estar desatualizado.")

    fun noConnection(): String =
        tr("Couldn't connect. Check your network and try again.", "Não foi possível conectar. Verifique a rede e tente de novo.")

    // ---- Diagnostics ---------------------------------------------------------------------------

    /** `accela --health` as one line per thing the engine does for the user. */
    fun health(root: JsonObject): List<String> {
        val checks = root["checks"] as? JsonObject ?: return emptyList()
        fun ok(vararg names: String): Boolean? =
            names.mapNotNull { (checks[it] as? JsonObject)?.flag("ok") }.takeIf { it.isNotEmpty() }?.all { it }
        fun line(label: String, ok: Boolean?): String? =
            ok?.let { "$label: ${if (it) "ok" else tr("failed", "falhou")}" }
        val internal = (checks["storage"] as? JsonObject)?.get("sdcard") as? JsonObject
        val servers = ((checks["dns"] as? JsonObject)?.get("servers") as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        return listOfNotNull(
            root.text("engine_version")?.let { tr("Version: $it", "Versão: $it") },
            line(tr("Base", "Base"), ok("rootfs", "python", "proot")),
            line(tr("Content download", "Download de conteúdo"), ok("dotnet", "depotdownloader")),
            line(tr("Game versions", "Versões dos jogos"), ok("pics")),
            line(tr("Preparation", "Preparação"), ok("steamless")),
            line(tr("Compatibility", "Compatibilidade"), ok("goldberg", "genints")),
            // Always the internal storage, wherever the games go: the free space of the destination
            // is measured by the app and shown beside it.
            line(tr("Internal storage", "Armazenamento interno"), internal?.flag("ok")),
            servers.takeIf { it.isNotEmpty() }?.let { "DNS: ${it.joinToString(", ")}" },
        )
    }

    private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    // ---- Fallback ------------------------------------------------------------------------------

    /**
     * Last resort for output nobody planned for: same sentence, component names swapped for what
     * they do. The engine writes these in English, so the replacements are English too.
     */
    fun scrub(raw: String): String {
        val start = CODES.replace(raw) { code(it.value) }
        return TERMS.fold(start) { text, (pattern, word) ->
            pattern.replace(text) { m -> if (m.range.first == 0) word.replaceFirstChar { it.uppercase() } else word }
        }
    }

    private val NUMBERED_CONTENT = Regex("depot\\s*#?\\d+", RegexOption.IGNORE_CASE)
    private val CONTENT_WORD = Regex("\\bdepots?\\b", RegexOption.IGNORE_CASE)
    private val EXIT_CODE = Regex("exit code (-?\\d+)")
    private val NO_SPACE = Regex("no space left|not enough space|disk full|errno 28", RegexOption.IGNORE_CASE)
    private val NO_PERMISSION = Regex("permission denied|access to the path|read-only file system|errno 13", RegexOption.IGNORE_CASE)
    private val REFUSED = Regex("\\b40[13]\\b|no valid depot key|access denied|forbidden", RegexOption.IGNORE_CASE)
    private val NO_CONNECTION = Regex("InitializeSteam failed|AsyncJobFailed|download servers|connect|timed? ?out|network|unreachable|resolve|socket|logon", RegexOption.IGNORE_CASE)

    /** Verbose output of the preparation tool, forwarded with its own prefix. */
    private val TOOL_CHATTER = Regex("^steamless: ")

    private val CODE_WORDS = listOf(
        "Steamless" to "Preparation",
        "SteamStub" to "Preparation",
        "Goldberg" to "Compatibility",
        "Depot" to "Content",
        "Steam" to "Server",
        "Rootfs" to "Engine",
        "Proot" to "Engine",
        "Dotnet" to "Engine",
    )

    /** `DEPOT_CONNECT_TIMEOUT`, `E_STEAMLESS`. */
    private val CODES = Regex("\\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+\\b")

    private fun onOff(flag: String): String = if (flag.equals("true", ignoreCase = true)) tr("on", "sim") else tr("off", "não")

    private val LOG_LINES: List<Pair<Regex, (List<String>) -> String>> = listOf(
        // Zip
        Regex("Lendo zip: (.+)") to { g -> tr("Reading zip: ${g[1]}", "Lendo zip: ${g[1]}") },
        Regex("LUA lido · appid (\\S+) · (.+) · (\\d+) depot\\(s\\) selecionado\\(s\\) · goldberg=(\\w+) steamless=(\\w+).*") to { g ->
            tr(
                "Zip read · AppID ${g[1]} · ${g[2]} · ${contentCount(g[3].toIntOrNull() ?: 0)} · compatibility: ${onOff(g[4])} · preparation: ${onOff(g[5])}",
                "Zip lido · AppID ${g[1]} · ${g[2]} · ${contentCount(g[3].toIntOrNull() ?: 0)} · compatibilidade: ${onOff(g[4])} · preparação: ${onOff(g[5])}",
            )
        },
        Regex("Destino: (.+) ; depots: (.+)") to { g -> tr("Destination: ${g[1]} · content: ${g[2]}", "Destino: ${g[1]} · conteúdo: ${g[2]}") },
        // Connection
        Regex("Connecting to Steam3?\\W*Done.*") to { _ -> tr("Connected to the server", "Conectado ao servidor") },
        Regex("Connecting to Steam3?\\W*") to { _ -> tr("Connecting to the server…", "Conectando ao servidor…") },
        Regex("Logging anonymously into Steam3?\\W*Done.*") to { _ -> tr("Session started", "Sessão iniciada") },
        Regex("Logging anonymously into Steam3?\\W*") to { _ -> tr("Starting the session…", "Iniciando a sessão…") },
        Regex("Disconnected from Steam3?\\W*") to { _ -> tr("Disconnected from the server", "Desconectado do servidor") },
        Regex("Connection to Steam3? failed\\. Trying again \\(#?(\\d+)\\).*") to { g ->
            tr("The connection failed. Trying again (${g[1]})", "A conexão falhou. Tentando de novo (${g[1]})")
        },
        Regex("(?:Timeout connecting to Steam3?|Could not connect to Steam3?)\\b.*") to { _ -> noConnection() },
        Regex("(?:Error: )?InitializeSteam failed.*") to { _ -> noConnection() },
        Regex("Depot \\d+ stopped \\(.*\\)\\. Trying again \\(#(\\d+)\\)") to { g ->
            tr("The download stopped. Trying again (${g[1]})", "O download parou. Tentando de novo (${g[1]})")
        },
        // Content
        Regex("--- Starting download for depot (\\d+) \\((\\d+)/(\\d+)\\) \\[Size: (.+)\\] ---") to { g ->
            tr("Downloading content ${g[2]} of ${g[3]} · ${g[4]}", "Baixando conteúdo ${g[2]} de ${g[3]} · ${g[4]}")
        },
        Regex("Got AppInfo for .*") to { _ -> tr("Game data received", "Dados do jogo recebidos") },
        Regex("Got depot key for (\\d+) result: (.+)") to { g -> tr("Access to content ${g[1]}: ${g[2]}", "Acesso ao conteúdo ${g[1]}: ${g[2]}") },
        Regex("Processing depot (\\d+).*") to { g -> tr("Checking content ${g[1]}", "Verificando conteúdo ${g[1]}") },
        Regex("Downloading depot (\\d+) manifest.*") to { g -> tr("Getting the file list of content ${g[1]}", "Buscando a lista de arquivos do conteúdo ${g[1]}") },
        Regex("Downloading depot (\\d+).*") to { g -> tr("Downloading content ${g[1]}", "Baixando conteúdo ${g[1]}") },
        Regex("Already have manifest \\d+ for depot (\\d+).*") to { g ->
            tr("The file list of content ${g[1]} is already here", "A lista de arquivos do conteúdo ${g[1]} já está aqui")
        },
        Regex("Manifest \\d+ \\((.+)\\)") to { g -> tr("File list from ${g[1]}", "Lista de arquivos de ${g[1]}") },
        Regex("Depot (\\d+) - Downloaded (\\d+) bytes \\(.*") to { g ->
            tr("Content ${g[1]}: ${g[2]} bytes downloaded", "Conteúdo ${g[1]}: ${g[2]} bytes baixados")
        },
        Regex("Total downloaded: (\\d+) bytes \\(.*\\) from (\\d+) depots?") to { g ->
            val items = contentCount(g[2].toIntOrNull() ?: 0)
            tr("Total: ${g[1]} bytes downloaded · $items", "Total: ${g[1]} bytes baixados · $items")
        },
        Regex("Depot (\\d+) complete: (.+) downloaded \\(.*") to { g -> tr("Content ${g[1]} complete · ${g[2]}", "Conteúdo ${g[1]} concluído · ${g[2]}") },
        // Preparation
        Regex("Steamless: processing (\\d+)/(\\d+) (.+) \\(\\d+ bytes, priority -?\\d+\\)") to { g ->
            tr("Preparing ${g[1]} of ${g[2]}: ${g[3]}", "Preparando ${g[1]} de ${g[2]}: ${g[3]}")
        },
        Regex("Steamless: (.+) -> unpacked") to { g -> tr("${g[1]}: prepared", "${g[1]}: preparado") },
        Regex("Steamless: (.+) -> no Steam DRM detected") to { g -> tr("${g[1]}: no changes needed", "${g[1]}: nenhum ajuste necessário") },
        Regex("Steamless: (.+) -> failed \\(exit (.+)\\)") to { g ->
            tr("${g[1]}: couldn't be prepared (code ${g[2]})", "${g[1]}: não foi possível preparar (código ${g[2]})")
        },
        Regex("Steamless: requested exe not found: (.+)") to { g -> tr("File not found: ${g[1]}", "Arquivo não encontrado: ${g[1]}") },
        Regex("Steamless: no suitable \\.exe found in .*") to { _ -> tr("Nothing to prepare in this game", "Nada para preparar neste jogo") },
        // Compatibility
        Regex("Goldberg applied in (.+): backups=.*") to { g -> tr("Compatibility applied in ${g[1]}", "Compatibilidade aplicada em ${g[1]}") },
        Regex("Goldberg applied to \\d+ dir\\(s\\)") to { _ -> tr("Compatibility applied", "Compatibilidade aplicada") },
        Regex("Goldberg: no steam_api files found in .*") to { _ -> nothingExtra() },
        Regex("Goldberg: replacement not found for .+ in (.+)") to { g ->
            tr("Compatibility: a file is missing for ${g[1]}", "Compatibilidade: falta um arquivo para ${g[1]}")
        },
        Regex("Goldberg failed in (.+?): .*") to { g -> tr("Compatibility failed in ${g[1]}", "A compatibilidade falhou em ${g[1]}") },
    )

    /** The game works as it is: there was nothing for the compatibility step to change. */
    fun nothingExtra(): String =
        tr("No extra changes are needed for this game.", "Nenhum ajuste extra é necessário para este jogo.")

    /** Order matters: longer names first. */
    private val TERMS: List<Pair<Regex, String>> = listOf(
        "[\\w./-]*/opt/accela/\\S+" to "engine",
        "\\bDepotDownloader(?:Mod)?\\b" to "downloader",
        "\\bInitializeSteam\\b" to "connection",
        "\\bSteamKit2?\\b" to "network library",
        "\\bprotobuf\\b|\\bZstdSharp\\b" to "network library",
        "(?:lib)?steam_api[\\w*]*(?:\\.(?:dll|so))?(?:\\.valve)?" to "game file",
        "[\\w*-]*(?:\\.\\w+)?\\.valve\\b" to "original file",
        "\\bsteam_(?:appid|interfaces|settings)(?:\\.txt)?" to "game data",
        "(?:\\.accela/)?\\bmeta\\.json\\b" to "game data",
        "\\bSteamless(?:\\.\\w+)*" to "preparation",
        "\\bSteamStub\\b" to "preparation",
        "\\bGoldberg\\b" to "compatibility",
        "\\bdepot\\(s\\)|\\bdepots?\\b|\\bdepot(?=_)" to "content",
        "\\b(?:lib)?proot(?:\\.so)?\\b|\\brootfs\\b|\\bchroot\\b" to "engine",
        "\\bdotnet\\b|\\bMicrosoft\\.NETCore\\.App\\b|(?<!\\w)\\.NET\\b" to "engine",
        "\\bSteam PICS\\b|\\bPICS\\b" to "game info",
        "\\bSteam(?:3\\w*|Client|User|Apps|Content|Directory|works)\\b" to "server",
        "(?<=\\b(?:to|from|into|with|by|on) )Steam(?![\\w/])" to "the server",
        "(?<![\\w/])Steam(?![\\w/])" to "server",
    ).map { (pattern, word) -> Regex(pattern, RegexOption.IGNORE_CASE) to word }
}
