package com.tachibanalabs.accela.data.runner

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import com.tachibanalabs.accela.data.GameItem
import com.tachibanalabs.accela.data.GameNativeLaunchResult
import com.tachibanalabs.accela.data.GameNativeLauncher
import com.tachibanalabs.accela.util.startOnMainDisplay

/**
 * An app that can run a downloaded game. None is ever required, and ACCELA never writes to one.
 *
 * Opening with a report's configuration is not here: only GameNative takes one
 * ([RunnerKind.canApplyConfig]), and that goes through [GameNativeLauncher.offerConfig].
 */
interface GameRunner {
    val info: InstalledRunner

    fun readiness(game: RunnerGame): RunnerReadiness

    /** Opens [game] here, or just the app when it cannot be asked for that game. */
    fun open(game: RunnerGame): RunnerOpenResult

    fun openApp(): Boolean

    /** Keeps the ID this runner gave to [game], out of what was [copied] there. False when that is not one. */
    fun learn(game: RunnerGame, copied: String?): Boolean = false
}

/** The runners of this device. Everything here blocks. */
interface GameRunners {
    /** Looks again every time: apps come and go while ACCELA is open. */
    fun installed(): List<GameRunner>

    fun openFolder(game: RunnerGame): Boolean
}

/** Starts what a runner was asked for. */
interface RunnerStarter {
    fun start(intent: RunnerIntent): Boolean
    fun openApp(packageName: String): Boolean
}

/** GameNative, through the launcher that already knows how it registers games. */
class GameNativeRunner(override val info: InstalledRunner, private val launcher: GameNativeLauncher) : GameRunner {
    override fun readiness(game: RunnerGame): RunnerReadiness =
        if (launcher.registrationFor(game.item()) != null) RunnerReadiness.READY else RunnerReadiness.NEEDS_ADDING

    override fun open(game: RunnerGame): RunnerOpenResult = when (launcher.launch(game.item())) {
        is GameNativeLaunchResult.OpenedGame -> RunnerOpenResult.OPENED_GAME
        is GameNativeLaunchResult.OpenedApp -> RunnerOpenResult.OPENED_APP
        is GameNativeLaunchResult.Failed, GameNativeLaunchResult.NotInstalled -> RunnerOpenResult.FAILED
    }

    override fun openApp(): Boolean = launcher.launch()
}

/**
 * GameHub and DroidDeck: a documented intent when there is one, otherwise only the app.
 *
 * GameHub is asked by the ID it gave to the game ([RunnerGameIds]), so until the user brings that ID
 * only the app opens.
 *
 * DroidDeck is asked for the game's own program, which starts the custom game its folder was added
 * as. Its AppID would open the copy in DroidDeck's Steam library instead of the downloaded files.
 */
class IntentRunner(
    override val info: InstalledRunner,
    private val apps: InstalledApps,
    private val starter: RunnerStarter,
    private val ids: RunnerGameIds,
    private val program: (RunnerGame) -> String? = { game -> GamePrograms.find(game.path)?.let(GamePrograms::documentLink) },
) : GameRunner {
    override fun readiness(game: RunnerGame): RunnerReadiness {
        val asks = intents(info, game).isNotEmpty()
        return when {
            info.needsGameId -> if (asks) RunnerReadiness.READY else RunnerReadiness.NEEDS_ADDING
            asks -> RunnerReadiness.IF_IN_LIBRARY
            else -> RunnerReadiness.APP_ONLY
        }
    }

    override fun learn(game: RunnerGame, copied: String?): Boolean {
        val id = RunnerGameIds.parse(info.build, copied)?.takeIf { info.needsGameId } ?: return false
        ids.save(info, game, id)
        return true
    }

    override fun open(game: RunnerGame): RunnerOpenResult {
        // The package may have changed hands since the list was drawn: a borrowed name can be PUBG by now.
        val now = RunnerDetector.identify(info.packageName, apps)?.takeIf { it.build == info.build } ?: return RunnerOpenResult.FAILED
        val asked = intents(now, game).any(starter::start)
        return when {
            asked -> RunnerOpenResult.OPENED_GAME
            starter.openApp(info.packageName) -> RunnerOpenResult.OPENED_APP
            else -> RunnerOpenResult.FAILED
        }
    }

    override fun openApp(): Boolean =
        RunnerDetector.identify(info.packageName, apps)?.build == info.build && starter.openApp(info.packageName)

    private fun intents(runner: InstalledRunner, game: RunnerGame): List<RunnerIntent> =
        if (runner.kind == RunnerKind.DROIDDECK) {
            listOfNotNull(program(game)?.let { RunnerIntents.droidDeckProgram(runner, it) })
        } else {
            ids.of(runner, game)?.let { RunnerIntents.of(runner, it) }.orEmpty()
        }
}

class AndroidGameRunners(context: Context, private val gameNative: GameNativeLauncher) : GameRunners {
    private val apps = AndroidInstalledApps(context)
    private val starter = AndroidRunnerStarter(context)
    private val ids = SavedRunnerGameIds(context)

    override fun installed(): List<GameRunner> = RunnerDetector.detect(apps).map { info ->
        if (info.kind == RunnerKind.GAMENATIVE) GameNativeRunner(info, gameNative) else IntentRunner(info, apps, starter, ids)
    }

    override fun openFolder(game: RunnerGame): Boolean = gameNative.openFolder(game.item())
}

private fun RunnerGame.item() = GameItem(path = path, name = name, appId = steamAppId?.toString())

class AndroidInstalledApps(context: Context) : InstalledApps {
    private val pm: PackageManager = context.applicationContext.packageManager

    override fun label(packageName: String): String? = runCatching {
        pm.getApplicationInfo(packageName, 0).takeIf { it.enabled }?.loadLabel(pm)?.toString()
    }.getOrNull()

    override fun hasActivity(packageName: String, activity: String): Boolean = activity(packageName, activity) != null

    override fun canStart(packageName: String, activity: String): Boolean = activity(packageName, activity)?.isOpen() == true

    // The action alone is asked for, without the default category that only implicit starts need.
    override fun answers(packageName: String, activity: String, action: String): Boolean =
        resolve(Intent(action).setPackage(packageName), 0).any { it.name == activity && it.isOpen() }

    private fun activity(packageName: String, name: String): ActivityInfo? =
        runCatching { pm.getActivityInfo(ComponentName(packageName, name), 0) }.getOrNull()

    private fun resolve(intent: Intent, flags: Int): List<ActivityInfo> =
        runCatching { pm.queryIntentActivities(intent, flags).mapNotNull { it.activityInfo } }.getOrDefault(emptyList())

    private fun ActivityInfo.isOpen(): Boolean = exported && permission == null
}

private class AndroidRunnerStarter(context: Context) : RunnerStarter {
    private val app: Context = context.applicationContext

    override fun start(intent: RunnerIntent): Boolean {
        val android = Intent(intent.action).setPackage(intent.packageName)
        intent.activity?.let { android.setClassName(intent.packageName, it) }
        intent.data?.let { android.data = Uri.parse(it) }
        intent.extras.forEach { (key, value) ->
            if (value is Boolean) android.putExtra(key, value) else android.putExtra(key, value.toString())
        }
        return app.startOnMainDisplay(android)
    }

    override fun openApp(packageName: String): Boolean =
        runCatching { app.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()?.let(app::startOnMainDisplay) == true
}
