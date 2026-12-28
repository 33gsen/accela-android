package com.tachibanalabs.accela.util

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.view.Display

/**
 * Opens [intent] on the main display, wherever it was tapped: on the Thor the second screen is a
 * Presentation and no Activity may land there. False when nothing could open it.
 */
internal fun Context.startOnMainDisplay(intent: Intent): Boolean = runCatching {
    val options = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY)
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options.toBundle())
}.isSuccess
