package com.tachibanalabs.accela.data.runner

/** One installed app, as detection sees it. */
class FakeApp(
    val label: String,
    /** Activities other apps may start. */
    val open: Set<String> = emptySet(),
    /** Activities that exist but are private to the app. */
    val closed: Set<String> = emptySet(),
    /** Activity → actions it declares. */
    val actions: Map<String, Set<String>> = emptyMap(),
    val links: Set<String> = emptySet(),
)

class FakeApps(vararg apps: Pair<String, FakeApp>) : InstalledApps {
    val installed = apps.toMap().toMutableMap()

    override fun label(packageName: String) = installed[packageName]?.label
    override fun hasActivity(packageName: String, activity: String) = installed[packageName]?.let { activity in it.open || activity in it.closed } == true
    override fun canStart(packageName: String, activity: String) = installed[packageName]?.let { activity in it.open } == true
    override fun answers(packageName: String, activity: String, action: String) =
        canStart(packageName, activity) && installed[packageName]?.actions?.get(activity)?.contains(action) == true
    override fun opensLink(packageName: String, uri: String) = installed[packageName]?.links?.any(uri::startsWith) == true
}

const val DECK = RunnerDetector.DROIDDECK_FRONT_END
const val DETAIL = RunnerDetector.GAMEHUB_GAME_DETAIL
const val LINK = RunnerDetector.GAMEHUB_DEEP_LINK

fun droidDeckApp(label: String = "DroidDeck") = FakeApp(label, open = setOf(DECK), links = setOf("droiddeck://game/"))
fun liteApp(label: String = "GameHub Lite") = FakeApp(label, open = setOf(DETAIL), actions = mapOf(DETAIL to setOf("gamehub.lite.LAUNCH_GAME")))
fun bannerApp(packageName: String, label: String = "BannerHub") =
    FakeApp(label, open = setOf(LINK), actions = mapOf(LINK to setOf("$packageName.LAUNCH_GAME")))

/** The store app: the link activity is open to everyone, but says nothing about starting games. */
fun stockGameHub(label: String = "GameHub") = FakeApp(label, open = setOf(LINK), closed = setOf(DETAIL))
