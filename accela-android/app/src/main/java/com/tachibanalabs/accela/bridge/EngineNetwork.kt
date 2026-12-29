package com.tachibanalabs.accela.bridge

import android.content.Context
import java.io.File

/** Everything the engine needs to know about the current network, set up right before a launch. */
internal object EngineNetwork {
    /** [connects] is false for the commands that only read files. Blocks: call it off the main thread. */
    fun prepare(context: Context, engineDir: File, environment: MutableMap<String, String>, connects: Boolean = true) {
        EngineDns.refresh(context, engineDir)
        EngineNames.ensure(context, engineDir)
        if (connects) environment.putAll(EngineProxy.environment())
    }
}
