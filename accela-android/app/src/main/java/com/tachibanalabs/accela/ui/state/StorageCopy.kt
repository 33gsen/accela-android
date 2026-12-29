package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.util.DestinationIssue

/** Why the games folder can't be used and what to do about it, said the same way everywhere. */
object StorageCopy {

    const val CODE = "E_STORAGE"

    fun title(issue: DestinationIssue): String = when (issue) {
        DestinationIssue.VOLUME_MISSING -> tr("SD card not found", "Cartão SD não encontrado")
        DestinationIssue.OUTSIDE -> tr("ACCELA can't use this folder", "O ACCELA não consegue usar esta pasta")
        DestinationIssue.NOT_A_FOLDER -> tr("This is not a folder", "Isto não é uma pasta")
        DestinationIssue.READ_ONLY -> tr("This card is read-only", "Este cartão é somente leitura")
        DestinationIssue.FULL -> tr("No free space left", "Sem espaço livre")
        DestinationIssue.NO_PERMISSION -> tr("Storage permission needed", "Falta a permissão de armazenamento")
        DestinationIssue.NEEDS_ALL_FILES -> tr("Android blocked this folder", "O Android bloqueou esta pasta")
        DestinationIssue.CARD_NEEDS_ANDROID_11 -> tr("This Android can't save games on the card", "Este Android não deixa salvar jogos no cartão")
        DestinationIssue.BLOCKED -> tr("Couldn't write to this folder", "Não foi possível gravar nesta pasta")
    }

    /** Next to the folder being chosen. */
    fun message(issue: DestinationIssue): String = when (issue) {
        DestinationIssue.VOLUME_MISSING -> tr("Put the card back or choose another folder.", "Coloque o cartão de volta ou escolha outra pasta.")
        DestinationIssue.OUTSIDE -> tr("Choose one in the internal storage or on an SD card.", "Escolha uma no armazenamento interno ou em um cartão SD.")
        DestinationIssue.NOT_A_FOLDER -> tr("There is a file at this path. Choose a folder.", "Há um arquivo neste caminho. Escolha uma pasta.")
        DestinationIssue.READ_ONLY -> tr("Nothing can be saved on it. Choose another folder.", "Não dá para salvar nada nele. Escolha outra pasta.")
        DestinationIssue.FULL -> tr("Free up some space or choose another folder.", "Libere espaço ou escolha outra pasta.")
        DestinationIssue.NO_PERMISSION -> tr("Allow access to files so ACCELA can save games here.", "Permita o acesso aos arquivos para o ACCELA salvar jogos aqui.")
        DestinationIssue.NEEDS_ALL_FILES -> tr("Turn on access to all files for ACCELA to save games here.", "Ative o acesso a todos os arquivos para o ACCELA salvar jogos aqui.")
        DestinationIssue.CARD_NEEDS_ANDROID_11 -> tr(
            "Before Android 11, apps can't write to a folder you choose on the SD card. Choose a folder in the internal storage.",
            "Antes do Android 11, os apps não podem gravar em uma pasta escolhida no cartão SD. Escolha uma pasta no armazenamento interno.",
        )
        DestinationIssue.BLOCKED -> tr("Check the storage permission or choose another folder.", "Confira a permissão de armazenamento ou escolha outra pasta.")
    }

    /** "SD card · 118 GB free of 128 GB": where the games go and how much still fits. */
    fun space(state: AppUiState): String = space(state.destination, state.storageFreeBytes, state.storageTotalBytes)

    fun space(destination: DestinationState, freeBytes: Long?, totalBytes: Long?): String {
        if (destination.missing) return title(DestinationIssue.VOLUME_MISSING)
        val free = freeBytes?.let(::formatBytes)
        val total = totalBytes?.let(::formatBytes)
        val room = when {
            free != null && total != null -> tr("$free free of $total", "$free livres de $total")
            free != null -> tr("$free free", "$free livres")
            else -> null
        }
        return listOfNotNull(destination.label, room).joinToString(" · ").ifEmpty { "—" }
    }

    /** The button that solves it, or null when only another folder does. */
    fun fixLabel(issue: DestinationIssue): String? = when (issue) {
        DestinationIssue.NO_PERMISSION -> tr("Allow storage", "Permitir armazenamento")
        DestinationIssue.NEEDS_ALL_FILES -> tr("Allow all files", "Permitir todos os arquivos")
        else -> null
    }

    /** For a job that didn't start: the same reason, plus where the button is. */
    fun failure(issue: DestinationIssue): EngineCopy.Failure = EngineCopy.Failure(
        title = title(issue),
        message = when (issue) {
            DestinationIssue.VOLUME_MISSING -> tr(
                "Put the card back and try again, or choose another folder in Settings.",
                "Coloque o cartão de volta e tente de novo, ou escolha outra pasta em Ajustes.",
            )
            DestinationIssue.NO_PERMISSION, DestinationIssue.NEEDS_ALL_FILES -> tr(
                "Open the destination folder in Settings to allow it, then try again.",
                "Abra a pasta destino em Ajustes para permitir e tente de novo.",
            )
            else -> message(issue)
        },
        code = CODE,
    )

    /** The card left while the engine was writing to it. */
    fun cardRemoved(): EngineCopy.Failure = EngineCopy.Failure(
        title = tr("The SD card was removed", "O cartão SD foi removido"),
        message = tr("Put the card back and try again.", "Coloque o cartão de volta e tente de novo."),
        code = CODE,
    )
}
