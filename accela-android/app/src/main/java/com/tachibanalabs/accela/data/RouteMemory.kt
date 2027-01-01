package com.tachibanalabs.accela.data

import android.content.Context
import androidx.core.content.edit
import com.tachibanalabs.accela.network.HiddenRoute

/** Remembers between launches that this phone only gets to the site by the hidden way. */
class RouteMemory(context: Context) : HiddenRoute.Memory {
    private val saved by lazy { context.applicationContext.getSharedPreferences("site_route", Context.MODE_PRIVATE) }

    override var hiddenSinceMs: Long
        get() = saved.getLong("hidden_since", 0L)
        set(value) = saved.edit { putLong("hidden_since", value) }
}
