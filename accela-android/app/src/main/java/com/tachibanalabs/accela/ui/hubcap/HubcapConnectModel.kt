package com.tachibanalabs.accela.ui.hubcap

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.tachibanalabs.accela.data.HUBCAP_SITE_HOST
import com.tachibanalabs.accela.data.HUBCAP_SITE_URL
import com.tachibanalabs.accela.data.normalizeApiKey
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.HubcapErrorKind
import com.tachibanalabs.accela.ui.state.TestState
import com.tachibanalabs.accela.util.startOnMainDisplay

/** The two states of the connect surface: what Hubcap is, and the key itself. */
internal enum class ConnectStep { INTRO, KEY }

/** The one main button of the connect surface; it changes role instead of ever being disabled. */
internal enum class ConnectAction { OPEN_SITE, PASTE, TEST }

/** How a test started from the connect surface ended. */
internal enum class ConnectOutcome { CONNECTED, REJECTED, SAVED_UNTESTED, NONE }

/** Pure decisions behind the connect surface (JVM-tested). */
internal object HubcapConnectPolicy {
    /** Hubcap refused the key. Being offline or asked for a verification says nothing about it. */
    fun rejected(testState: TestState, errorKind: HubcapErrorKind): Boolean =
        testState == TestState.ERROR && (errorKind == HubcapErrorKind.UNAUTHORIZED || errorKind == HubcapErrorKind.MISSING_KEY)

    /**
     * [connecting]: a test started on this surface is still running. The key is already saved by
     * then, and leaving before the answer would flash the search and come back on a wrong key.
     */
    fun visible(hasKey: Boolean, connecting: Boolean, testState: TestState, errorKind: HubcapErrorKind): Boolean =
        !hasKey || connecting || rejected(testState, errorKind)

    fun action(step: ConnectStep, keyInput: String): ConnectAction = when {
        step == ConnectStep.INTRO -> ConnectAction.OPEN_SITE
        keyInput.isBlank() -> ConnectAction.PASTE
        else -> ConnectAction.TEST
    }

    fun outcome(testState: TestState, errorKind: HubcapErrorKind): ConnectOutcome = when {
        testState == TestState.OK -> ConnectOutcome.CONNECTED
        rejected(testState, errorKind) -> ConnectOutcome.REJECTED
        testState == TestState.ERROR -> ConnectOutcome.SAVED_UNTESTED
        else -> ConnectOutcome.NONE
    }

    /** The key in a clipboard text, or null when it is plainly something else (nothing, a link, a sentence). */
    fun pastedKey(clip: String?): String? {
        val text = clip?.trim().orEmpty()
        val token = if (text.startsWith("Bearer ", ignoreCase = true)) text.substring(7).trim() else text
        if (token.contains("://") || token.any { it.isWhitespace() }) return null
        return normalizeApiKey(token).ifEmpty { null }
    }
}

/** Everything the app says about getting a Hubcap key, in one place (Search, Settings, first run). */
internal object HubcapCopy {
    fun introTitle() = tr("Search with Hubcap", "Busque pelo Hubcap")
    fun introBody() = tr(
        "Hubcap is a separate website with a catalogue of PC games and their files. ACCELA doesn't include any games. It searches and downloads from Hubcap with your own key.",
        "O Hubcap é um site separado, com um catálogo de jogos de PC e seus arquivos. O ACCELA não traz nenhum jogo. Ele busca e baixa do Hubcap com a sua própria chave.",
    )

    /** Title and supporting line of each step, in order. */
    fun steps(): List<Pair<String, String>> = listOf(
        tr("Sign in at $HUBCAP_SITE_HOST", "Entre em $HUBCAP_SITE_HOST") to
            tr("The site signs you in with Discord.", "O login do site é pelo Discord."),
        tr("Generate a key and copy it", "Gere uma chave e copie") to
            tr("It lets ACCELA use your Hubcap account.", "Ela deixa o ACCELA usar a sua conta do Hubcap."),
        tr("Come back and paste it here", "Volte e cole a chave aqui") to
            tr("ACCELA tests it. The key stays on this device only.", "O ACCELA testa a chave. Ela fica só neste aparelho."),
    )

