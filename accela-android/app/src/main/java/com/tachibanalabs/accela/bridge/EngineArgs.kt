package com.tachibanalabs.accela.bridge

import com.tachibanalabs.accela.ui.state.AppSettings
import com.tachibanalabs.accela.ui.state.QueueJob

/**
 * Post-processing arguments for a download or update. Compatibility is always applied now;
 * preparation still follows the setting (or is kept on an update that already had it).
 */
internal fun downloadPostProcessArgs(settings: AppSettings, job: QueueJob): List<String> = buildList {
    if (settings.runSteamless || job.update?.keepSteamless == true) add("--steamless") else add("--no-steamless")
    add("--apply-goldberg")
}
