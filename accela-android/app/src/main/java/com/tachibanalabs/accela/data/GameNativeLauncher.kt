package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.util.startOnMainDisplay
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/*
 * GameNative 1.4.1 (`app.gamenative`) — achados da investigação (dumpsys + fonte open-source
 * utkarshdalal/GameNative, tag v1.4.1; sem tocar no aparelho):
 *
 *  - Activities: `.MainActivity` (exported; LAUNCHER via aliases `MainActivityAliasDefault`/
 *    `MainActivityAliasAlt`; também `app.gamenative.LAUNCH_GAME` e VIEW `gamenative://run`).
 *  - Intent de launch externo (`IntentLaunchManager` v1.4.1):
 *      · Action `app.gamenative.LAUNCH_GAME`
 *        extras: `game_source` (GameSource: STEAM, CUSTOM_GAME, GOG, EPIC, AMAZON, EA, UBISOFT),
 *                `app_id` (int), opcionais `exe`, `exec_args`, `container_config`.
 *        O app monta `appId = "<game_source>_<app_id>"` e procura no library/containers.
 *      · Ou `gamenative://run?appid=<id>&gamesource=<SOURCE>[&exe=...&exec_args=...]`.
 *    O launch só funciona para jogos JÁ registrados no GameNative (Steam instalado por ele ou
 *    "custom game" adicionado na biblioteca dele).
 *  - Jogos customizados: ficam em `CustomGames` (raízes escaneadas) ou em pastas adicionadas
 *    manualmente (`PrefManager.customGameManualFolders`). Ao adicionar uma pasta, o GameNative
 *    grava `<pasta>/.gamenative` (`{"appId": N}`) e, se o Frontend Sync estiver configurado,
 *    exporta `<Título>.<ext>` (`.pcgame`/`.steam`, conteúdo = appId; no Thor os arquivos em
 *    na mesma pasta do jogo usam o formato `[app_id] N` / `[game_source] X`, também aceito aqui).
 *    `CustomGameScanner.getOrGenerateGameId()` usa `.gamenative` ou `abs(path.hashCode())`.
 *  - NÃO escrevemos no DataStore protobuf (`PluviaPreferences.preferences_pb`) nem no
 *    `pluvia.db`/preferências do GameNative: auto-registro é arriscado e desnecessário.
 *
 * Estratégia do [AndroidGameNativeLauncher]:
 *  1. Detecta registro do jogo em `.gamenative` e/ou nos arquivos de exportação da pasta destino.
 *  2. Se registrado → dispara `app.gamenative.LAUNCH_GAME` (fallback `gamenative://run`) → jogo
 *     abre direto (`OpenedGame`).
 *  3. Se não registrado → abre o app e devolve instruções + caminho para copiar (`OpenedApp`,
 *     `firstTime = true`), sem prometer integração que não existe. O passo "+ → adicionar jogo
 *     customizado → escolher pasta" é feito uma única vez pelo usuário; depois o item 2 assume.
 *  4. `openFolder` é best-effort via DocumentsUI (`content://com.android.externalstorage.documents`).
 */

const val GAMENATIVE_PACKAGE: String = "app.gamenative"
const val GAMENATIVE_LAUNCH_ACTION: String = "app.gamenative.LAUNCH_GAME"
const val GAMENATIVE_LAUNCH_ACTION_SUFFIX: String = ".LAUNCH_GAME"

/** Fontes (GameSource) aceitas pelo IntentLaunchManager do GameNative. */
val GAMENATIVE_SOURCES: Set<String> = setOf("STEAM", "CUSTOM_GAME", "GOG", "EPIC", "AMAZON", "EA", "UBISOFT")

/** Resultado de [GameNativeLauncher.launch]. */
sealed interface GameNativeLaunchResult {
    /** Jogo registrado no GameNative: intent de launch disparado (abre direto). */
    data class OpenedGame(
        val appId: Int,
        val source: String,
        val instructions: List<String> = emptyList(),
    ) : GameNativeLaunchResult

    /** Jogo ainda não registrado: abrimos o app e devolvemos as instruções (mostrar diálogo + copiar caminho). */
    data class OpenedApp(
        val instructions: List<String>,
        val registration: GameNativeRegistration? = null,
    ) : GameNativeLaunchResult

    /** GameNative não instalado (oferecer copiar caminho / abrir pasta / instalar). */
    data object NotInstalled : GameNativeLaunchResult

    data class Failed(val reason: String) : GameNativeLaunchResult
}

/** Contrato do data layer para abrir o jogo no GameNative (ver achados no topo do arquivo). */
interface GameNativeLauncher {
    /** `true` se `app.gamenative` está instalado. */
    fun isInstalled(): Boolean

    /** Abre o GameNative na tela inicial (sem jogo). */
    fun launch(): Boolean

