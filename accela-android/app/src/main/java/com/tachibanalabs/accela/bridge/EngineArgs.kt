package com.tachibanalabs.accela.bridge

import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.ui.state.AppSettings
import com.tachibanalabs.accela.ui.state.QueueJob

/**
 * Post-processing arguments for a download or update. Compatibility is always applied to a Windows
 * copy; preparation follows the setting (or is kept on an update that already had it). An Android
 * version reads the game's files as they are published, and says when it needs the prepared ones.
 */
internal fun downloadPostProcessArgs(settings: AppSettings, job: QueueJob): List<String> {
    if (job.system != GameSystem.WINDOWS) return listOf("--no-steamless", "--no-goldberg")
    val prepare = if (job.port != null) job.port.clean else settings.runSteamless
    return listOf(if (prepare || job.update?.keepSteamless == true) "--steamless" else "--no-steamless", "--apply-goldberg")
}
