package com.tachibanalabs.accela.ui.settings

/**
 * Pure model of the Settings composition (JVM-tested): which sections exist, in which order, and
 * which one the section navigator highlights for a given scroll position.
 */
enum class SettingsSectionId {
    ACCOUNT,
    DOWNLOADS,
    PROCESSING,
    LOOK,
    FEEL,
    LANGUAGE,
    COMPANION,
    SYSTEM,
    UPDATES,
    ABOUT,
}

object SettingsLayout {
    /** Companion only exists where a second display does (Thor); phones never see it. */
    fun sections(stageAvailable: Boolean): List<SettingsSectionId> =
        SettingsSectionId.entries.filter { it != SettingsSectionId.COMPANION || stageAvailable }

    /**
     * Section highlighted by the navigator while scrolling a single column. [firstVisibleIndex] is
     * the lazy list index (index 0 is the hero, sections start at [firstSectionIndex]).
     * At the very bottom the last section wins even if it never reaches the top.
     */
    fun activeFor(
        firstVisibleIndex: Int,
        sections: List<SettingsSectionId>,
        firstSectionIndex: Int,
        atEnd: Boolean,
    ): SettingsSectionId {
        if (sections.isEmpty()) return SettingsSectionId.ACCOUNT
        if (atEnd) return sections.last()
        val i = (firstVisibleIndex - firstSectionIndex).coerceIn(0, sections.lastIndex)
        return sections[i]
    }

    /** Lazy list index of [id] (hero + sticky navigator come first). */
    fun indexOf(id: SettingsSectionId, sections: List<SettingsSectionId>, firstSectionIndex: Int): Int =
        firstSectionIndex + sections.indexOf(id).coerceAtLeast(0)

    /** Wide layouts (landscape phone, Thor main) use list-detail; portrait phones a single column. */
    fun twoPane(widthDp: Float, heightDp: Float): Boolean = widthDp > heightDp && widthDp >= 600f
}
