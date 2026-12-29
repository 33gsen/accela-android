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

    /**
     * What the user has to know first: a refused key, then who is signed in, then the key itself. A
     * name already known stays during a check, so a silent refresh doesn't make the line blink.
     */
    fun summary(hasKey: Boolean, account: HubcapAccount): String {
        val saved = tr("Hubcap key saved", "Chave do Hubcap salva")
        val name = account.username
        return when {
            !hasKey -> tr("No Hubcap key yet", "Sem chave do Hubcap ainda")
            account.status == HubcapStatus.KEY_REFUSED -> status(HubcapStatus.KEY_REFUSED)
            account.status == HubcapStatus.OFFLINE || account.status == HubcapStatus.CLOUDFLARE -> "$saved · ${status(account.status)}"
            name != null -> tr("Signed in as $name", "Conectado como $name")
            account.status == HubcapStatus.CHECKING -> status(HubcapStatus.CHECKING)
            else -> saved
        }
    }
}
