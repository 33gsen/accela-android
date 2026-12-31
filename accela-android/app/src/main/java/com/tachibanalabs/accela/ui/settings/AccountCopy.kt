package com.tachibanalabs.accela.ui.settings

import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.HubcapAccount
import com.tachibanalabs.accela.ui.state.HubcapStatus

/** What Settings → Account says about the key: on its card and in the one-line summary. */
internal object AccountCopy {

    fun status(status: HubcapStatus): String = when (status) {
        HubcapStatus.ONLINE -> tr("Online", "Online")
        HubcapStatus.CHECKING -> tr("Checking…", "Verificando…")
        HubcapStatus.OFFLINE -> tr("Offline", "Offline")
        HubcapStatus.CLOUDFLARE -> tr("Cloudflare check", "Verificação Cloudflare")
        HubcapStatus.NO_KEY -> tr("No key", "Sem chave")
        HubcapStatus.KEY_REFUSED -> tr("Key refused", "Chave recusada")
        HubcapStatus.UNKNOWN -> tr("Not checked", "Não verificado")
    }

    /** The account in two words, for its row: what is left matters more than who is signed in. */
    fun short(hasKey: Boolean, account: HubcapAccount): String = when {
        !hasKey -> status(HubcapStatus.NO_KEY)
        account.status in setOf(HubcapStatus.KEY_REFUSED, HubcapStatus.OFFLINE, HubcapStatus.CLOUDFLARE) -> status(account.status)
        account.dailyLimit > 0 -> "${account.dailyUsage} / ${account.dailyLimit}"
        else -> account.username ?: status(account.status)
    }
}
