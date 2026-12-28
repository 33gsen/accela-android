package com.tachibanalabs.accela.data.runner

import com.tachibanalabs.accela.data.GAMENATIVE_PACKAGE

/** What runner detection may ask about the installed apps. */
interface InstalledApps {
    /** The app's own name, or null when the package is not installed. */
    fun label(packageName: String): String?

    fun hasActivity(packageName: String, activity: String): Boolean

    /** The activity exists and another app may start it. */
    fun canStart(packageName: String, activity: String): Boolean

    /** [canStart], and the activity declares [action] in its manifest. */
    fun answers(packageName: String, activity: String, action: String): Boolean

    /** Some activity of the package that ACCELA may start opens [uri]. */
    fun opensLink(packageName: String, uri: String): Boolean
}

/**
 * Tells which runners are installed, and which of their documented entry points this install has.
 *
 * Package names prove nothing: GameHub and DroidDeck variants are published under the names of
 * PUBG, AnTuTu, Ludashi, CrossFire and Genshin Impact, and some of those names are used by both runners.
 * An app counts as a runner because of an activity only that runner has, or because of its own
 * name; when the evidence points both ways it is left out.
 */
object RunnerDetector {
    const val DROIDDECK_PACKAGE = "com.droiddeck.launcher"
    const val GAMEHUB_PACKAGE = "com.xiaoji.egggame"
    const val GAMEHUB_LITE_PACKAGE = "gamehub.lite"
    const val BANNERHUB_PACKAGE = "banner.hub"

    const val DROIDDECK_FRONT_END = "com.droiddeck.launcher.FrontEndActivity"
    const val GAMEHUB_GAME_DETAIL = "com.xj.landscape.launcher.ui.gamedetail.GameDetailActivity"
    const val GAMEHUB_DEEP_LINK = "com.xiaoji.egggame.DeepLinkActivity"

    const val DROIDDECK_LAUNCH = "com.droiddeck.launcher.LAUNCH_GAME"
    const val GAMEHUB_LITE_LAUNCH = "gamehub.lite.LAUNCH_GAME"

    /** BannerHub's action carries the package it was built under. */
    fun bannerHubLaunch(packageName: String): String = "$packageName.LAUNCH_GAME"

    fun droidDeckLink(steamAppId: Int): String = "droiddeck://game/$steamAppId"

    /** Packages BannerHub is published under. */
    private val BANNERHUB_PACKAGES = setOf(
        BANNERHUB_PACKAGE,
        GAMEHUB_LITE_PACKAGE,
        GAMEHUB_PACKAGE,
        "com.tencent.ig",
        "com.antutu.ABenchMark",
        "com.antutu.benchmark.full",
        "com.tencent.tmgp.cf",
        "com.ludashi.aibench",
        "com.miHoYo.GenshinImpact",
    )

    /** Every package a runner is known to use; mirrored in the manifest's `<queries>`. */
    val packages: List<String> = listOf(GAMENATIVE_PACKAGE, DROIDDECK_PACKAGE, GAMEHUB_PACKAGE, GAMEHUB_LITE_PACKAGE, BANNERHUB_PACKAGE)
        .plus(BANNERHUB_PACKAGES)
        .plus("com.ludashi.benchmark")
        .distinct()

    fun detect(apps: InstalledApps): List<InstalledRunner> {
        val found = packages.mapNotNull { identify(it, apps) }.sortedBy { it.kind }
        // Two installs of the same build: the name on the home screen tells them apart.
        return found.map { r ->
            val twin = found.any { it !== r && it.name == r.name }
            if (twin && r.label.isNotBlank() && !r.label.equals(r.name, ignoreCase = true)) r.copy(name = "${r.name} (${r.label})") else r
        }
    }

    /** What is installed under [packageName], or null when it is not a runner (or cannot be told). */
    fun identify(packageName: String, apps: InstalledApps): InstalledRunner? {
        val label = apps.label(packageName) ?: return null
        if (packageName == GAMENATIVE_PACKAGE) return InstalledRunner(RunnerBuild.GAMENATIVE, packageName, label)
        return when (kindOf(packageName, label, apps)) {
            RunnerKind.DROIDDECK -> droidDeck(packageName, label, apps)
            RunnerKind.GAMEHUB -> gameHub(packageName, label, apps)
            else -> null
        }
    }

