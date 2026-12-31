package com.tachibanalabs.accela.ui.ports

import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.ports.PortNeed
import com.tachibanalabs.accela.data.ports.PortVersion
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.PortFailure
import com.tachibanalabs.accela.ui.state.PortKey
import com.tachibanalabs.accela.ui.state.PortStep
import com.tachibanalabs.accela.ui.state.PortsUiState

/** One Android version of a game, as the screens show it. */
data class PortView(
    val appId: String,
    val version: PortVersion,
    /** How many versions the game has. */
    val count: Int = 1,
    /** The page is on the Android side; false = on the PC one. */
    val android: Boolean = true,
    val step: PortStep = PortStep.Get(content = false, app = true),
    val failure: PortFailure? = null,
    /** Everything the step has to download; null while the size of the game is unknown. */
    val bytes: Long? = null,
    /** Folder of the copy it uses, once there is one. */
    val folder: String? = null,
    /** There is a newer app than the installed one. */
    val outdated: Boolean = false,
    val best: Boolean = false,
    val popular: Boolean = false,
) {
    /** The tap on "Download" shows the versions first, also when there is only one. */
    val asks: Boolean get() = step is PortStep.Get
}

/** The Android version [appId]'s page is about; null when the game has none. */
fun AppUiState.portOf(appId: String?, fromSearch: Boolean): PortView? {
    val version = ports.version(appId, library) ?: return null
    return port(appId!!, version).copy(android = ports.onAndroid(appId, fromSearch))
}

/** Every version of [appId], as listed in "Choose a version". */
fun AppUiState.portsOf(appId: String): List<PortView> = ports.game(appId)?.versions.orEmpty().map { port(appId, it) }

fun AppUiState.port(appId: String, version: PortVersion): PortView {
    val versions = ports.game(appId)?.versions.orEmpty()
    val step = ports.step(appId, version, library)
    val key = PortKey(appId, version.repo)
    val game = if (step is PortStep.Get && step.content) ports.gameBytes[appId to version.system] else 0L
    val app = if (step is PortStep.Get && step.app && version.apk.url !in ports.fetched) version.apk.size else 0L
    val several = versions.size > 1
    return PortView(
        appId = appId,
        version = version,
        count = versions.size,
        step = step,
        failure = ports.failures[key],
        bytes = game?.plus(app)?.takeIf { it > 0L },
        folder = PortsUiState.content(appId, version, library)?.path,
        outdated = ports.has(version) && ports.installed[version.packageName]?.outdated == true,
        best = several && ports.best(versions) == version,
        popular = several && version.downloads > 0 && versions.maxOf { it.downloads } == version.downloads,
    )
}

/** Search as it is listed: with "Android" on, only the games that have an Android version. */
fun AppUiState.searchResults(): List<HubcapResult> =
    if (ports.searchAndroid) hubcap.results.filter { it.appId in ports.games } else hubcap.results

/**
 * Android version that opens the copy in [path]: when that is what the copy is for, or when its app is
 * here and no PC game app is, so there is nothing to choose.
 */
fun AppUiState.portFor(path: String?): Pair<String, PortVersion>? {
    val copy = library.installed.firstOrNull { it.path == path } ?: return null
    if (!copy.isForAndroid) {
        if (runners.names?.isEmpty() != true) return null
        return openablePort(copy.appId)?.let { it.appId to it.version }
    }
    val version = ports.game(copy.appId)?.versions.orEmpty().let { all ->
        all.firstOrNull { it.repo == copy.port } ?: all.firstOrNull { it.need == PortNeed.GAME && it.system == copy.system }
    }
    return version?.let { copy.appId!! to it }
}

/** Where the Android version a copy opens with stands. */
enum class AndroidCopy { READY, OUTDATED, WORKING, UNFINISHED }

/** The copies in the Library that open in an Android version, by their folder. */
fun AppUiState.androidCopies(): Map<String, AndroidCopy> = library.installed.mapNotNull { game ->
    val (appId, version) = portFor(game.path) ?: return@mapNotNull null
    val view = port(appId, version)
    game.path to when (view.step) {
        PortStep.Open -> if (view.outdated) AndroidCopy.OUTDATED else AndroidCopy.READY
        is PortStep.Working -> AndroidCopy.WORKING
        else -> AndroidCopy.UNFINISHED
    }
}.toMap()

/** "Choose a version" as the shell draws it; null while it is closed. */
internal fun AppUiState.portSheet(): PortSheetState? {
    val appId = ports.sheet ?: return null
    val game = ports.game(appId) ?: return null
    val current = ports.version(appId, library) ?: return null
    return PortSheetState(appId, game.name, current.repo, portsOf(appId), ports.twoScreens)
}

/** The installed Android version of [appId] that can open right now, for "Open in…". */
internal fun AppUiState.openablePort(appId: String?): PortView? =
    appId?.let(::portsOf)?.firstOrNull { it.step == PortStep.Open }

/** Systems of [appId]'s versions whose size is worth knowing. */
internal fun PortsUiState.systems(appId: String): Set<GameSystem> =
    game(appId)?.versions.orEmpty().filter { it.need == PortNeed.GAME }.mapTo(LinkedHashSet()) { it.system }
