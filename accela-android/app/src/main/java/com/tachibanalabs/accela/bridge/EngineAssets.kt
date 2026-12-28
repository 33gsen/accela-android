package com.tachibanalabs.accela.bridge

import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.EngineCopy
import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Extrai o payload embutido no APK (`assets/engine/engine-payload.tgz` — .tgz, não .tar.gz,
 * porque o mergeAssets do AGP gunzipa assets terminados em `.gz`; ver README-BUILD.md §9b) para
 * `filesDir/engine` no primeiro uso e garante os bits de execução.
 *
 * Layout extraído (ver `engine/INTEGRATION.md`):
 *   filesDir/engine/{accela, rootfs/, proot/, ENGINE.json, ...}
 * O launcher `accela` usa `ACCELA_APP_FILES_DIR=filesDir` (default = diretório pai do engine).
 *
 * A extração não usa mais `/system/bin/tar`. Em celulares comuns o toybox tar falha no
 * hardlink `rootfs/usr/bin/uncompress -> gunzip` (`link()` → EACCES no armazenamento do app) e
 * abortava tudo. Agora o [TarGzExtractor] (puro JVM) materializa hardlinks como cópias, extrai
 * para um diretório de staging (`engine.staging`), valida o layout e só então troca para
 * `engine/` com `rename` — nunca sobra um `engine/` pela metade, e "Tentar de novo" sempre
 * recomeça limpo.
 */
class EngineAssets(private val appContext: Context) {

    val engineDir: File = File(appContext.filesDir, "engine")

    fun isExtracted(): Boolean = isEngineLayout(engineDir)

    /** Versão do payload embutido neste APK (`assets/engine/engine-manifest.json`). */
    private val bundledVersion: String? by lazy {
        runCatching {
            appContext.assets.open("engine/engine-manifest.json").bufferedReader().use { manifestVersion(it.readText()) }
        }.getOrNull()
    }

    /** Versão do motor em uso; antes da primeira extração, a que vem neste APK. */
    fun version(): String? = installedVersion(engineDir) ?: bundledVersion

    /** Extraído e da mesma versão deste APK. Um motor antigo não conhece comandos novos (ex.: `info`). */
    fun isCurrent(): Boolean = isExtracted() && !isOutdated(installedVersion(engineDir), bundledVersion)

    /** Extrai o payload (se necessário) e devolve o diretório do engine. Idempotente e seguro entre threads. */
    suspend fun ensure(): File = withContext(Dispatchers.IO) {
        // Lock por processo: RealEngineBridge e EngineGoldbergBridge têm instâncias próprias.
        LOCK.withLock {
            if (isCurrent()) return@withLock engineDir
            // Atualização do app: o motor anterior continua utilizável se a troca não for possível.
            val previousUsable = isExtracted()
            Log.i("ACCELA_ENGINE", "Extraindo payload do motor para ${engineDir.absolutePath}…")
            val free = runCatching { appContext.filesDir.usableSpace }.getOrDefault(Long.MAX_VALUE)
            if (free in 1 until REQUIRED_FREE_BYTES) {
                if (previousUsable) {
                    Log.w("ACCELA_ENGINE", "Sem espaço para atualizar o motor; mantendo o anterior")
                    return@withLock engineDir
                }
                throw IllegalStateException(
                    tr(
                        "Not enough free space to prepare the engine (needs ~${REQUIRED_FREE_BYTES / MIB} MB, ${free / MIB} MB free).",
                        "Sem espaço livre para preparar o motor (precisa de ~${REQUIRED_FREE_BYTES / MIB} MB, ${free / MIB} MB livres).",
                    ),
                )
            }
            val started = System.currentTimeMillis()
            try {
                installPayload(
                    openPayload = { appContext.assets.open("engine/engine-payload.tgz") },
                    engineDir = engineDir,
                )
            } catch (t: Throwable) {
                Log.e("ACCELA_ENGINE", "Falha ao extrair o motor", t)
                if (previousUsable && isExtracted()) return@withLock engineDir
                throw IllegalStateException(
                    tr(
                        "Failed to extract the engine: ${EngineCopy.scrub(t.message ?: t.javaClass.simpleName)}",
                        "Falha ao extrair o motor: ${EngineCopy.scrub(t.message ?: t.javaClass.simpleName)}",
                    ),
                    t,
                )
            }
            Log.i("ACCELA_ENGINE", "Payload do motor extraído em ${System.currentTimeMillis() - started} ms")
            engineDir
        }
    }

