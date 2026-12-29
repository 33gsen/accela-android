package com.tachibanalabs.accela.bridge

import android.content.Context
import android.net.Uri
import com.tachibanalabs.accela.data.DepotList
import com.tachibanalabs.accela.data.DepotListParser
import com.tachibanalabs.accela.data.InstallMetaWriter
import com.tachibanalabs.accela.data.InstallRecord
import com.tachibanalabs.accela.data.SteamAppInfoCodec
import com.tachibanalabs.accela.data.SteamInfoBatch
import com.tachibanalabs.accela.data.SteamInfoException
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppSettings
import com.tachibanalabs.accela.ui.state.EngineBridge
import com.tachibanalabs.accela.ui.state.EngineCapabilities
import com.tachibanalabs.accela.ui.state.EngineCopy
import com.tachibanalabs.accela.ui.state.EngineEvent
import com.tachibanalabs.accela.ui.state.EngineInfo
import com.tachibanalabs.accela.ui.state.JobPhase
import com.tachibanalabs.accela.ui.state.LogLevel
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.theme.StatusTone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.time.Instant

/**
 * Bridge real entre a UI (`EngineBridge`) e o motor embutido (ACCELA-lite, proot + .NET 9 ARM64).
 *
 * - Extrai o payload de `assets/engine/engine-payload.tgz` para `filesDir/engine` no primeiro uso.
 * - `probe()`: executa `accela --health` (JSON) e devolve [EngineInfo].
 * - `run()`: executa `accela list <zip>` (se o job não traz os depots) e `accela download ...`,
 *   transmitindo os eventos do motor (`PHASE/PROGRESS/LOG/DONE/FAILED`) como [EngineEvent];
 *   grava `<destino>/.accela/meta.json` para a Biblioteca (atualizações mesclam com o meta atual).
 * - `appInfo()` / `listZip()`: comandos JSON `accela info` (dados públicos da Steam) e `accela list`.
 * - Sem root: `ACCELA_MODE=proot` (default seguro). `cancel()` mata o motor inteiro ([EngineProcesses]).
 */