    /**
     * Abre [game] no GameNative: direto se já registrado (`OpenedGame`), senão abre o app e
     * devolve instruções (`OpenedApp`); `NotInstalled` se o app não estiver instalado.
     */
    fun launch(game: GameItem): GameNativeLaunchResult

    /** `true` se [game] já tem registro detectado (deep link de launch disponível). */
    fun canDeepLink(game: GameItem): Boolean

    /** Registro detectado agora (`.gamenative` / export `.pcgame`/`.steam`), ou `null`. */
    fun registrationFor(game: GameItem): GameNativeRegistration?

    /** Versão instalada (`1.4.2`), ou `null`. */
    fun installedVersion(): String?

    /** O que falta para abrir [game] com uma configuração; `null` = pronto. */
    fun configBlock(game: GameItem): ConfigLaunchBlock?

    /**
     * Abre [game] com [configJson] só nesta execução ([GameNativeConfigLaunch]). Sem fallback para
     * `gamenative://run`: ele não leva a configuração e abriria o jogo sem o que foi pedido.
     */
    fun launchWithConfig(game: GameItem, configJson: String): ConfigLaunchResult

    /** Copia o caminho da pasta do jogo para a área de transferência. */
    fun copyPath(game: GameItem): Boolean

    /** Copia um texto qualquer para a área de transferência. */
    fun copyText(text: String): Boolean

    /** Passos para adicionar o jogo manualmente no GameNative (última linha = caminho da pasta). */
    fun instructions(game: GameItem): List<String>

    /** Abre a pasta do jogo no gerenciador de arquivos (best-effort; pode retornar `false`). */
    fun openFolder(game: GameItem): Boolean
}

/**
 * Detecção pura (sem Android) do registro do jogo no GameNative.
 * Testável em JVM; usado por [GameLibraryScanner] e [AndroidGameNativeLauncher].
 */
object GameNativeRegistrationDetector {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Extensões de exportação do Frontend Sync do GameNative por fonte. */
    private val EXPORT_SOURCES: Map<String, String> = mapOf(
        "pcgame" to "CUSTOM_GAME",
        "steam" to "STEAM",
        "gog" to "GOG",
        "epic" to "EPIC",
        "amazon" to "AMAZON",
        "ea" to "EA",
        "ubisoft" to "UBISOFT",
    )

    private val APP_ID_REGEX = Regex("""(?i)(?:\[?\s*app_?id\s*\]?)\s*[:=\]]?\s*["']?(\d{2,})""")
    private val SOURCE_REGEX = Regex("""(?i)(?:\[?\s*game_?source\s*\]?)\s*[:=\]]?\s*["']?([A-Za-z_]+)""")
    private val ANY_INT_REGEX = Regex("""\b(\d{2,})\b""")

    /** Lê `<jogo>/.gamenative` (JSON `{"appId": N}` ou inteiro legado). */
    fun readDotGamenativeAppId(gameDir: java.io.File): Int? {
        val file = java.io.File(gameDir, ".gamenative")
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull()?.trim().orEmpty()
        if (text.isEmpty()) return null
        text.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        runCatching {
            val obj = json.parseToJsonElement(text) as? JsonObject ?: return@runCatching null
            val raw = obj["appId"] ?: obj["app_id"] ?: obj["appid"]
            val value = (raw as? JsonPrimitive)?.content?.trim()?.toIntOrNull()
            value?.takeIf { it > 0 }
        }.getOrNull()?.let { return it }
        return Regex("""(?i)"?app_?id"?\s*[:=]\s*(\d+)""").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.takeIf { it > 0 }
    }

    /** Nome normalizado para casar pasta ↔ arquivo de exportação (`No, I'm not a Human` == `No Im Not A Human`). */
    fun normalizeName(value: String): String =
        value.lowercase().replace(Regex("[^a-z0-9]"), "")

    /**
     * Lê um arquivo de exportação do GameNative na pasta do jogo (pai da pasta do jogo):
     *  - inteiro simples (`274170`) → fonte inferida pela extensão;
     *  - `[app_id] N` / `[game_source] X` (formato observado no Thor);
     *  - `app_id=N` / JSON `{"appId": N, "game_source": "..."}`.
     */
    fun parseExportFile(file: java.io.File): GameNativeRegistration? {
        val text = runCatching { file.readText() }.getOrNull()?.trim().orEmpty()
        if (text.isEmpty()) return null
        val ext = file.extension.lowercase()
        val extSource = EXPORT_SOURCES[ext] ?: "CUSTOM_GAME"

        // JSON?
        if (text.startsWith("{")) {
            runCatching {
                val obj = json.parseToJsonElement(text) as? JsonObject ?: return@runCatching null
                val id = ((obj["appId"] ?: obj["app_id"] ?: obj["appid"]) as? JsonPrimitive)?.content?.trim()?.toIntOrNull()
                if (id == null || id <= 0) return@runCatching null
                val source = ((obj["game_source"] ?: obj["gameSource"] ?: obj["source"]) as? JsonPrimitive)?.content
                    ?.trim()?.uppercase()?.takeIf { it in GAMENATIVE_SOURCES } ?: extSource
                GameNativeRegistration(appId = id, source = source, evidence = "export:${file.name}")
            }.getOrNull()?.let { return it }
        }

        val explicitId = APP_ID_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: ANY_INT_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val id = explicitId?.takeIf { it > 0 } ?: return null
        val explicitSource = SOURCE_REGEX.find(text)?.groupValues?.getOrNull(1)?.uppercase()
            ?.takeIf { it in GAMENATIVE_SOURCES }
        val source = explicitSource ?: extSource
        return GameNativeRegistration(appId = id, source = source, evidence = "export:${file.name}")
    }

