package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.DlcChange
import com.tachibanalabs.accela.data.DlcContent
import com.tachibanalabs.accela.data.SteamAppInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How a DLC is known to people. Null where Steam doesn't say. */
data class DlcFace(val name: String? = null, val imageUrl: String? = null)

data class DlcItem(
    val appId: String,
    /** Without the game's own name in front. */
    val name: String? = null,
    val imageUrl: String? = null,
    val sizeBytes: Long? = null,
)

/** "Which DLC?", before the download of [name]. */
data class DlcQuestion(
    val appId: String,
    val name: String,
    /** The ones with a cover of their own first, then the biggest. */
    val items: List<DlcItem>,
    /** DLC with nothing to download: not worth a choice, but it stays out when all the rest does. */
    val empty: Set<String> = emptySet(),
    /** What was left out the last time it was answered, when that download didn't start. */
    val left: Set<String> = emptySet(),
    /** The game alone; null when Steam leaves a size out. */
    val gameBytes: Long? = null,
    /** Names and covers are still on their way. */
    val loading: Boolean = false,
    /** What the game in the Library already has. Null before a download, when there is no game yet. */
    val installed: Set<String>? = null,
    /** An update of the game comes along with any DLC that is added. */
    val updates: Boolean = false,
) {
    /** What is downloaded without [out]; null when a size is missing. */
    fun bytes(out: Set<String>): Long? = gameBytes?.let { game -> sum(items.filter { it.appId !in out })?.plus(game) }

    /** With [out] left out, what goes into the game in the Library and what leaves it. */
    fun adding(out: Set<String>): List<DlcItem> = items.filter { it.appId !in out && it.appId !in installed.orEmpty() }
    fun removing(out: Set<String>): List<DlcItem> = items.filter { it.appId in out && it.appId in installed.orEmpty() }

    companion object {
        fun sum(items: List<DlcItem>): Long? = items.map { it.sizeBytes ?: return null }.sum()
    }
}

data class DlcUiState(
    /** Downloads waiting for an answer; the first one is on screen. */
    val questions: List<DlcQuestion> = emptyList(),
) {
    fun isAsking(appId: String?): Boolean = questions.any { it.appId == appId }
}

/**
 * A game with DLC asks which of it to bring before it is downloaded. Without an answer from Steam nobody is
 * kept waiting: everything comes, as it does for a game nobody asked about.
 */
class DlcCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<AppUiState>,
    private val content: suspend (appId: String) -> SteamAppInfo?,
    /** Where [face] learns from, best first: the next one is only asked about what still has no name. */
    private val sources: List<suspend (appIds: List<String>) -> Unit>,
    private val face: (appId: String) -> DlcFace,
) {
    private val waiting = HashMap<String, (Set<String>) -> Unit>()
    private val answers = HashMap<String, Set<String>>()
    private val learning = HashMap<String, Job>()
    private val contents = HashMap<String, List<DlcContent>>()

    /** The game's page is open: names and covers are looked up now, to be there when Download is tapped. */
    fun look(appId: String?) {
        val id = steamAppIdOrNull(appId) ?: return
        scope.launch { content(id)?.let { learn(id, it.dlc) } }
    }

    /**
     * Runs [go] with the DLC to leave out: at once when there is none to choose, or after the answer. Not at
     * all when the question is closed; [onAsk] tells when it is shown.
     */
    fun before(appId: String?, name: String, onAsk: () -> Unit = {}, go: (left: Set<String>) -> Unit) {
        val id = steamAppIdOrNull(appId) ?: return go(emptySet())
        scope.launch {
            // On its own: a lookup that has begun doesn't stop, and nobody should wait for it.
            val asked = scope.async { content(id) }
            val info = withTimeoutOrNull(WAIT_MS) { asked.await() }
            if (info == null || info.dlc.all { it.sizeBytes == 0L }) return@launch go(emptySet())
            val job = learn(id, info.dlc)
            withTimeoutOrNull(FACES_MS) { job.join() }
            waiting[id] = go
            contents[id] = info.dlc
            val question = DlcQuestion(
                appId = id,
                name = info.name ?: name,
                items = emptyList(),
                empty = info.dlc.filter { it.sizeBytes == 0L }.map { it.appId }.toSet(),
                left = answers[id].orEmpty(),
                gameBytes = info.sizeWithout(info.dlc.map { it.appId }.toSet())?.diskBytes,
            ).filled(loading = job.isActive)
            update { all -> if (all.any { it.appId == id }) all else all + question }
            onAsk()
        }
    }

    /** Opens the DLC of a game in the Library; [change] runs with what the person wants different. */
    fun manage(game: GameUpdateRow, change: (DlcChange) -> Unit) {
        val id = steamAppIdOrNull(game.game.appId) ?: return
        if (game.dlc.isEmpty() || id in waiting) return
        val (empty, real) = game.dlc.partition { it.sizeBytes == 0L }
        val installed = real.filter { it.installed }.map { it.appId }.toSet()
        contents[id] = game.dlc.map { DlcContent(it.appId, it.sizeBytes) }
        waiting[id] = { left ->
            val all = game.dlc.filter { it.installed }.map { it.appId }
            change(DlcChange(add = real.map { it.appId }.toSet() - left - installed, remove = all.filter { it in left }.toSet()))
        }
        val job = learn(id, contents.getValue(id))
        val question = DlcQuestion(
            appId = id,
            name = game.game.name,
            items = emptyList(),
            empty = empty.map { it.appId }.toSet(),
            left = real.filter { !it.installed }.map { it.appId }.toSet(),
            installed = installed,
            updates = game.version.available?.depots.orEmpty().any { !(it.isNew && it.isDlc) },
        ).filled(loading = job.isActive)
        update { all -> all + question }
    }

    /** [left] stays out, and the download goes on. */
    fun answer(appId: String, left: Set<String>) {
        val question = state.value.dlc.questions.firstOrNull { it.appId == appId }
        if (question?.installed == null) answers[appId] = left
        val none = question != null && question.items.all { it.appId in left }
        close(appId)?.invoke(if (none) left + question.empty else left)
    }

    fun dismiss(appId: String) {
        close(appId)
    }

    /** The game is in the queue: the next download starts with everything again. */
    fun onQueued(appId: String?) {
        answers -= appId.orEmpty()
    }

    private fun close(appId: String): ((Set<String>) -> Unit)? {
        update { all -> all.filterNot { it.appId == appId } }
        return waiting.remove(appId)
    }

    private fun learn(id: String, dlc: List<DlcContent>): Job = learning[id]?.takeIf { it.isActive } ?: scope.launch {
        for (source in sources) {
            val missing = dlc.map { it.appId }.filter { face(it).name == null }
            if (missing.isEmpty()) break
            source(missing)
            refill(id, loading = true)
        }
        refill(id, loading = false)
    }.also { learning[id] = it }

    private fun refill(id: String, loading: Boolean) =
        update { all -> all.map { if (it.appId == id) it.filled(loading) else it } }

    private fun DlcQuestion.filled(loading: Boolean) = copy(
        loading = loading,
        items = contents[appId].orEmpty().filter { it.sizeBytes != 0L }.map { dlc ->
            val known = face(dlc.appId)
            DlcItem(dlc.appId, known.name?.let { withoutGameName(it, name) }, known.imageUrl, dlc.sizeBytes)
        }.sortedBy { it.imageUrl == null },
    )

    private fun update(change: (List<DlcQuestion>) -> List<DlcQuestion>) =
        state.update { it.copy(dlc = it.dlc.copy(questions = change(it.dlc.questions))) }

    companion object {
        /** Nobody waits longer for Steam than this. Usually it answered while the page was being read. */
        const val WAIT_MS = 8_000L

        /** A moment for the names and covers to open with the list, and not one by one after it. */
        const val FACES_MS = 1_500L

        private val MARKS = Regex("[™®©]")

        /** "ELDEN RING Shadow of the Erdtree" -> "Shadow of the Erdtree": the game is already said above. */
        internal fun withoutGameName(name: String, game: String): String {
            val full = name.replace(MARKS, "").trim()
            val prefix = game.replace(MARKS, "").trim()
            if (prefix.isEmpty() || !full.startsWith(prefix, ignoreCase = true)) return full
            val rest = full.drop(prefix.length)
            // "Portal 2 Soundtrack" isn't a DLC called "2 Soundtrack" of "Portal"... nor is "Portals" one.
            if (rest.firstOrNull()?.isLetterOrDigit() == true) return full
            return rest.trimStart(' ', '-', '–', '—', ':', '|', '.', ',', '/').trim().ifEmpty { full }
        }
    }
}
