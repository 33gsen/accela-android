package com.tachibanalabs.accela.ui.settings

/** The pages of Settings, in the order of the list. */
enum class SettingsSectionId {
    ACCOUNT,
    DOWNLOADS,
    LOOK,
    COMPANION,
    SYSTEM,

    /** Opens from the version card under the list, which already does what matters by itself. */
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
     * The rows of the list. Companion only exists where a second display does (Thor); phones never see
     * it. System only exists while it has something to ask.
     */
    fun sections(stageAvailable: Boolean, systemRows: List<SystemRow>): List<SettingsSectionId> =
        SettingsSectionId.entries.filter {
            when (it) {
                SettingsSectionId.COMPANION -> stageAvailable
                SettingsSectionId.SYSTEM -> systemRows.isNotEmpty()
                SettingsSectionId.UPDATES -> false
                else -> true
            }
        }

    /** The open page, or the row before it when it just left the list (its last item was settled). */
    fun shown(selected: SettingsSectionId, sections: List<SettingsSectionId>): SettingsSectionId =
        if (selected == SettingsSectionId.UPDATES || selected in sections) selected else sections.lastOrNull { it < selected } ?: SettingsSectionId.ACCOUNT

    /** Wide layouts (landscape phone, Thor main) use list-detail; on portrait phones a row opens its page. */
    fun twoPane(widthDp: Float, heightDp: Float): Boolean = widthDp > heightDp && widthDp >= 600f
}