    /** Procura `<pasta>.<ext>` (ou nome normalizado equivalente) no diretório de jogos. */
    fun findExportFile(rootDir: java.io.File?, gameDir: java.io.File): java.io.File? {
        if (rootDir == null || !rootDir.isDirectory) return null
        val folderName = gameDir.name
        for (ext in EXPORT_SOURCES.keys) {
            val exact = java.io.File(rootDir, "$folderName.$ext")
            if (exact.isFile) return exact
        }
        val normalizedFolder = normalizeName(folderName)
        if (normalizedFolder.isEmpty()) return null
        val candidates = runCatching { rootDir.listFiles() }.getOrNull() ?: return null
        for (file in candidates) {
            if (!file.isFile) continue
            val ext = file.extension.lowercase()
            if (ext !in EXPORT_SOURCES) continue
            val base = file.nameWithoutExtension
            if (normalizeName(base) == normalizedFolder) return file
        }
        return null
    }

    /**
     * Detecta o registro do jogo no GameNative. Prefere o arquivo de exportação (tem
     * `game_source` explícito) quando o appId bate com `.gamenative`; `.gamenative` sozinho é
     * tratado como `CUSTOM_GAME`.
     */
    fun detect(gameDir: java.io.File, rootDir: java.io.File? = gameDir.parentFile): GameNativeRegistration? {
        val dotId = readDotGamenativeAppId(gameDir)
        val exportFile = findExportFile(rootDir, gameDir)
        val export = exportFile?.let { parseExportFile(it) }

        if (export != null) {
            if (dotId == null || export.appId == dotId) return export
            // `.gamenative` é específico da pasta; se divergir do export, ele manda.
            return GameNativeRegistration(appId = dotId, source = "CUSTOM_GAME", evidence = ".gamenative")
        }
        if (dotId != null) {
            return GameNativeRegistration(appId = dotId, source = "CUSTOM_GAME", evidence = ".gamenative")
        }
        return null
    }
}

/**
 * Implementação Android do [GameNativeLauncher] (PackageManager, Intents, ClipboardManager).
 * Recebe qualquer `Context` (Activity ou Application); usa `applicationContext` para os intents.
 */
class AndroidGameNativeLauncher(context: Context) : GameNativeLauncher {

    private val appContext: Context = context.applicationContext

    override fun isInstalled(): Boolean =
        runCatching { appContext.packageManager.getLaunchIntentForPackage(GAMENATIVE_PACKAGE) != null }
            .getOrDefault(false) ||
            runCatching { appContext.packageManager.getApplicationInfo(GAMENATIVE_PACKAGE, 0); true }
                .getOrDefault(false)

    override fun launch(): Boolean {
        val intent = runCatching { appContext.packageManager.getLaunchIntentForPackage(GAMENATIVE_PACKAGE) }.getOrNull()
            ?: return false
        return appContext.startOnMainDisplay(intent)
    }

    override fun registrationFor(game: GameItem): GameNativeRegistration? =
        game.gameNative ?: GameNativeRegistrationDetector.detect(java.io.File(game.path))

    override fun canDeepLink(game: GameItem): Boolean = isInstalled() && registrationFor(game) != null

    override fun launch(game: GameItem): GameNativeLaunchResult {
        if (!isInstalled()) return GameNativeLaunchResult.NotInstalled
        val registration = registrationFor(game)
        if (registration != null && tryLaunchRegisteredGame(registration)) {
            return GameNativeLaunchResult.OpenedGame(
                appId = registration.appId,
                source = registration.source,
                instructions = instructions(game),
            )
        }
        val opened = launch()
        return if (opened) {
            GameNativeLaunchResult.OpenedApp(instructions = instructions(game), registration = registration)
        } else {
            GameNativeLaunchResult.Failed(tr("Could not open GameNative. Check that it is installed.", "Não foi possível abrir o GameNative. Verifique se ele está instalado."))
        }
    }

