package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.ports.PortGame
import com.tachibanalabs.accela.data.ports.PortHandover
import com.tachibanalabs.accela.data.ports.PortNeed
import com.tachibanalabs.accela.data.ports.PortVersion
import com.tachibanalabs.accela.ui.i18n.Phrase

/** The app of an Android version, as it is on this device. */
data class InstalledPort(
    val signers: Set<String>,
    /** It is still the one ACCELA installed, and that one isn't the published one any more. */
    val outdated: Boolean = false,
)

/** What ACCELA is doing for an Android version. */
data class PortWork(val stage: PortStage, val fraction: Float? = null)

enum class PortStage {
    /** Getting the app. */
    FETCHING,

    /** Getting the game's files ready for it. */
    PREPARING,
}

data class PortFailure(val title: Phrase, val body: Phrase)

/** What the main button does for one Android version. */
sealed interface PortStep {
    /** Something is missing: the game's files ([content]), the app ([app]) or the files made from the game. */
    data class Get(val content: Boolean, val app: Boolean) : PortStep

    data class Working(val work: PortWork) : PortStep

    /** Everything is here and Android has to be asked. */
    data object Install : PortStep

    /** Android refuses to install over an app of the same name signed by someone else. */
    data object Replace : PortStep

    data object Open : PortStep
}

data class PortsUiState(
    val games: Map<String, PortGame> = emptyMap(),
    /** Search shows only games with an Android version, and opens their pages on it. */
    val searchAndroid: Boolean = false,
    /** Pages the person switched by hand (true = Android). */
    val sides: Map<String, Boolean> = emptyMap(),
    /** Version chosen on the sheet, by game. */
    val picked: Map<String, String> = emptyMap(),
    /** Apps of Android versions found on this device, by package. */
    val installed: Map<String, InstalledPort> = emptyMap(),
    /** Verified APKs waiting for the installer, by address. */
    val fetched: Set<String> = emptySet(),
    /** Projects whose files are already in the shared folder they read. */
    val placed: Set<String> = emptySet(),
    val work: Map<PortKey, PortWork> = emptyMap(),
    val failures: Map<PortKey, PortFailure> = emptyMap(),
    /** "Choose a version" of this game. */
    val sheet: String? = null,
    /** Size of each copy the versions use, as far as Steam was asked. */
    val gameBytes: Map<Pair<String, GameSystem>, Long> = emptyMap(),
    /** This device has a second screen. */
    val twoScreens: Boolean = false,
) {
    fun game(appId: String?): PortGame? = appId?.let(games::get)

    /** Which side [appId]'s page is on. Pages opened from Search start where Search is. */
    fun onAndroid(appId: String?, fromSearch: Boolean): Boolean =
        game(appId)?.let { it.onlyAndroid || sides[appId] ?: (fromSearch && searchAndroid) } == true

    fun has(version: PortVersion): Boolean = installed[version.packageName]?.signers?.contains(version.signer) == true

    /** Another build with the same name is installed. */
    fun isBlocked(version: PortVersion): Boolean = installed[version.packageName]?.let { version.signer !in it.signers } == true

    /** The version the page is about: the chosen one, one that is already here, or the first of the list. */
    fun version(appId: String?, library: LibrarySummary): PortVersion? {
        val versions = game(appId)?.versions ?: return null
        val downloadedFor = library.installed.filter { it.appId == appId }.mapNotNull { it.port }
        return versions.firstOrNull { it.repo == picked[appId] }
            ?: versions.firstOrNull { it.repo in downloadedFor }
            ?: versions.firstOrNull { has(it) && content(appId, it, library) != null }
            ?: best(versions)
            ?: versions.first()
    }

    /** The first of the list that needs nothing ACCELA doesn't have, and that is made for this many screens. */
    fun best(versions: List<PortVersion>): PortVersion? =
        versions.filter { it.isComplete }.let { all -> all.firstOrNull { it.twoScreens == twoScreens } ?: all.firstOrNull() }

    fun step(appId: String, version: PortVersion, library: LibrarySummary): PortStep {
        work[PortKey(appId, version.repo)]?.let { return PortStep.Working(it) }
        val has = has(version)
        val copy = content(appId, version, library)
        val served = has && version.repo in placed
        val content = version.need == PortNeed.GAME && copy == null && !served
        val unprepared = !served && copy != null && !isPrepared(version, copy)
        val app = !has && version.apk.url !in fetched
        return when {
            content || unprepared || (app && !isBlocked(version)) -> PortStep.Get(content = content, app = !has)
            isBlocked(version) -> PortStep.Replace
            has -> PortStep.Open
            else -> PortStep.Install
        }
    }

    companion object {
        /** The downloaded copy of the game [version] uses. */
        fun content(appId: String?, version: PortVersion, library: LibrarySummary): InstalledGame? =
            if (version.need != PortNeed.GAME) null
            else library.installed.firstOrNull { it.appId == appId && it.hasMeta && it.system == version.system }

        fun isPrepared(version: PortVersion, copy: InstalledGame): Boolean {
            val how = version.take?.how
            val makesFiles = how == PortHandover.ZIP || how == PortHandover.PLACE
            return !makesFiles || copy.prepared[version.repo] == copy.buildId.orEmpty()
        }
    }
}

/** One Android version of one game: an app may serve several games. */
data class PortKey(val appId: String, val repo: String)