class RealEngineBridge(
    private val appContext: Context,
    private val assets: EngineAssets = EngineAssets(appContext),
) : EngineBridge {

    override val capabilities: EngineCapabilities =
        EngineCapabilities(pauseResume = false, realEngine = true)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Volatile
    private var currentProcess: Process? = null

    /** Live engine process per job: [cancel] kills exactly that job (never the next queued one). */
    private val processes = java.util.concurrent.ConcurrentHashMap<String, Process>()

    /**
     * One job at a time, cleanup included: the next one may be the same game, and must not start
     * while the cancelled one still holds its files or is removing its folder.
     */
    private val runLock = Mutex()

    private val logsDir: File = File(appContext.filesDir, "logs").apply { mkdirs() }

    // -----------------------------------------------------------------------------------------
    // probe / health
    // -----------------------------------------------------------------------------------------

    override suspend fun probe(): EngineInfo = withContext(Dispatchers.IO) {
        try {
            val eng = assets.ensure()
            val res = runCapture(eng, listOf("--health"), timeoutSeconds = 180)
            if (res.exit != 0 && res.stdout.isBlank()) {
                return@withContext EngineInfo(
                    label = tr("Engine unavailable", "Motor indisponível"),
                    tone = StatusTone.ERROR,
                    lines = listOf(tr("The check stopped with code ${res.exit}", "A verificação parou com código ${res.exit}"), EngineCopy.scrub(res.stderr.take(240).trim())),
                    available = false,
                )
            }
            val root = runCatching { json.parseToJsonElement(res.stdout.trim()) as? JsonObject }.getOrNull()
                ?: return@withContext EngineInfo(
                    label = tr("Engine not responding", "Motor sem resposta"),
                    tone = StatusTone.ERROR,
                    lines = listOf(tr("Couldn't read the engine's answer", "Não consegui ler a resposta do motor"), EngineCopy.scrub((res.stdout + " " + res.stderr).takeLast(240).trim())),
                    available = false,
                )
            val ok = root["ok"]?.let { it as? JsonPrimitive }?.booleanOrNull ?: false
            val lines = EngineCopy.health(root)
                .ifEmpty { listOf(tr("Answered in ${res.elapsedMs} ms", "Respondeu em ${res.elapsedMs} ms")) }
            EngineInfo(
                label = if (ok) tr("Engine ready", "Motor pronto") else tr("Engine has issues", "Motor com problemas"),
                tone = if (ok) StatusTone.SUCCESS else StatusTone.ERROR,
                lines = lines,
                available = ok,
            )
        } catch (t: Throwable) {
            EngineInfo(
                label = tr("Engine unavailable", "Motor indisponível"),
                tone = StatusTone.WARNING,
                lines = listOf(tr("Failure: ", "Falha: ") + EngineCopy.scrub(t.message ?: t.javaClass.simpleName)),
                available = false,
            )
        }
    }

    // -----------------------------------------------------------------------------------------
    // info / list (JSON commands)
    // -----------------------------------------------------------------------------------------

    override suspend fun appInfo(appIds: List<String>): SteamInfoBatch = withContext(Dispatchers.IO) {
        val eng = try {
            assets.ensure()
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            throw SteamInfoException("E_ENGINE_EXTRACT", t.message ?: t.javaClass.simpleName)
        }
        val res = runCapture(eng, listOf("info", "--appids", appIds.joinToString(",")), timeoutSeconds = INFO_TIMEOUT_S)
        if (res.stdout.isBlank()) throw SteamInfoException("E_ENGINE", "accela info: exit ${res.exit}")
        SteamAppInfoCodec.parseBatch(res.stdout)
    }

    override suspend fun listZip(zip: File): DepotList? = withContext(Dispatchers.IO) {
        val res = runCapture(assets.ensure(), listOf("list", zip.absolutePath), timeoutSeconds = 120)
        if (res.exit != 0) null else runCatching { DepotListParser.parse(res.stdout) }.getOrNull()?.takeIf { it.depots.isNotEmpty() }
    }

    // -----------------------------------------------------------------------------------------
    // run job
    // -----------------------------------------------------------------------------------------

    override fun run(job: QueueJob, settings: AppSettings, nextJobName: String?): Flow<EngineEvent> = flow {
        val startedAt = System.currentTimeMillis()
        runLock.lock()
        try {
            if (!assets.isCurrent()) {
                emit(EngineEvent.Phase(JobPhase.LENDO_ZIP, null, tr("Preparing the engine (first run)…", "Preparando o motor (primeiro uso)…")))
            }
            val eng = try {
                assets.ensure()
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                // Extração atômica: nada meio-extraído fica para trás; "Tentar de novo" recomeça limpo.
                emit(
                    EngineEvent.Failed(
                        title = tr("Couldn't prepare the engine", "Não consegui preparar o motor"),
                        message = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName,
                        code = "E_ENGINE_EXTRACT",
                        elapsedMs = System.currentTimeMillis() - startedAt,
                    ),
                )
                return@flow
            }
            val zip = resolveZip(job, settings)
            if (zip == null || !zip.isFile) {
                emit(
                    EngineEvent.Failed(
                        title = tr("Zip not found", "Zip não encontrado"),
                        message = tr("Couldn't find the file ${job.fileName}. Choose the zip again.", "Não achei o arquivo ${job.fileName}. Escolha o zip novamente."),
                        code = "E_ZIP",
                        elapsedMs = System.currentTimeMillis() - startedAt,
                    ),
                )
                return@flow
            }

            var selected = job.selectedDepotIds
            var gameName = job.displayName
            var appId = job.appId
            var availableIds = job.update?.availableDepotIds.orEmpty()

            if (selected.isEmpty()) {
                emit(EngineEvent.Phase(JobPhase.LENDO_ZIP, null, tr("Reading the zip…", "Lendo o zip…")))
                emit(EngineEvent.Log("core.zip", LogLevel.INFO, tr("Reading ${zip.name}…", "Lendo ${zip.name}…")))
                val listRes = runCapture(eng, listOf("list", zip.absolutePath), timeoutSeconds = 120)
                if (listRes.exit != 0) {
                    emit(
                        EngineEvent.Failed(
                            title = tr("Couldn't read the zip", "Não consegui ler o zip"),
                            message = listFailure(listRes)
                                .ifBlank { tr("The engine rejected ${zip.name} (code ${listRes.exit}).", "O motor recusou ${zip.name} (código ${listRes.exit}).") },
                            code = "E_ZIP",
                            elapsedMs = System.currentTimeMillis() - startedAt,
                        ),
                    )
                    return@flow
                }
                val listing = runCatching { DepotListParser.parse(listRes.stdout) }.getOrNull()
                if (listing == null || listing.depots.isEmpty()) {
                    emit(
                        EngineEvent.Failed(
                            title = tr("Zip has no content", "Zip sem conteúdo"),
                            message = tr("Nothing to download was found in ${zip.name}.", "Nada para baixar foi encontrado em ${zip.name}."),
                            code = "E_EMPTY_ZIP",
                            elapsedMs = System.currentTimeMillis() - startedAt,
                        ),
                    )
                    return@flow
                }
                selected = listing.defaultSelection.toList()
                availableIds = listing.depots.map { it.id }
                if (listing.name.isNotBlank()) gameName = listing.name
                if (appId.isNullOrBlank() && listing.appId.isNotBlank()) appId = listing.appId
                emit(
                    EngineEvent.Log(
                        "core.zip",
                        LogLevel.OK,
                        "${listing.name.ifBlank { zip.name }} · ${EngineCopy.contentCount(listing.depots.size)} · " +
                            tr("selected: ", "selecionados: ") + selected.joinToString(", "),
                    ),
                )
                emit(
                    EngineEvent.Details(
                        name = listing.name.takeIf { it.isNotBlank() },
                        appId = appId,
                        totalBytes = listing.totalBytes(selected.toSet()),
                        depotsTotal = selected.size,
                    ),
                )
            }

            val safeName = sanitizeDirName(gameName).ifBlank { "App_${appId ?: "unknown"}" }
            val fallbackDest = "${settings.destination.trimEnd('/')}/$safeName"
            val dest = job.destinationOverride?.takeIf { it.isNotBlank() } ?: fallbackDest
            val eventsFile = File(logsDir, "job-${job.id}.events").apply { runCatching { writeText("") } }
            // A folder created by THIS job is removed again if the job doesn't finish (failure or
            // cancel): otherwise the Library lists a half game and Hubcap would say "In library".
            // Pre-existing folders ("Download again"/updates) are never touched.
            val destDir = File(dest)
            val destExisted = destDir.exists()
            var succeeded = false
            if (job.isUpdate && !destDir.isDirectory) {
                // Only the changed depots are selected: they are not a playable game on their own.
                emit(
                    EngineEvent.Failed(
                        title = tr("The game folder is gone", "A pasta do jogo não existe mais"),
                        message = tr("Download the game again from Search instead of updating it.", "Baixe o jogo de novo pela Busca em vez de atualizar."),
                        code = "E_GAME_MISSING",
                        elapsedMs = System.currentTimeMillis() - startedAt,
                    ),
                )
                return@flow
            }

            val args = ArrayList<String>().apply {
                add("download")
                add("--zip"); add(zip.absolutePath)
                if (!appId.isNullOrBlank()) { add("--appid"); add(appId) }
                add("--depot"); add(selected.joinToString(","))
                add("--dest"); add(dest)
                if (!gameName.isNullOrBlank()) { add("--game-name"); add(gameName) }
                add("--events-file"); add(eventsFile.absolutePath)
                add("--max-downloads"); add(settings.maxDownloads.toString())
                addAll(downloadPostProcessArgs(settings, job))
            }

            emit(
                EngineEvent.Log(
                    "core.process",
                    LogLevel.INFO,
                    if (job.isUpdate) {
                        tr("Starting update", "Iniciando atualização") + " · ${job.updateLabel} · ${EngineCopy.contentCount(selected.size)}"
                    } else {
                        tr("Starting download of ${zip.name}", "Iniciando download de ${zip.name}")
                    },
                ),
            )
            emit(
                EngineEvent.Phase(
                    JobPhase.BAIXANDO,
                    null,
                    tr("Preparing ${EngineCopy.contentCount(selected.size)} in ${dest.substringAfterLast('/')}", "Preparando ${EngineCopy.contentCount(selected.size)} em ${dest.substringAfterLast('/')}"),
                ),
            )

            EngineProcesses.stopLeftovers()
            EngineDns.refresh(appContext, eng)
            val proc = ProcessBuilder(listOf(File(eng, "accela").absolutePath) + args)
                .directory(eng)
                .apply {
                    environment()["ACCELA_APP_FILES_DIR"] = appContext.filesDir.absolutePath
                    environment()["ACCELA_MODE"] = "proot"
                    environment()["ACCELA_ROOT_HELPER"] = ""
                }
                .redirectErrorStream(true)
                .start()
            currentProcess = proc
            processes[job.id] = proc

            var lastProgress: Float? = null
            var preallocCount = 0
            var lastPreallocEmit = 0L
            var downloadStartedAt = 0L
            var lastSpeedBytes = 0L
            var lastSpeedAt = 0L
            var computedSpeed = 0L
            var done = false

            suspend fun emitSubPhase(detail: String, indeterminate: Boolean = true) {
                emit(
                    EngineEvent.Phase(
                        JobPhase.BAIXANDO,
                        if (indeterminate) null else lastProgress,
                        detail,
                    ),
                )
            }

            try {
                proc.inputStream.bufferedReader().use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        when {
                            line.startsWith("PHASE ") -> {
                                val tokens = line.split(Regex("\\s+"))
                                val phase = phaseOf(tokens.getOrNull(1))
                                if (phase != null) {
                                    val rawDetail = tokens.drop(2).joinToString(" ").trim()
                                    val detail = if (phase == JobPhase.BAIXANDO) {
                                        val kv = parseKv(rawDetail)
                                        EngineCopy.contentProgress(kv["index"]?.toIntOrNull(), kv["total"]?.toIntOrNull())
                                    } else {
                                        EngineCopy.phaseDetail(phase)
                                    }
                                    emit(
                                        EngineEvent.Phase(
                                            phase,
                                            if (phase == JobPhase.BAIXANDO && downloadStartedAt == 0L) null else lastProgress,
                                            detail,
                                        ),
                                    )
                                }
                            }
                            line.startsWith("PROGRESS ") -> {
                                val kv = parseKv(line.removePrefix("PROGRESS "))
                                val bytesDone = kv["bytes_done"]?.toLongOrNull() ?: 0L
                                val bytesTotal = kv["bytes_total"]?.toLongOrNull() ?: 0L
                                val engineSpeed = kv["speed"]?.toLongOrNull() ?: 0L
                                val rawDetail = kv["detail"]
                                val depotsDone = kv["depots_done"]?.toIntOrNull()
                                val depotsTotal = kv["depots_total"]?.toIntOrNull()
                                // O primeiro PROGRESS (0 B) e a fase de pré-alocação não são "download":
                                // mantém a UI em estado indeterminado ("Preparando arquivos N…") até o
                                // primeiro byte real chegar.
                                if (bytesDone > 0L && bytesTotal > 0L) {
                                    val now = System.currentTimeMillis()
                                    if (downloadStartedAt == 0L) {
                                        downloadStartedAt = now
                                        lastSpeedBytes = bytesDone
                                        lastSpeedAt = now
                                    }
                                    val dt = now - lastSpeedAt
                                    if (dt >= 250L) {
                                        val inst = ((bytesDone - lastSpeedBytes).coerceAtLeast(0L) * 1000L) / dt
                                        computedSpeed = if (computedSpeed <= 0L) inst else ((computedSpeed * 2 + inst) / 3)
                                        lastSpeedBytes = bytesDone
                                        lastSpeedAt = now
                                    }
                                    val speedOut = if (computedSpeed > 0L) computedSpeed else engineSpeed
                                    lastProgress = (bytesDone.toFloat() / bytesTotal).coerceIn(0f, 1f)
                                    val niceDetail = when {
                                        rawDetail == "download_complete" -> tr("Download complete", "Download completo")
                                        else -> EngineCopy.contentProgress(depotsDone?.plus(1), depotsTotal)
                                    }
                                    emit(
                                        EngineEvent.Progress(
                                            bytesDone = bytesDone,
                                            bytesTotal = bytesTotal,
                                            speedBps = speedOut,
                                            detail = niceDetail,
                                            depotsDone = depotsDone,
                                            depotsTotal = depotsTotal,
                                        ),
                                    )
                                }
                            }
                            line.startsWith("LOG ") -> {
                                // Matched on the engine's own words, shown in the user's.
                                val raw = parseLogLine(line)
                                val msg = raw.message
                                val log = EngineCopy.log(msg)?.let { raw.copy(message = it) }
                                suspend fun emitLog() {
                                    if (log != null) emit(log)
                                }
                                when {
                                    msg.startsWith("Pre-allocating ") -> {
                                        // 5.000+ linhas de pré-alocação no depot grande: agrega em
                                        // subfase "Preparando arquivos N…" e não inunda o console.
                                        preallocCount++
                                        val now = System.currentTimeMillis()
                                        if (preallocCount == 1 || preallocCount % 25 == 0 || now - lastPreallocEmit >= 250L) {
                                            lastPreallocEmit = now
                                            emitSubPhase(tr("Preparing files $preallocCount…", "Preparando arquivos $preallocCount…"))
                                        }
                                    }
                                    msg.contains("Connecting to Steam3") -> {
                                        emitSubPhase(tr("Connecting to the server…", "Conectando ao servidor…")); emitLog()
                                    }
                                    msg.contains("Logging anonymously") -> {
                                        emitSubPhase(tr("Starting the session…", "Iniciando a sessão…")); emitLog()
                                    }
                                    msg.contains("Got AppInfo") || msg.contains("Using app branch") -> {
                                        emitSubPhase(tr("Fetching game data…", "Obtendo dados do jogo…")); emitLog()
                                    }
                                    msg.startsWith("Already have manifest") || msg.startsWith("Manifest ") -> {
                                        emitSubPhase(tr("Reading the file list…", "Lendo a lista de arquivos…")); emitLog()
                                    }
                                    msg.startsWith("Downloading depot") || msg.startsWith("--- Starting download") -> {
                                        if (downloadStartedAt == 0L) emitSubPhase(tr("Preparing files…", "Preparando arquivos…"))
                                        emitLog()
                                    }
                                    else -> emitLog()
                                }
                            }
                            line.startsWith("DONE ") -> {
                                val payload = runCatching {
                                    json.parseToJsonElement(line.removePrefix("DONE ").trim()) as? JsonObject
                                }.getOrNull()
                                if (payload != null) {
                                    val meta = runCatching { writeMeta(dest, payload, job, zip, availableIds) }
                                        .onFailure { emit(EngineEvent.Log("core.process", LogLevel.WARN, tr("Couldn't save the game's data", "Não consegui salvar os dados do jogo") + ": ${EngineCopy.scrub(it.message ?: it.javaClass.simpleName)}")) }
                                        .getOrNull()
                                    val finalBytes = payload.longOf("final_bytes") ?: payload.longOf("total_downloaded_bytes") ?: 0L
                                    val elapsed = payload.longOf("elapsed_ms") ?: (System.currentTimeMillis() - startedAt)
                                    val gold = payload.boolOf("goldberg_applied") ?: false
                                    val steamless = payload.boolOf("steamless_applied") ?: false
                                    val finalDest = payload.stringOf("destination") ?: dest
                                    emit(
                                        EngineEvent.Log(
                                            "core.process",
                                            LogLevel.OK,
                                            listOfNotNull(
                                                tr("Done", "Concluído"),
                                                if (steamless) tr("game prepared", "jogo preparado") else null,
                                                if (gold) tr("compatibility applied", "compatibilidade aplicada") else null,
                                            ).joinToString(" · "),
                                        ),
                                    )
                                    emit(
                                        EngineEvent.Done(
                                            destination = finalDest,
                                            goldbergApplied = gold,
                                            steamlessApplied = steamless,
                                            finalBytes = finalBytes,
                                            elapsedMs = elapsed,
                                            buildId = payload.stringOf("buildid")?.takeIf { it.isNotBlank() } ?: job.update?.toBuild,
                                            gameBytes = meta?.longOf("size")?.takeIf { it > 0L } ?: finalBytes,
                                        ),
                                    )
                                    done = true
                                    succeeded = true
                                }
                            }
                            line.startsWith("FAILED ") -> {
                                val payload = runCatching {
                                    json.parseToJsonElement(line.removePrefix("FAILED ").trim()) as? JsonObject
                                }.getOrNull()
                                val failure = EngineCopy.failure(
                                    code = payload?.stringOf("code"),
                                    title = payload?.stringOf("title"),
                                    message = payload?.stringOf("message") ?: line.takeLast(300),
                                    details = payload?.get("details") as? JsonObject,
                                )
                                emit(
                                    EngineEvent.Failed(
                                        title = failure.title,
                                        message = failure.message,
                                        code = failure.code,
                                        elapsedMs = payload?.longOf("elapsed_ms") ?: (System.currentTimeMillis() - startedAt),
                                    ),
                                )
                                done = true
                            }
                            else -> {
                                val lower = line.lowercase()
                                val level = if ("error" in lower || "failed" in lower || "falha" in lower) LogLevel.WARN else LogLevel.INFO
                                EngineCopy.log(line.take(500))?.let { emit(EngineEvent.Log("core.engine", level, it)) }
                            }
                        }
                    }
                }
                val rc = proc.waitFor()
                if (!done) {
                    emit(
                        EngineEvent.Failed(
                            title = tr("The engine exited without finishing", "O motor encerrou sem concluir"),
                            message = tr("Exit code $rc. Check the console for details.", "Código de saída $rc. Veja o console para detalhes."),
                            code = "E_EXIT",
                            elapsedMs = System.currentTimeMillis() - startedAt,
                        ),
                    )
                }
            } finally {
                if (currentProcess === proc) currentProcess = null
                processes.remove(job.id, proc)
                if (proc.isAlive) EngineProcesses.stop(proc)
                if (!succeeded && !destExisted) removePartialGame(destDir, settings.destination)
            }
        } catch (c: CancellationException) {
            throw c // never emit after cancellation (flow exception transparency)
        } catch (t: Throwable) {
            emit(
                EngineEvent.Failed(
                    title = tr("Failed to start the engine", "Falha ao iniciar o motor"),
                    message = EngineCopy.scrub(t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName),
                    code = "E_START",
                    elapsedMs = System.currentTimeMillis() - startedAt,
                ),
            )
        } finally {
            runLock.unlock()
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun cancel(jobId: String) = withContext(Dispatchers.IO) {
        processes[jobId]?.takeIf { it.isAlive }?.let(EngineProcesses::stop) ?: Unit
    }

    /**
     * Removes a game folder left behind by a job that did not finish — only when it is a direct
     * child of the destination root and has no ACCELA `meta.json` (a complete game always has one).
     * Never follows symlinks.
     */
    private fun removePartialGame(destDir: File, root: String) {
        runCatching {
            if (!destDir.exists()) return
            if (File(destDir, ".accela/meta.json").isFile) return
            if (!PartialGameCleanup.isSafeToRemove(destDir, File(root))) return
            TarGzExtractor.deleteTree(destDir)
        }
    }

    // -----------------------------------------------------------------------------------------
    // helpers
    // -----------------------------------------------------------------------------------------

    private data class CaptureResult(
        val exit: Int,
        val stdout: String,
        val stderr: String,
        val elapsedMs: Long,
    )

    private fun runCapture(engineDir: File, args: List<String>, timeoutSeconds: Long = 120): CaptureResult {
        val t0 = System.currentTimeMillis()
        EngineDns.refresh(appContext, engineDir)
        val proc = ProcessBuilder(listOf(File(engineDir, "accela").absolutePath) + args)
            .directory(engineDir)
            .apply {
                environment()["ACCELA_APP_FILES_DIR"] = appContext.filesDir.absolutePath
                environment()["ACCELA_MODE"] = "proot"
                environment()["ACCELA_ROOT_HELPER"] = ""
            }
            .redirectErrorStream(false)
            .start()
        val out = StringBuilder()
        val err = StringBuilder()
        val tOut = Thread { runCatching { proc.inputStream.bufferedReader().use { r -> r.forEachLine { out.appendLine(it) } } } }
        val tErr = Thread { runCatching { proc.errorStream.bufferedReader().use { r -> r.forEachLine { err.appendLine(it) } } } }
        tOut.start(); tErr.start()
        val finished = proc.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) EngineProcesses.stop(proc)
        tOut.join(2000); tErr.join(2000)
        return CaptureResult(
            exit = if (finished) proc.exitValue() else -9,
            stdout = out.toString(),
            stderr = err.toString(),
            elapsedMs = System.currentTimeMillis() - t0,
        )
    }

    /** `list` answers with `{"ok":false,"error":{code,message}}`; anything else is raw output. */
    private fun listFailure(res: CaptureResult): String {
        val error = runCatching { (json.parseToJsonElement(res.stdout.trim()) as? JsonObject)?.get("error") as? JsonObject }.getOrNull()
        if (error != null) return EngineCopy.failure(error.stringOf("code"), null, error.stringOf("message")).message
        return EngineCopy.scrub(res.stderr.ifBlank { res.stdout }.trim().take(400))
    }

    private fun resolveZip(job: QueueJob, settings: AppSettings): File? {
        val name = job.fileName
        val candidates = ArrayList<File>()
        job.zipPath?.takeIf { it.isNotBlank() }?.let { raw ->
            if (raw.startsWith("content://")) {
                // SAF pick: copy the stream into the app's private zips dir once, then use the file.
                runCatching {
                    val out = File(appContext.filesDir, "zips/$name").apply { parentFile?.mkdirs() }
                    if (!out.isFile || out.length() == 0L) {
                        appContext.contentResolver.openInputStream(Uri.parse(raw))?.use { input ->
                            out.outputStream().use { output -> input.copyTo(output, 1 shl 16) }
                        }
                    }
                    if (out.isFile && out.length() > 0L) candidates.add(out)
                }
            } else {
                candidates.add(File(raw))
            }
        }
        candidates.add(File(settings.destination, name))
        candidates.add(File("/sdcard/Download", name))
        candidates.add(File("/storage/emulated/0/Download", name))
        candidates.add(File(appContext.filesDir, "zips/$name"))
        candidates.add(File(appContext.cacheDir, "zips/$name"))
        candidates.add(File(appContext.filesDir, "hubcap_manifests/$name"))
        job.appId?.takeIf { it.isNotBlank() }?.let { id ->
            candidates.add(File(appContext.filesDir, "hubcap_manifests/accela_fetch_$id.zip"))
            candidates.add(File("/sdcard/Download/accela_fetch_$id.zip"))
            candidates.add(File("/storage/emulated/0/Download/accela_fetch_$id.zip"))
        }
        candidates.firstOrNull { it.isFile }?.let { return it }
        val dirs = listOf(
            File("/sdcard/Download"), File("/storage/emulated/0/Download"), File(settings.destination),
        )
        for (dir in dirs) {
            if (!dir.isDirectory) continue
            val zips = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".zip", ignoreCase = true) }.orEmpty()
            zips.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it }
            job.appId?.takeIf { it.isNotBlank() }?.let { id ->
                zips.firstOrNull { it.name.contains(id) }?.let { return it }
            }
        }
        return null
    }

    private fun parseKv(text: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (token in text.trim().split(Regex("\\s+"))) {
            val i = token.indexOf('=')
            if (i > 0) map[token.substring(0, i)] = token.substring(i + 1)
        }
        return map
    }

    private fun parseLogLine(line: String): EngineEvent.Log {
        val body = line.removePrefix("LOG ").trim()
        val module = Regex("(?:^|\\s)module=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: "core.engine"
        val levelRaw = Regex("(?:^|\\s)level=(\\S+)").find(body)?.groupValues?.getOrNull(1) ?: "INFO"
        val msgIdx = body.indexOf("message=")
        val message = if (msgIdx >= 0) body.substring(msgIdx + "message=".length) else body
        val level = when (levelRaw.uppercase()) {
            "OK" -> LogLevel.OK
            "WARN", "WARNING" -> LogLevel.WARN
            "ERROR" -> LogLevel.ERROR
            "DEBUG" -> LogLevel.DEBUG
            else -> LogLevel.INFO
        }
        return EngineEvent.Log(module, level, message.take(1000))
    }

    private fun phaseOf(raw: String?): JobPhase? = when (raw?.uppercase()) {
        "LENDO_ZIP" -> JobPhase.LENDO_ZIP
        "BAIXANDO" -> JobPhase.BAIXANDO
        "STEAMLESS" -> JobPhase.STEAMLESS
        "GOLDBERG" -> JobPhase.GOLDBERG
        "FINALIZANDO" -> JobPhase.FINALIZANDO
        "CONCLUIDO" -> JobPhase.CONCLUIDO
        else -> null
    }

    private fun writeMeta(dest: String, payload: JsonObject, job: QueueJob, zip: File, availableIds: List<String>): JsonObject =
        InstallMetaWriter.write(
            gameDir = File(dest),
            done = payload,
            record = InstallRecord(
                appId = job.appId,
                name = job.displayName,
                source = job.source.name.lowercase(),
                zipName = zip.name,
                availableDepotIds = availableIds,
                isUpdate = job.isUpdate,
                toBuild = job.update?.toBuild,
            ),
            nowIso = Instant.now().toString(),
        )

    private fun sanitizeDirName(raw: String): String =
        raw.trim().replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim('.', ' ').take(80)

    private fun JsonObject.stringOf(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.longOf(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.boolOf(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private companion object {
        /** `info` may try Steam twice (45 s each) on top of the proot/.NET startup. */
        const val INFO_TIMEOUT_S = 130L
    }
}
