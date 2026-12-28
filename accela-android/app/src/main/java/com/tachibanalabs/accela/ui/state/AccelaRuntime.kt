package com.tachibanalabs.accela.ui.state

import android.app.Application
import android.util.Log
import com.tachibanalabs.accela.bridge.RealEngineBridge
import com.tachibanalabs.accela.data.DataAccelaBackend

/**
 * Single place where the real data layer + engine bridge are injected into the UI.
 *
 * Today it builds [AppController] with the demo-ready fakes:
 *  - [FakeAccelaBackend]  → settings (SharedPreferences), Hubcap catalogue/filters, recent zip,
 *                           library summary. Replace with the data-layer adapter (SettingsStore +
 *                           DefaultHubcapRepository + GameLibraryScanner + HubcapWebSession).
 *  - [FakeEngineBridge]   → deterministic pipeline simulation for QA/screenshots. Replace with the
 *                           real bridge built on engine/INTEGRATION.md (the UI already consumes
 *                           EngineEvent.Phase/Progress/Log/Done/Failed, and passes QueueJob with
 *                           zipPath, selectedDepotIds, destinationOverride).
 *
 * The lead/engine-port only needs to change this factory (or pass instances explicitly):
 * ```kotlin
 * AccelaRuntime.create(app, backend = DataAccelaBackend(app), engine = RealEngineBridge(app))
 * ```
 */
object AccelaRuntime {
    @Volatile
    private var sharedInstance: AppController? = null

    /**
     * Controller único do processo (não pertence à Activity): o job + FGS continuam vivos
     * quando a tela apaga, o app vai para segundo plano ou a tarefa é removida dos recentes.
     * Ao reabrir o app, a UI reconecta no mesmo estado/fila.
     */
    fun shared(app: Application): AppController =
        sharedInstance ?: synchronized(this) {
            sharedInstance ?: createDefault(app).also { sharedInstance = it }
        }

    fun create(
        app: Application,
        backend: AccelaBackend? = null,
        engine: EngineBridge? = null,
    ): AppController = AppController(
        app = app,
        backend = backend ?: FakeAccelaBackend(app),
        engine = engine ?: FakeEngineBridge(),
    )

    /**
     * Builds the controller from the real data layer + embedded engine; falls back to the fakes
     * if either cannot be constructed (keeps the UI demoable in hostile environments).
     */
    fun createDefault(app: Application): AppController {
        val backend = runCatching { DataAccelaBackend(app) as AccelaBackend }
            .onFailure { Log.w("ACCELA_RUNTIME", "DataAccelaBackend indisponível; usando fake", it) }
            .getOrNull()
        val engine = runCatching { RealEngineBridge(app) as EngineBridge }
            .onFailure { Log.w("ACCELA_RUNTIME", "RealEngineBridge indisponível; usando fake", it) }
            .getOrNull()
        Log.i("ACCELA_RUNTIME", "createDefault: backend=${backend?.javaClass?.simpleName} engine=${engine?.javaClass?.simpleName}")
        return create(app, backend, engine)
    }
}
