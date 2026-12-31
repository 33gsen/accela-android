package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.DepotList
import com.tachibanalabs.accela.data.SteamAppInfo
import com.tachibanalabs.accela.data.SteamInfoBatch
import com.tachibanalabs.accela.data.SteamInfoException
import com.tachibanalabs.accela.ui.i18n.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File

/**
 * Contract between the UI and the embedded engine (DESIGN_SPEC §16.3).
 *
 * ── Integration point ────────────────────────────────────────────────────────────────────────
 * The real bridge (lead/engine-port) implements [EngineBridge] and is injected into
 * [AppController]; no UI file talks to the proot/dotnet CLI directly. Until it lands,
 * [FakeEngineBridge] drives the whole Home/Palco experience with realistic phases, progress and
 * ACCELA-style log lines (and even deterministic failures for QA: file names containing
 * "falha"/"erro" fail at ~35% of the download).
 *
 * Real implementation notes:
 *  - `run` should emit [EngineEvent.Phase] on each pipeline step, [EngineEvent.Progress] from
 *    DepotDownloader's stdout, [EngineEvent.Log] for every parsed log line, then [EngineEvent.Done]
 *    or [EngineEvent.Failed]. Cancellation = cancel the collecting coroutine (kill the process).
 *  - `capabilities.pauseResume` stays false until the engine supports real pause/resume; the UI
 *    hides the Pausar button while it is false (DESIGN_SPEC §10.1.3/§16.3).
 *  - `probe()` reports rootfs/dotnet/proot/Steamless/Goldberg health for Status/Diagnóstico.
 */
data class EngineCapabilities(
    val pauseResume: Boolean = false,
    val realEngine: Boolean = false,
)

sealed interface EngineEvent {
    data class Phase(
        val phase: JobPhase,
        val progress: Float?,
        val detail: String,
    ) : EngineEvent

    /** Real facts read from the zip (replaces whatever the queue guessed from the file name). */
    data class Details(
        val name: String?,
        val appId: String?,
        val totalBytes: Long,
        val depotsTotal: Int,
    ) : EngineEvent

    /** Where the game goes, once that is certain and before anything is written there. */
    data class Destination(
        val path: String,
        /** The folder is this job's: it is removed again if the job doesn't end well. */
        val isNew: Boolean,
    ) : EngineEvent

    data class Progress(
        val bytesDone: Long,
        val bytesTotal: Long,
        val speedBps: Long,
        val detail: String? = null,
        val depotsDone: Int? = null,
        val depotsTotal: Int? = null,
    ) : EngineEvent

    data class Log(
        val module: String,
        val level: LogLevel,
        val message: String,
    ) : EngineEvent

    data class Done(
        val destination: String,
        val goldbergApplied: Boolean,
        val steamlessApplied: Boolean,
        val finalBytes: Long,
        val elapsedMs: Long,
        val buildId: String? = null,
        /** Size of the whole installed game (an update only downloads part of it). */
        val gameBytes: Long = finalBytes,
    ) : EngineEvent

    data class Failed(
        val title: String,
        val message: String,
        val code: String,
        val elapsedMs: Long = 0L,
    ) : EngineEvent
}

interface EngineBridge {
    val capabilities: EngineCapabilities

    /** [steamInfo] tells which system each part of the package is for, when its name doesn't. */
    fun run(
        job: QueueJob,
        settings: AppSettings,
        nextJobName: String? = null,
        steamInfo: suspend (appId: String) -> SteamAppInfo? = { null },
    ): Flow<EngineEvent>

    suspend fun cancel(jobId: String) {}

    suspend fun probe(): EngineInfo

    /**
     * Public Steam info (build, dates, depot sizes) for [appIds] in one anonymous lookup. Uses no
     * Hubcap quota. Throws [SteamInfoException] when Steam or the engine is unavailable.
     */
    suspend fun appInfo(appIds: List<String>): SteamInfoBatch =
        throw SteamInfoException("E_UNSUPPORTED", "This engine has no Steam lookup")

    /** Depots, manifests and build inside a Hubcap zip; null when the engine cannot read it. */
    suspend fun listZip(zip: File): DepotList? = null
}

/**
 * Deterministic demo engine: same phase order, realistic ACCELA log lines, 0→100% progress with
 * jittered ~18 MB/s speed and real byte counters. Takes ~42 s for a 4.8 GB job so the processing
 * screen can be inspected/photographed mid-flight (42% at ~17 s).
 */
class FakeEngineBridge(private val timeScale: Float = 1f) : EngineBridge {

    override val capabilities: EngineCapabilities = EngineCapabilities(pauseResume = false, realEngine = false)