    private fun kindOf(packageName: String, label: String, apps: InstalledApps): RunnerKind? {
        val deck = apps.hasActivity(packageName, DROIDDECK_FRONT_END)
        val hub = apps.hasActivity(packageName, GAMEHUB_GAME_DETAIL) || apps.hasActivity(packageName, GAMEHUB_DEEP_LINK)
        if (deck || hub) return if (deck && hub) null else if (deck) RunnerKind.DROIDDECK else RunnerKind.GAMEHUB
        val deckName = says(label, "droiddeck")
        val hubName = says(label, "gamehub") || says(label, "bannerhub")
        return if (deckName == hubName) null else if (deckName) RunnerKind.DROIDDECK else RunnerKind.GAMEHUB
    }

    private fun droidDeck(packageName: String, label: String, apps: InstalledApps) = InstalledRunner(
        build = RunnerBuild.DROIDDECK,
        packageName = packageName,
        label = label,
        entries = listOfNotNull(
            RunnerEntry.DROIDDECK_VIEW.takeIf { apps.opensLink(packageName, droidDeckLink(1)) },
            RunnerEntry.DROIDDECK_FRONT_END.takeIf { apps.canStart(packageName, DROIDDECK_FRONT_END) },
        ),
    )

    private fun gameHub(packageName: String, label: String, apps: InstalledApps): InstalledRunner {
        val lite = InstalledRunner(RunnerBuild.GAMEHUB_LITE, packageName, label, listOf(RunnerEntry.GAMEHUB_LITE_DETAIL))
        val banner = InstalledRunner(RunnerBuild.BANNERHUB, packageName, label, listOf(RunnerEntry.BANNERHUB_DEEP_LINK))
        // The launch action in the manifest settles it: the store app declares neither.
        if (apps.answers(packageName, GAMEHUB_GAME_DETAIL, GAMEHUB_LITE_LAUNCH)) return lite
        if (apps.answers(packageName, GAMEHUB_DEEP_LINK, bannerHubLaunch(packageName))) return banner

        val saysBanner = says(label, "bannerhub")
        val deepLink = packageName in BANNERHUB_PACKAGES && apps.canStart(packageName, GAMEHUB_DEEP_LINK)
        return when {
            deepLink && (saysBanner || packageName == BANNERHUB_PACKAGE) -> banner
            // The store app has the same exported activity, for links of its own.
            packageName == GAMEHUB_PACKAGE -> InstalledRunner(if (saysBanner) RunnerBuild.BANNERHUB else RunnerBuild.GAMEHUB, packageName, label)
            packageName == GAMEHUB_LITE_PACKAGE && apps.canStart(packageName, GAMEHUB_GAME_DETAIL) -> lite
            // GameHub Lite shares some of these names, but it is built on the engine with the detail screen.
            deepLink && !apps.hasActivity(packageName, GAMEHUB_GAME_DETAIL) -> banner
            saysBanner || packageName == BANNERHUB_PACKAGE -> banner.copy(entries = emptyList())
            else -> lite.copy(entries = emptyList())
        }
    }

    private fun says(label: String, name: String): Boolean = label.filter { it.isLetter() }.contains(name, ignoreCase = true)
}

/** One Android intent, as data. [extras] holds strings and booleans only. */
data class RunnerIntent(
    val action: String,
    val packageName: String,
    val activity: String? = null,
    val data: String? = null,
    val extras: Map<String, Any> = emptyMap(),
)

/** The documented launch intents of GameHub Lite, BannerHub and DroidDeck. */
object RunnerIntents {
    const val ACTION_VIEW = "android.intent.action.VIEW"

    /** In the order to try them. Every one names its package, so no other app can receive it. */
    fun of(runner: InstalledRunner, steamAppId: Int): List<RunnerIntent> = runner.entries.map { entry ->
        val hub = mapOf("steamAppId" to "$steamAppId", "autoStartGame" to true)
        when (entry) {
            RunnerEntry.GAMEHUB_LITE_DETAIL ->
                RunnerIntent(RunnerDetector.GAMEHUB_LITE_LAUNCH, runner.packageName, RunnerDetector.GAMEHUB_GAME_DETAIL, extras = hub)
            RunnerEntry.BANNERHUB_DEEP_LINK ->
                RunnerIntent(RunnerDetector.bannerHubLaunch(runner.packageName), runner.packageName, RunnerDetector.GAMEHUB_DEEP_LINK, extras = hub)
            RunnerEntry.DROIDDECK_VIEW ->
                RunnerIntent(ACTION_VIEW, runner.packageName, data = RunnerDetector.droidDeckLink(steamAppId))
            RunnerEntry.DROIDDECK_FRONT_END -> RunnerIntent(
                RunnerDetector.DROIDDECK_LAUNCH,
                runner.packageName,
                RunnerDetector.DROIDDECK_FRONT_END,
                extras = mapOf("app_id" to "$steamAppId", "game_source" to "STEAM"),
            )
        }
    }
}
