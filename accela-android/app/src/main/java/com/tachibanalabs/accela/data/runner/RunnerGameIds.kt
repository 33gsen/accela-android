package com.tachibanalabs.accela.data.runner

import android.content.Context

/**
 * The number a GameHub build gives to a game added by hand. It is the only way to ask for that game:
 * by AppID it looks in the person's Steam account, never at the downloaded files.
 */
interface RunnerGameIds {
    fun of(runner: InstalledRunner, game: RunnerGame): String?

    fun save(runner: InstalledRunner, game: RunnerGame, id: String)

    companion object {
        /** `local_` and a UUID, shown on the game's page of GameHub Lite. */
        private val LITE = Regex("local_[0-9A-Za-z-]{8,64}")

        /** A positive whole number, from BannerHub's own "Show Game ID". */
        private val BANNER = Regex("[1-9][0-9]{0,8}")

        /** The ID in what was copied there, or null when it is something else. */
        fun parse(build: RunnerBuild, copied: String?): String? {
            val text = copied?.trim().orEmpty()
            return when (build) {
                RunnerBuild.GAMEHUB_LITE -> LITE.find(text)?.value
                RunnerBuild.BANNERHUB -> text.takeIf(BANNER::matches)
                else -> null
            }
        }
    }
}

/** Kept on this device only: another install of the same app numbers its games differently. */
class SavedRunnerGameIds(context: Context) : RunnerGameIds {
    private val prefs by lazy { context.applicationContext.getSharedPreferences("runner_game_ids", Context.MODE_PRIVATE) }

    override fun of(runner: InstalledRunner, game: RunnerGame): String? = prefs.getString(key(runner, game), null)

    override fun save(runner: InstalledRunner, game: RunnerGame, id: String) = prefs.edit().putString(key(runner, game), id).apply()

    private fun key(runner: InstalledRunner, game: RunnerGame) = "${runner.packageName}|${runner.build}|${game.path}"
}
