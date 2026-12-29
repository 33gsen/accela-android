package com.tachibanalabs.accela.bridge

import com.tachibanalabs.accela.ui.i18n.tr
import android.content.Context
import com.tachibanalabs.accela.data.CompatibilityProbe
import com.tachibanalabs.accela.ui.library.GoldbergBridge
import com.tachibanalabs.accela.ui.library.LibraryGameUi
import com.tachibanalabs.accela.ui.library.LibraryOpResult
import com.tachibanalabs.accela.ui.state.EngineCopy
import com.tachibanalabs.accela.ui.state.StorageCopy
import com.tachibanalabs.accela.util.DestinationAccess
import com.tachibanalabs.accela.util.DestinationIssue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Aplicar/remover o Goldberg à mão, pelo motor embutido: o mesmo `accela goldberg --apply|--remove`
 * que todo download roda sozinho. Na Biblioteca é o "Aplicar correção" (jogos de antes disso) e o
 * "Remover correção", que devolve os originais `.valve`.
 */
class EngineGoldbergBridge(
    private val appContext: Context,
    private val assets: EngineAssets = EngineAssets(appContext),
) : GoldbergBridge {

    override suspend fun apply(game: LibraryGameUi): LibraryOpResult = run(game, apply = true)

    override suspend fun remove(game: LibraryGameUi): LibraryOpResult = run(game, apply = false)

    private suspend fun run(game: LibraryGameUi, apply: Boolean): LibraryOpResult = withContext(Dispatchers.IO) {
        // Outlives the screen that asked: a Library opened meanwhile must not start a second one.
        if (!running.add(game.path)) {
            return@withContext LibraryOpResult.Failed(tr("${game.name} is still being changed. Try again in a moment.", "${game.name} ainda está sendo alterado. Tente daqui a pouco."))
        }
        try {
            val dir = File(game.path)
            // The card first: without it the folder is missing too, and that isn't the news.
            DestinationAccess.check(appContext, game.path).issue?.takeIf { it != DestinationIssue.FULL }?.let { issue ->
                val failure = StorageCopy.failure(issue)
                return@withContext LibraryOpResult.Failed("${failure.title}. ${failure.message}")
            }
            if (!dir.isDirectory) {
                return@withContext LibraryOpResult.Failed(tr("Game folder not found: ${game.path}", "Pasta do jogo não encontrada: ${game.path}"))
            }
            if (apply) {
                // Sem steam_api* não há o que aplicar — mensagem honesta em vez de "sucesso" vazio.
                if (!CompatibilityProbe.of(dir).fixable) return@withContext LibraryOpResult.Failed(EngineCopy.nothingExtra())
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
            // The engine also ends well when it found nothing to change.
            val changed = runCatching { JSONObject(doneLine).optBoolean(if (apply) "goldberg_applied" else "goldberg_removed", true) }.getOrDefault(true)
            if (!changed) {
                return@withContext LibraryOpResult.Failed(
                    if (apply) EngineCopy.nothingExtra()
                    else tr("There are no original files to bring back for ${game.name}.", "Não há arquivos originais para devolver em ${game.name}."),
                )
            }
            updateMeta(dir, apply)
            if (apply) {
                LibraryOpResult.Ok(tr("Compatibility applied to ${game.name}. The original files were kept.", "Compatibilidade aplicada em ${game.name}. Os arquivos originais foram guardados."))
            } else {
                LibraryOpResult.Ok(tr("Compatibility removed from ${game.name}. The original files are back.", "Compatibilidade removida de ${game.name}. Os arquivos originais voltaram."))
            }
        } catch (t: Throwable) {
            LibraryOpResult.Failed(EngineCopy.scrub(t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName))
        } finally {
            running.remove(game.path)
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

    private companion object {
        /** Folders being changed right now, in the whole process. */
        val running: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }
}