    override suspend fun probe(): EngineInfo = EngineInfo(
        label = tr("Waiting for the engine", "Aguardando o motor"),
        tone = com.tachibanalabs.accela.ui.theme.StatusTone.WARNING,
        lines = listOf(
            tr("The engine is not part of this build.", "O motor não faz parte deste build."),
        ),
        available = false,
    )

    override fun run(
        job: QueueJob,
        settings: AppSettings,
        nextJobName: String?,
        steamInfo: suspend (appId: String) -> SteamAppInfo?,
    ): Flow<EngineEvent> = flow {
        val startedAt = System.currentTimeMillis()
        fun ms(base: Long): Long = (base / timeScale).toLong().coerceAtLeast(1L)
        val totalBytes = if (job.bytesTotal > 0L) job.bytesTotal else job.totalBytes
        val fail = job.fileName.contains("falha", ignoreCase = true) || job.fileName.contains("erro", ignoreCase = true)
        val hasSteamApi = job.appId == "4131730" || (job.appId != null && job.appId != "1002300" && job.appId != "1292040")
        val display = job.displayName

        // ----- 1) Lendo zip / LUA / manifests -----
        emit(EngineEvent.Log("core.process", LogLevel.INFO, "Iniciando ${job.fileName}"))
        emit(EngineEvent.Phase(JobPhase.LENDO_ZIP, null, tr("Reading the zip…", "Lendo o zip…")))
        delay(ms(380))
        emit(EngineEvent.Log("core.zip", LogLevel.INFO, tr("Zip read · AppID ${job.appId ?: "—"}", "Zip lido · AppID ${job.appId ?: "—"}") + " · ${EngineCopy.contentCount(job.depotsTotal.takeIf { it > 0 } ?: 4)}"))
        delay(ms(720))

        // ----- 2) Baixando depots -----
        val depots = job.depotsTotal.takeIf { it > 0 } ?: 4
        val total = totalBytes.coerceAtLeast(4_800_000_000L)
        val downloadDuration = ms(if (fail) 16_000L else 36_000L)
        val steps = 60
        emit(EngineEvent.Phase(JobPhase.BAIXANDO, 0f, EngineCopy.contentProgress(1, depots)))
        emit(EngineEvent.Log("core.depot", LogLevel.INFO, tr("Checking content 1002301", "Verificando conteúdo 1002301")))

        var lastLogAt = 0f
        val logSchedule = linkedMapOf(
            0.10f to Triple("core.depot", LogLevel.OK, tr("Downloading content 1 of $depots", "Baixando conteúdo 1 de $depots")),
            0.20f to Triple("core.depot", LogLevel.INFO, nextJobName?.let { tr("$it is waiting in the queue", "$it aguardando na fila") } ?: tr("Checking content 1002302", "Verificando conteúdo 1002302")),
            0.34f to Triple("core.depot", LogLevel.INFO, tr("Checking content 1002302", "Verificando conteúdo 1002302")),
            0.46f to Triple("core.depot", LogLevel.INFO, tr("Checking content 1002303", "Verificando conteúdo 1002303")),
            0.62f to Triple("core.depot", LogLevel.OK, tr("2.9 GB at 18.1 MB/s", "2,9 GB a 18,1 MB/s")),
            0.74f to Triple("core.depot", LogLevel.INFO, tr("Checking content 1002304", "Verificando conteúdo 1002304")),
            0.86f to Triple("core.depot", LogLevel.INFO, tr("Checking files…", "Verificando arquivos…")),
            0.95f to Triple("core.depot", LogLevel.OK, tr("Download complete · 4.8 GB", "Download concluído · 4,8 GB")),
        )
        for (step in 1..steps) {
            val fraction = step / steps.toFloat()
            if (fail && fraction >= 0.36f) {
                // Simulated network failure (QA hook).
                emit(EngineEvent.Log("core.depot", LogLevel.WARN, tr("The connection failed. Trying again", "A conexão falhou. Tentando de novo")))
                delay(ms(450))
                emit(EngineEvent.Log("core.depot", LogLevel.ERROR, "CONNECTION_TIMEOUT"))
                emit(
                    EngineEvent.Failed(
                        title = tr("Couldn't download the content", "Falha ao baixar o conteúdo"),
                        message = EngineCopy.noConnection(),
                        code = "CONNECTION_TIMEOUT",
                        elapsedMs = System.currentTimeMillis() - startedAt,
                    ),
                )
                return@flow
            }
            val jitter = 1f + ((step * 37 % 11) - 5) / 100f
            val speed = (18_400_000L * jitter).toLong()
            val bytesDone = (total * fraction).toLong()
            val detail = when {
                fraction < 0.92f -> EngineCopy.contentProgress((fraction * depots).toInt() + 1, depots)
                else -> tr("Validating downloaded files…", "Validando arquivos baixados…")
            }
            emit(
                EngineEvent.Progress(
                    bytesDone = bytesDone,
                    bytesTotal = total,
                    speedBps = speed,
                    detail = detail,
                    depotsDone = (fraction * depots).toInt().coerceAtMost(depots),
                    depotsTotal = depots,
                ),
            )
            val due = logSchedule.keys.filter { key -> key > lastLogAt && key <= fraction }
            due.forEach { key ->
                val (module, level, message) = logSchedule.getValue(key)
                emit(EngineEvent.Log(module, level, message))
                lastLogAt = key
            }
            delay(downloadDuration / steps)
        }

        // ----- 3) Steamless -----
        if (settings.runSteamless && hasSteamApi) {
            emit(EngineEvent.Phase(JobPhase.STEAMLESS, null, EngineCopy.phaseDetail(JobPhase.STEAMLESS)))
            emit(EngineEvent.Log("core.steamless", LogLevel.INFO, tr("Preparing the game", "Preparando o jogo")))
            delay(ms(1100))
            emit(EngineEvent.Log("core.steamless", LogLevel.OK, tr("The game is prepared", "Jogo preparado")))
            delay(ms(500))
        } else {
            emit(EngineEvent.Phase(JobPhase.STEAMLESS, 1f, preparationSkipped(settings)))
            emit(
                EngineEvent.Log(
                    "core.steamless",
                    LogLevel.INFO,
                    preparationSkipped(settings),
                ),
            )
            delay(ms(650))
        }

        // ----- 4) Goldberg -----
        if (hasSteamApi) {
            emit(EngineEvent.Phase(JobPhase.GOLDBERG, null, EngineCopy.phaseDetail(JobPhase.GOLDBERG)))
            emit(EngineEvent.Log("core.goldberg", LogLevel.INFO, tr("Applying compatibility", "Aplicando compatibilidade")))
            delay(ms(900))
            emit(EngineEvent.Log("core.goldberg", LogLevel.OK, tr("Compatibility applied", "Compatibilidade aplicada")))
            delay(ms(450))
        } else {
            emit(
                EngineEvent.Phase(
                    JobPhase.GOLDBERG,
                    1f,
                    compatibilitySkipped(),
                ),
            )
            emit(
                EngineEvent.Log(
                    "core.goldberg",
                    LogLevel.INFO,
                    compatibilitySkipped(),
                ),
            )
            delay(ms(650))
        }

        // ----- 5) Finalizando -----
        emit(EngineEvent.Phase(JobPhase.FINALIZANDO, 1f, tr("Saving the game's data…", "Salvando os dados do jogo…")))
        delay(ms(650))
        val dest = "${settings.destination.trimEnd('/')}/$display"
        emit(EngineEvent.Log("core.process", LogLevel.OK, "Pronto para jogar: $display"))
        emit(
            EngineEvent.Done(
                destination = dest,
                goldbergApplied = hasSteamApi,
                steamlessApplied = settings.runSteamless && hasSteamApi,
                finalBytes = total,
                elapsedMs = System.currentTimeMillis() - startedAt,
            ),
        )
    }
}