    fun openSite() = tr("Open $HUBCAP_SITE_HOST", "Abrir $HUBCAP_SITE_HOST")
    fun openHubcap() = tr("Open Hubcap", "Abrir Hubcap")
    fun haveKey() = tr("I have a key", "Já tenho a chave")
    fun chooseZip() = tr("Choose .zip", "Escolher .zip")
    fun zipNote() = tr("A .zip from this device works without a key.", "Um .zip deste aparelho funciona sem chave.")

    fun keyTitle() = tr("Paste your Hubcap key", "Cole sua chave do Hubcap")
    fun keyBody() = tr(
        "Copy it from your account on $HUBCAP_SITE_HOST and paste it here. The key stays on this device only.",
        "Copie a chave na sua conta em $HUBCAP_SITE_HOST e cole aqui. Ela fica só neste aparelho.",
    )
    fun keyPlaceholder() = tr("Your Hubcap key", "Sua chave do Hubcap")
    fun pasteKey() = tr("Paste key", "Colar chave")
    fun paste() = tr("Paste", "Colar")
    fun saveAndTest() = tr("Save and test", "Salvar e testar")
    fun testing() = tr("Testing…", "Testando…")
    fun rejected() = tr(
        "Hubcap didn't accept this key. Copy it again on the site and paste it here.",
        "O Hubcap não aceitou esta chave. Copie de novo no site e cole aqui.",
    )
    fun nothingToPaste() = tr("No key copied yet. Copy it on Hubcap, then paste it here.", "Nenhuma chave copiada ainda. Copie no Hubcap e cole aqui.")

    fun connected(username: String?) = if (username.isNullOrBlank()) {
        tr("Hubcap connected", "Hubcap conectado")
    } else {
        tr("Connected as $username", "Conectado como $username")
    }
    fun savedUntested(reason: String?) = tr("Key saved, not tested yet.", "Chave salva, ainda não testada.") +
        if (reason.isNullOrBlank()) "" else " ${reason.trimEnd('.')}."

    fun noBrowser() = tr("No browser could open $HUBCAP_SITE_HOST", "Nenhum navegador conseguiu abrir $HUBCAP_SITE_HOST")
    fun copyLink() = tr("Copy link", "Copiar link")
    fun linkCopied() = tr("Link copied", "Link copiado")

    fun accountIntro() = tr(
        "Hubcap is a separate website with a catalogue of PC games and their files. ACCELA searches and downloads from it with your own key.",
        "O Hubcap é um site separado, com um catálogo de jogos de PC e seus arquivos. O ACCELA busca e baixa dele com a sua própria chave.",
    )
    fun accountHowTo() = tr(
        "Open Hubcap goes to $HUBCAP_SITE_HOST in your browser. Sign in with Discord, generate a key and paste it here. The key stays on this device only. A .zip works without one.",
        "Abrir Hubcap leva a $HUBCAP_SITE_HOST no navegador. Entre com o Discord, gere uma chave e cole aqui. Ela fica só neste aparelho. Um .zip funciona sem chave.",
    )
    fun accountSiteNote() = tr("Open Hubcap goes to $HUBCAP_SITE_HOST in your browser.", "Abrir Hubcap leva a $HUBCAP_SITE_HOST no navegador.")

    fun firstRunNote() = tr(
        "Searching for games needs a Hubcap key. The Search tab shows how to get one, and a .zip works without it. You can review permissions and the folder later in Settings.",
        "Para buscar jogos é preciso uma chave do Hubcap. A aba Buscar mostra como conseguir uma, e um .zip funciona sem ela. Permissões e pasta podem ser revistas depois em Ajustes.",
    )
}

/** Opens the Hubcap site in the browser, always on the main display. False when nothing can open it. */
internal fun Context.openHubcapSite(): Boolean =
    startOnMainDisplay(Intent(Intent.ACTION_VIEW, Uri.parse(HUBCAP_SITE_URL)))

/** Read only when the user taps Paste: Android tells the user every time an app reads the clipboard. */
internal fun Context.copiedHubcapKey(): String? = runCatching {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val item = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
    HubcapConnectPolicy.pastedKey(item?.coerceToText(this)?.toString())
}.getOrNull()
