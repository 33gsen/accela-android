package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.protection.GameProtection
import com.tachibanalabs.accela.data.protection.ProtectionList
import com.tachibanalabs.accela.data.protection.ProtectionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class ProtectionUiState(
    /** The list ACCELA publishes. */
    val listed: Map<String, GameProtection> = emptyMap(),
    /** What Steam said of the games opened since ACCELA started. */
    val asked: Map<String, GameProtection> = emptyMap(),
    /** Downloads waiting for an answer to the warning; the first one is on screen. */
    val warnings: List<ProtectionWarning> = emptyList(),
) {
    /** What keeps [appId]'s PC version from running; null when nothing is known. */
    fun of(appId: String?): GameProtection? {
        val listed = listed[appId]
        return (listed?.plus(asked[appId]) ?: asked[appId])?.takeIf { it.warns }
    }

    fun isAsking(appId: String?): Boolean = warnings.any { it.appId == appId }
}

/** "This game has Denuvo", before the download of [name]. */
data class ProtectionWarning(val appId: String, val name: String, val protection: GameProtection)

/**
 * Nothing for PC is downloaded without passing here: a game with Denuvo or an anti-cheat is only downloaded
 * after the person read what it has and wanted it all the same.
 */
class ProtectionCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<AppUiState>,
    private val repository: ProtectionRepository,
) {
    /** What goes on when the warning of a game is accepted. */
    private val waiting = HashMap<String, () -> Unit>()

    /** Accepted, and not in the queue yet: trying again after an error doesn't ask twice. */
    private val accepted = HashSet<String>()
    private val asking = HashMap<String, Deferred<GameProtection?>>()

    private val protection get() = state.value.protection

    init {
        scope.launch {
            repository.known()?.let(::show)
            repository.newer()?.let(::show)
        }
    }

    private fun show(list: ProtectionList) = update { it.copy(listed = list.games) }

    /** ACCELA was opened again. */
    fun refresh() {
        scope.launch { repository.newer()?.let(::show) }
    }

    /** The game's page is open: Steam is asked now, so that the answer is there when Download is tapped. */
    fun look(appId: String?) {
        steamAppIdOrNull(appId)?.let(::ask)
    }

    /**
     * Runs [go] when [appId] may be downloaded: at once, or after the person accepted the warning. Not at all
     * when the warning is closed; [onWarning] tells when one is shown.
     */
    fun before(appId: String?, name: String, onWarning: () -> Unit = {}, go: () -> Unit) {
        val id = steamAppIdOrNull(appId)
        if (id == null || id in accepted) return go()
        scope.launch {
            // The list may still be on its way from the disk, when ACCELA was opened by the download itself.
            if (protection.listed.isEmpty()) repository.known()?.let(::show)
            val listed = protection.listed[id]
            val known = listed?.plus(protection.asked[id]) ?: withTimeoutOrNull(WAIT_MS) { ask(id).await() }
            if (known?.warns != true) return@launch go()
            waiting[id] = go
            update { st -> if (st.isAsking(id)) st else st.copy(warnings = st.warnings + ProtectionWarning(id, name, known)) }
            onWarning()
        }
    }

    fun accept(appId: String) {
        accepted += appId
        close(appId)?.invoke()
    }

    fun dismiss(appId: String) {
        close(appId)
    }

    /** The game is in the queue: the next time it is downloaded, the warning comes again. */
    fun onQueued(appId: String?) {
        accepted -= appId.orEmpty()
    }

    private fun close(appId: String): (() -> Unit)? {
        update { it.copy(warnings = it.warnings.filterNot { w -> w.appId == appId }) }
        return waiting.remove(appId)
    }

    private fun ask(id: String): Deferred<GameProtection?> {
        // Without an answer, the next one who wants to know asks again.
        asking[id]?.takeIf { !it.isCompleted || id in protection.asked }?.let { return it }
        return scope.async {
            repository.ask(id)?.also { says -> update { it.copy(asked = it.asked + (id to says)) } }
        }.also { asking[id] = it }
    }

    private fun update(change: (ProtectionUiState) -> ProtectionUiState) = state.update { it.copy(protection = change(it.protection)) }

    companion object {
        /** Nobody waits longer for Steam than this. Usually it answered while the page was being read. */
        const val WAIT_MS = 8_000L
    }
}
