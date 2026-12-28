package com.tachibanalabs.accela.bridge

import com.tachibanalabs.accela.ui.i18n.tr
import android.content.Context
import com.tachibanalabs.accela.ui.library.GoldbergBridge
import com.tachibanalabs.accela.ui.library.LibraryGameUi
import com.tachibanalabs.accela.ui.library.LibraryOpResult
import com.tachibanalabs.accela.ui.state.EngineCopy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.time.Instant

/**
 * Goldberg manual (Aplicar/Remover) via motor embutido — o mesmo `accela goldberg --apply|--remove`
 * que o pipeline automático usa após o download.
 *
 * O Goldberg automático já roda em `RealEngineBridge.run()` (padrão ON em Ajustes). Este bridge
 * existe para o botão "Aplicar/Remover Goldberg" na Biblioteca (jogos antigos/sem meta, ou para
 * restaurar os originais `.valve`).
 */
class EngineGoldbergBridge(
    private val appContext: Context,
    private val assets: EngineAssets = EngineAssets(appContext),
) : GoldbergBridge {

    override suspend fun apply(game: LibraryGameUi): LibraryOpResult = run(game, apply = true)

    override suspend fun remove(game: LibraryGameUi): LibraryOpResult = run(game, apply = false)

    private suspend fun run(game: LibraryGameUi, apply: Boolean): LibraryOpResult = withContext(Dispatchers.IO) {
        try {
            val dir = File(game.path)
            if (!dir.isDirectory) {
                return@withContext LibraryOpResult.Failed(tr("Game folder not found: ${game.path}", "Pasta do jogo não encontrada: ${game.path}"))
            }
            if (apply) {
                // Sem steam_api* não há o que aplicar — mensagem honesta em vez de "sucesso" vazio.
                val hasSteamApi = dir.walkTopDown().maxDepth(5).any { f ->
                    f.isFile && (f.name.startsWith("steam_api", ignoreCase = true) &&
                        (f.name.endsWith(".dll", true) || f.name.endsWith(".so", true)))
                }
                if (!hasSteamApi) {
                    return@withContext LibraryOpResult.Failed(EngineCopy.nothingExtra())
                }
            }
            val eng = assets.ensure()
            val args = ArrayList<String>().apply {
                add("goldberg")
                add(if (apply) "--apply" else "--remove")
                add("--dir"); add(game.path)
                game.appId?.trim()?.takeIf { it.isNotEmpty() }?.let { add("--appid"); add(it) }
            }
            val proc = ProcessBuilder(listOf(File(eng, "accela").absolutePath) + args)
                .directory(eng)
                .apply {
                    environment()["ACCELA_APP_FILES_DIR"] = appContext.filesDir.absolutePath
                    environment()["ACCELA_MODE"] = "proot"
                    environment()["ACCELA_ROOT_HELPER"] = ""
                }
                .redirectErrorStream(true)
                .start()
            var doneLine: String? = null
            var failedLine: String? = null
            proc.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("DONE ") -> doneLine = line.removePrefix("DONE ").trim()
                        line.startsWith("FAILED ") -> failedLine = line.removePrefix("FAILED ").trim()
                    }
                }
            }
            val rc = proc.waitFor()
            if (failedLine != null) {
                return@withContext LibraryOpResult.Failed(failureMessage(failedLine) ?: couldNot(apply))
            }
            if (rc != 0 || doneLine == null) {
                return@withContext LibraryOpResult.Failed(couldNot(apply) + tr(" (code $rc)", " (código $rc)"))
            }
            updateMeta(dir, apply)
            if (apply) {
                LibraryOpResult.Ok(tr("Compatibility applied to ${game.name}. The original files were kept.", "Compatibilidade aplicada em ${game.name}. Os arquivos originais foram guardados."))
            } else {
                LibraryOpResult.Ok(tr("Compatibility removed from ${game.name}. The original files are back.", "Compatibilidade removida de ${game.name}. Os arquivos originais voltaram."))
            }
        } catch (t: Throwable) {
            LibraryOpResult.Failed(EngineCopy.scrub(t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName))
        }
    }

    private fun couldNot(apply: Boolean): String =
        if (apply) tr("Couldn't apply compatibility", "Não consegui aplicar a compatibilidade")
        else tr("Couldn't remove compatibility", "Não consegui remover a compatibilidade")

    private fun failureMessage(json: String): String? = runCatching {
        val error = JSONObject(json)
        error.optString("message").takeIf { it.isNotBlank() }?.let { EngineCopy.failure(error.optString("code"), null, it).message }
    }.getOrNull()

    private fun updateMeta(dir: File, goldberg: Boolean) {
        runCatching {
            val metaFile = File(dir, ".accela/meta.json")
            if (!metaFile.isFile) return
            val obj = JSONObject(metaFile.readText())
            obj.put("goldberg", goldberg)
            obj.put("updated_at", Instant.now().toString())
            metaFile.writeText(obj.toString(2))
        }
    }
}
