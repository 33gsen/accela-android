package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.runner.GameRunner
import com.tachibanalabs.accela.data.runner.GameRunners
import com.tachibanalabs.accela.data.runner.InstalledRunner
import com.tachibanalabs.accela.data.runner.RunnerGame
import com.tachibanalabs.accela.data.runner.RunnerOpenResult
import com.tachibanalabs.accela.data.runner.RunnerReadiness
import com.tachibanalabs.accela.data.runner.SteamAppIds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RunnersUiState(
    /** Null until the device was looked at once. */
    val installed: List<InstalledRunner>? = null,
    /** Shown on the main display, wherever the game was tapped. */
    val sheet: RunnerSheetState? = null,
) {
    val names: List<String>? get() = installed?.map { it.name }

    /** The user has to pick one of several runners. */
    val choosing: Boolean get() = sheet != null && sheet.guide == null && sheet.rows.isNotEmpty()
}

/** One installed runner and what opening the game there will do. */
data class RunnerRow(val runner: InstalledRunner, val readiness: RunnerReadiness)

/** "Open in…" for [game]: the list of runners, or [guide] to one of them. No [rows] = none installed. */
data class RunnerSheetState(
    val game: RunnerGame,
    val rows: List<RunnerRow>,
    val guide: RunnerGuide? = null,
)

data class RunnerGuide(
    val row: RunnerRow,
    val failed: Boolean = false,
    /** What was pasted is not the ID this runner gives to games. */
    val badId: Boolean = false,
)

/** The runner was asked for [game]; only it knows whether the game is in its library. */
data class RunnerAsked(val game: RunnerGame, val runner: InstalledRunner)

/**
 * Opening games in the installed runners. With one installed, a tap opens the game in it; with
 * several the user picks every time. An experimental one shows its page first, which says so.
 */
class RunnerCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<AppUiState>,
    private val runners: GameRunners,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _asked = MutableSharedFlow<RunnerAsked>(extraBufferCapacity = 4)
    val asked: SharedFlow<RunnerAsked> = _asked.asSharedFlow()

    private var opening: Job? = null

    /** Apps may have been installed, removed or given this game while ACCELA was away. */
    fun refresh() {
        scope.launch {
            val found = look()
            val game = state.value.runners.sheet?.game ?: return@launch
            val rows = rows(found, game)
            sheet { open -> if (open?.game == game) open.copy(rows = rows, guide = open.guide?.refreshed(rows)) else open }
        }
    }

    /** The main "Open" action of a game. */
    fun open(name: String, path: String?, appId: String?) = act {
        val game = game(name, path, appId)
        val found = look()
        val only = found.singleOrNull()
        val rows = rows(found, game)
        when {
            only == null -> sheet { RunnerSheetState(game, rows) }
            only.info.kind.experimental -> sheet { RunnerSheetState(game, rows, RunnerGuide(rows.single())) }
            else -> launchIn(only, game, rows)
        }
    }

    /** The list, even with a single runner: it is also the way to each runner's instructions. */
    fun choose(name: String, path: String?, appId: String?) = act {
        val game = game(name, path, appId)
        val rows = rows(look(), game)
        sheet { RunnerSheetState(game, rows) }
    }

    /** Opens the game of the sheet in [runner]; an experimental one only from its own page. */
    fun pick(runner: InstalledRunner) = act {
        val open = state.value.runners.sheet ?: return@act
        val found = look()
        val rows = rows(found, open.game)
        val target = found.firstOrNull { it.info.sameAppAs(runner) }
        when {
            // Removed since the list was drawn: the new list says so better than an error.
            target == null -> sheet { RunnerSheetState(open.game, rows) }
            target.info.kind.experimental && open.guide?.row?.runner?.sameAppAs(runner) != true ->
                sheet { RunnerSheetState(open.game, rows, rows.firstOrNull { it.runner.sameAppAs(runner) }?.let(::RunnerGuide)) }
            else -> launchIn(target, open.game, rows)
        }
    }

    fun openApp(runner: InstalledRunner) = act {
        val row = state.value.runners.sheet?.guide?.row ?: return@act
        val opened = withContext(io) { runners.installed().firstOrNull { it.info.sameAppAs(runner) }?.openApp() == true }
        sheet { it?.copy(guide = RunnerGuide(row, failed = !opened)) }
    }

    /** Takes the game's ID the user [copied] in [runner]. From then on the game opens there directly. */
    fun paste(runner: InstalledRunner, copied: String?) = act {
        val open = state.value.runners.sheet ?: return@act
        val found = look()
        val learned = withContext(io) { found.firstOrNull { it.info.sameAppAs(runner) }?.learn(open.game, copied) == true }
        val rows = rows(found, open.game)
        sheet { now ->
            if (now?.game != open.game) now
            else now.copy(rows = rows, guide = rows.firstOrNull { it.runner.sameAppAs(runner) }?.let { RunnerGuide(it, badId = !learned) })
        }
    }

    /** Instructions for one runner of the open sheet. */
    fun guide(runner: InstalledRunner) = sheet { open ->
        open?.rows?.firstOrNull { it.runner.sameAppAs(runner) }?.let { open.copy(guide = RunnerGuide(it)) } ?: open
    }

    /** Instructions after a runner was asked for a game. */
    fun guide(asked: RunnerAsked) = act {
        val rows = rows(look(), asked.game)
        sheet { RunnerSheetState(asked.game, rows, rows.firstOrNull { it.runner.sameAppAs(asked.runner) }?.let(::RunnerGuide)) }
    }

    fun backToList() = sheet { it?.copy(guide = null) }

    fun dismiss() = sheet { null }

    fun openFolder(game: RunnerGame): Boolean = runners.openFolder(game)

    private suspend fun launchIn(runner: GameRunner, game: RunnerGame, rows: List<RunnerRow>) {
        val row = rows.first { it.runner.sameAppAs(runner.info) }
        val result = withContext(io) { runner.open(game) }
        sheet {
            when (result) {
                RunnerOpenResult.OPENED_GAME -> null
                RunnerOpenResult.OPENED_APP -> RunnerSheetState(game, rows, RunnerGuide(row))
                RunnerOpenResult.FAILED -> RunnerSheetState(game, rows, RunnerGuide(row, failed = true))
            }
        }
        if (result == RunnerOpenResult.OPENED_GAME && row.readiness == RunnerReadiness.IF_IN_LIBRARY) _asked.emit(RunnerAsked(game, row.runner))
    }

    /** One attempt at a time: a double tap must not open two apps. */
    private fun act(block: suspend () -> Unit) {
        if (opening?.isActive == true) return
        opening = scope.launch { block() }
    }

    private suspend fun look(): List<GameRunner> {
        val found = withContext(io) { runCatching(runners::installed).getOrDefault(emptyList()) }
        state.update { it.copy(runners = it.runners.copy(installed = found.map { r -> r.info })) }
        return found
    }

    private suspend fun game(name: String, path: String?, appId: String?): RunnerGame = withContext(io) {
        RunnerGame(name, path.orEmpty(), SteamAppIds.of(path.orEmpty(), appId))
    }

    /** The recommended runner first, then the ones that already know the game, the experimental ones last. */
    private suspend fun rows(found: List<GameRunner>, game: RunnerGame): List<RunnerRow> = withContext(io) {
        found.map { RunnerRow(it.info, it.readiness(game)) }
            .sortedWith(compareBy({ !it.runner.kind.recommended }, { it.runner.kind.experimental }, { it.readiness }))
    }

    private fun sheet(change: (RunnerSheetState?) -> RunnerSheetState?) =
        state.update { it.copy(runners = it.runners.copy(sheet = change(it.runners.sheet))) }

    /** Null when its runner is gone, which leads back to the list. */
    private fun RunnerGuide.refreshed(rows: List<RunnerRow>): RunnerGuide? =
        rows.firstOrNull { it.runner.sameAppAs(row.runner) }?.let { copy(row = it) }

    private fun InstalledRunner.sameAppAs(other: InstalledRunner) = packageName == other.packageName && build == other.build
}
