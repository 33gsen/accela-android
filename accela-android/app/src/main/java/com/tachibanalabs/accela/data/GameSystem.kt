package com.tachibanalabs.accela.data

/** The computer a copy of a game was made for. Steam keeps one per system, all under the same AppID. */
enum class GameSystem(
    /** As ACCELA writes it. [of] also takes Steam's names. */
    val id: String,
    val label: String,
) {
    WINDOWS("windows", "Windows"),
    LINUX("linux", "Linux"),
    MAC("mac", "macOS"),
    ;

    /**
     * The Windows copy owns the plain folder name. The others only exist for an Android version, which
     * must not mix its files with those of the PC game.
     */
    val folderSuffix: String get() = if (this == WINDOWS) "" else " ($label)"

    companion object {
        fun of(raw: String?): GameSystem? = when (raw?.trim()?.lowercase()) {
            "windows" -> WINDOWS
            "linux" -> LINUX
            "mac", "macos" -> MAC
            else -> null
        }
    }
}
