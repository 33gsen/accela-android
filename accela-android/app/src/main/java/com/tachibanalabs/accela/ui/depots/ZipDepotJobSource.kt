package com.tachibanalabs.accela.ui.depots

import com.tachibanalabs.accela.data.DepotList
import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.SteamAppInfo
import com.tachibanalabs.accela.data.checkedIn
import com.tachibanalabs.accela.data.chosenFor
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppController
import java.io.File

/** A reason the user can act on, shown as is by the depot screen. */
class DepotListException(message: String) : Exception(message)

/** Real depots: the zip as the engine reads it, with sizes completed from Steam. */
class ZipDepotJobSource(
    private val resolveZip: (String?) -> File?,
    private val readZip: suspend (File) -> DepotList?,
    private val steamInfo: suspend (String) -> SteamAppInfo?,
) : DepotJobSource {

    constructor(app: AppController) : this(
        resolveZip = { id -> id?.let(app.backend::manifestFile) ?: app.state.value.recentZip?.let { File(it.path) } },
        readZip = { app.engine.listZip(it) },
        steamInfo = { app.updates.lookup(it) },
    )

    override suspend fun listDepots(jobId: String?): DepotJob {
        val zip = resolveZip(jobId)
            ?: throw DepotListException(tr("No zip found. Choose one to see the game's content.", "Nenhum zip encontrado. Escolha um para ver o conteúdo do jogo."))
        val list = readZip(zip)?.takeIf { it.depots.isNotEmpty() }
            ?: throw DepotListException(tr("Couldn't read the content of ${zip.name}.", "Não foi possível ler o conteúdo de ${zip.name}."))
        val info = list.appId.takeIf { it.isNotBlank() }?.let { steamInfo(it) }
        return depotJob(list.chosenFor(GameSystem.WINDOWS, info).checkedIn(zip), zip.name, info)
    }
}

/** Steam's size only counts for the same manifest: another build has another size. */
internal fun depotJob(list: DepotList, zipName: String, info: SteamAppInfo?): DepotJob = DepotJob(
    jobId = list.appId.ifBlank { zipName },
    appId = list.appId,
    gameName = list.name.ifBlank { info?.name.orEmpty() }.ifBlank { zipName.removeSuffix(".zip") },
    headerUrl = list.headerUrl,
    zipName = zipName,
    buildId = list.buildId,
    depots = list.depots.map { d ->
        val published = info?.depot(d.id)?.manifest?.takeIf { it.gid == d.manifestId }?.sizeBytes
        DepotUi(
            id = d.id,
            description = d.description.ifBlank { d.name },
            os = d.os,
            language = d.language,
            sizeBytes = d.sizeBytes.takeIf { it > 0L } ?: published ?: 0L,
            manifestId = d.manifestId,
            isDlc = d.isDlc,
            dlcAppId = d.dlcAppId,
            excluded = d.excluded,
            recommendedByEngine = d.selectedByDefault,
        )
    },
)