private fun preparationSkipped(settings: AppSettings): String =
    if (settings.runSteamless) tr("Nothing to prepare in this game", "Nada para preparar neste jogo")
    else tr("Preparation is off in Settings", "A preparação está desligada em Ajustes")

private fun compatibilitySkipped(): String = EngineCopy.nothingExtra()

/**
 * Placeholder for the real embedded-engine bridge. Implement [run]/[probe] with the CLI from
 * `engine/INTEGRATION.md` and swap the instance injected in [AppController] (see `AccelaApp`).
 */
class PendingRealEngineBridge : EngineBridge {
    override val capabilities: EngineCapabilities = EngineCapabilities(pauseResume = false, realEngine = true)

    override fun run(
        job: QueueJob,
        settings: AppSettings,
        nextJobName: String?,
        steamInfo: suspend (appId: String) -> SteamAppInfo?,
    ): Flow<EngineEvent> = flow {
        emit(EngineEvent.Log("core.process", LogLevel.INFO, tr("The engine is not part of this build. ${job.fileName} was not started.", "O motor não faz parte deste build. ${job.fileName} não foi iniciado.")))
        emit(
            EngineEvent.Failed(
                title = tr("Engine unavailable", "Motor indisponível"),
                message = tr("The engine is not part of this build.", "O motor não faz parte deste build."),
                code = "ENGINE_BRIDGE_MISSING",
            ),
        )
    }

    override suspend fun probe(): EngineInfo = EngineInfo()

    @Suppress("unused")
    private fun destinationFor(job: QueueJob, settings: AppSettings): File =
        File(settings.destination, job.displayName)
}