    /**
     * Dispara o launch externo do GameNative 1.4.1:
     * 1) `app.gamenative.LAUNCH_GAME` com `game_source` + `app_id` (preferido);
     * 2) fallback `gamenative://run?appid=...&gamesource=...`.
     */
    private fun tryLaunchRegisteredGame(registration: GameNativeRegistration): Boolean {
        val source = registration.source.uppercase().takeIf { it in GAMENATIVE_SOURCES } ?: "CUSTOM_GAME"
        val launch = Intent(GAMENATIVE_LAUNCH_ACTION)
            .setPackage(GAMENATIVE_PACKAGE)
            .putExtra("game_source", source)
            .putExtra("app_id", registration.appId)
        if (appContext.startOnMainDisplay(launch)) return true

        val runUri = buildGameNativeRunUri(registration.appId, source)
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(runUri))
            .setPackage(GAMENATIVE_PACKAGE)
        return appContext.startOnMainDisplay(view)
    }

    override fun installedVersion(): String? =
        runCatching { appContext.packageManager.getPackageInfo(GAMENATIVE_PACKAGE, 0).versionName }.getOrNull()

    override fun configBlock(game: GameItem): ConfigLaunchBlock? = GameNativeConfigLaunch.block(
        inLibrary = true,
        installed = isInstalled(),
        versionName = installedVersion(),
        registered = registrationFor(game) != null,
    )

    override fun launchWithConfig(game: GameItem, configJson: String): ConfigLaunchResult {
        when (configBlock(game)) {
            ConfigLaunchBlock.NOT_INSTALLED -> return ConfigLaunchResult.NotInstalled
            ConfigLaunchBlock.UNSUPPORTED_VERSION -> return ConfigLaunchResult.UnsupportedVersion
            ConfigLaunchBlock.NOT_REGISTERED, ConfigLaunchBlock.NOT_IN_LIBRARY -> return ConfigLaunchResult.NotRegistered
            null -> Unit
        }
        val registration = registrationFor(game) ?: return ConfigLaunchResult.NotRegistered
        if (GameNativeConfigLaunch.keys(configJson) == null) return ConfigLaunchResult.Failed
        val intent = Intent(GAMENATIVE_LAUNCH_ACTION).setPackage(GAMENATIVE_PACKAGE)
        GameNativeConfigLaunch.extras(registration, configJson).forEach { (key, value) ->
            if (value is Int) intent.putExtra(key, value) else intent.putExtra(key, value as String)
        }
        return if (appContext.startOnMainDisplay(intent)) ConfigLaunchResult.Opened else ConfigLaunchResult.Failed
    }

    override fun copyPath(game: GameItem): Boolean = copyText(game.path)

    override fun copyText(text: String): Boolean = runCatching {
        val manager = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        manager.setPrimaryClip(ClipData.newPlainText("ACCELA", text))
        true
    }.getOrDefault(false)

    override fun instructions(game: GameItem): List<String> = buildList {
        add(tr("1. Open GameNative.", "1. Abra o GameNative."))
        add(
            tr(
                "2. In the Library, tap + (add custom game) and pick the game folder.",
                "2. Na Biblioteca, toque em + (adicionar jogo customizado) e escolha a pasta do jogo.",
            ),
        )
        add(
            tr(
                "3. If GameNative offers import/copy, you can keep the original folder at ${game.path}.",
                "3. Se o GameNative oferecer importar/copiar, você pode manter a pasta original em ${game.path}.",
            ),
        )
        add(
            tr(
                "4. The game shows up in GameNative's Library. Next time, \"Open in GameNative\" here opens it directly.",
                "4. O jogo aparece na Biblioteca do GameNative. Da próxima vez, \"Abrir no GameNative\" aqui abre direto.",
            ),
        )
        add(game.path)
    }

    override fun openFolder(game: GameItem): Boolean {
        val path = game.path.trimEnd('/')
        val relative = when {
            path.startsWith("/sdcard/") -> path.removePrefix("/sdcard/")
            path.startsWith("/storage/emulated/0/") -> path.removePrefix("/storage/emulated/0/")
            path == "/sdcard" || path == "/storage/emulated/0" -> ""
            else -> null
        }
        if (relative != null) {
            val docId = if (relative.isEmpty()) "primary:" else "primary:$relative"
            val uri = Uri.parse("content://com.android.externalstorage.documents/document/" + Uri.encode(docId))
            val attempts = listOf(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "vnd.android.document/directory"),
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "resource/folder"),
            )
            for (intent in attempts) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (runCatching { appContext.startActivity(intent); true }.getOrDefault(false)) return true
            }
        }
        // Último recurso: abrir o seletor de documentos do Android (o usuário navega até a pasta).
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { appContext.startActivity(picker); true }.getOrDefault(false)
    }
}