    companion object {
        private val LOCK = Mutex()
        private const val MIB = 1024L * 1024L

        /** Payload extraído ≈ 241 MiB (engine/INTEGRATION.md) + folga. */
        private const val REQUIRED_FREE_BYTES = 300L * MIB

        /** Arquivos que precisam do bit de execução mesmo se o header do tar vier sem ele. */
        val EXECUTABLES = listOf(
            "accela",
            "run-root.sh",
            "cleanup-mounts.sh",
            "proot/libproot.so",
            "proot/loader",
            "proot/loader32",
            "rootfs/opt/accela/dotnet/dotnet",
            "rootfs/opt/accela/bin/accela-engine",
        )

        internal fun installedVersion(dir: File): String? =
            runCatching { File(dir, "VERSION").readText().trim().takeIf { it.isNotEmpty() } }.getOrNull()

        internal fun manifestVersion(text: String): String? =
            Regex(""""version"\s*:\s*"([^"]+)"""").find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

        /** Sem versão no APK (build sem payload) não há com o que comparar: mantém o extraído. */
        internal fun isOutdated(installed: String?, bundled: String?): Boolean =
            bundled != null && installed != bundled

        /** Contrato de [isExtracted]; exposto para testes JVM. */
        fun isEngineLayout(dir: File): Boolean =
            File(dir, "accela").isFile &&
                File(dir, "rootfs/opt/accela/bin/accela-engine").isFile &&
                File(dir, "proot/libproot.so").isFile &&
                File(dir, "ENGINE.json").isFile

        /**
         * Lógica pura (sem Context) da instalação: extrai [openPayload] (tar.gz) em
         * `<engineDir>.staging`, valida o layout, aplica bits de execução e troca atomicamente
         * para [engineDir]. Em qualquer falha apaga o staging e deixa [engineDir] ausente (nunca
         * meio-extraído), então a próxima chamada recomeça do zero.
         */
        fun installPayload(openPayload: () -> InputStream, engineDir: File): TarGzExtractor.Result {
            val parent = engineDir.absoluteFile.parentFile ?: throw IOException("No parent for $engineDir")
            parent.mkdirs()
            val staging = File(parent, engineDir.name + ".staging")
            val old = File(parent, engineDir.name + ".old")
            // Restos de tentativas anteriores (processo morto no meio, falha, etc.).
            TarGzExtractor.deleteTree(staging)
            TarGzExtractor.deleteTree(old)
            try {
                val result = openPayload().use { TarGzExtractor.extractTarGz(it, staging) }
                if (!isEngineLayout(staging)) {
                    throw IOException("The engine files are incomplete")
                }
                EXECUTABLES.forEach { rel ->
                    val f = File(staging, rel)
                    if (f.isFile) f.setExecutable(true, false)
                }
                if (engineDir.exists() && !engineDir.renameTo(old)) TarGzExtractor.deleteTree(engineDir)
                if (!staging.renameTo(engineDir)) {
                    throw IOException("Cannot move the extracted engine into ${engineDir.absolutePath}")
                }
                TarGzExtractor.deleteTree(old)
                return result
            } catch (t: Throwable) {
                TarGzExtractor.deleteTree(staging)
                if (!isEngineLayout(engineDir)) TarGzExtractor.deleteTree(engineDir)
                if (old.exists() && !engineDir.exists()) old.renameTo(engineDir) else TarGzExtractor.deleteTree(old)
                throw t
            }
        }
    }
}
