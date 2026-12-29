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

/** What Android still has to allow. Each one leaves the System section as soon as it is settled. */
enum class SystemRow { PERMISSIONS, BATTERY, SETUP }

object SettingsLayout {
    /** [permissionsKnown] is false until the device was read once: nothing is pending on a guess. */
    fun systemRows(permissionsKnown: Boolean, files: Boolean, notifications: Boolean, batteryUnrestricted: Boolean): List<SystemRow> {
        val permissions = permissionsKnown && !(files && notifications)
        return listOfNotNull(
            SystemRow.PERMISSIONS.takeIf { permissions },
            SystemRow.BATTERY.takeIf { !batteryUnrestricted },
            // The guided way through whatever is pending, so it goes last and leaves with the others.
            SystemRow.SETUP.takeIf { permissions || !batteryUnrestricted },
        )
    }

    /**
     * Companion only exists where a second display does (Thor); phones never see it. System only
     * exists while it has something to ask.
     */
    fun sections(stageAvailable: Boolean, systemRows: List<SystemRow>): List<SettingsSectionId> =
        SettingsSectionId.entries.filter {
            when (it) {
                SettingsSectionId.COMPANION -> stageAvailable
                SettingsSectionId.SYSTEM -> systemRows.isNotEmpty()
                else -> true
            }
        }

    /** The open section, or the one before it when it just left the list (its last item was settled). */
    fun shown(selected: SettingsSectionId, sections: List<SettingsSectionId>): SettingsSectionId =
        if (selected in sections) selected else sections.lastOrNull { it < selected } ?: sections.firstOrNull() ?: SettingsSectionId.ACCOUNT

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
