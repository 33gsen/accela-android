package com.tachibanalabs.accela.util

import android.os.Environment
import com.tachibanalabs.accela.ui.i18n.tr
import java.io.File

/**
 * Caminhos de armazenamento portáteis — o app NÃO assume `/sdcard/Games/Pc` (pasta de um
 * aparelho específico).
 *
 * - A raiz do armazenamento externo primário vem de [Environment.getExternalStorageDirectory]
 *   (normalmente `/storage/emulated/0` em qualquer Android; em aparelhos com outro ponto de
 *   montagem, segue o do sistema).
 * - O destino padrão sugerido é `<primário>/Games/ACCELA`, e o usuário pode escolher qualquer
 *   pasta em Ajustes / primeira execução (ver `FolderPicker`/`SettingsScreen`).
 * - O motor proot monta o primário em `/sdcard`; por isso caminhos `/sdcard/...` e
 *   `<primário>/...` são equivalentes para o motor. Um volume removível (cartão SD, USB) entra no
 *   motor com o mesmo caminho que tem no Android (`/storage/<volume>/...`), só quando é usado.
 *   Qualquer outro lugar não existe para o motor (ver [DestinationAccess]).
 *
 * Só texto e `File`: quem precisa de `Context` (lista de volumes, rótulos, espaço) é o
 * [StorageVolumes].
 */
object StoragePaths {
    const val GAMES_SUBDIR = "Games/ACCELA"

    private const val FALLBACK_PRIMARY = "/storage/emulated/0"
    private const val STORAGE_ROOT = "/storage"

    /** Outros nomes que o Android dá ao armazenamento primário. */
    private val PRIMARY_ALIASES = listOf("/sdcard", "/storage/self/primary")

    /** Os mesmos nomes de volume que o launcher do motor aceita. */
    private val VOLUME_NAME = Regex("[A-Za-z0-9._-]+")

    /** Raiz do armazenamento externo primário (fallback seguro se o Android não informar). */
    fun primaryExternal(): File {
        val dir = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        return dir?.takeIf { it.absolutePath.isNotBlank() } ?: File(FALLBACK_PRIMARY)
    }

    /** Destino padrão sugerido para novos usuários: `<primário>/Games/ACCELA`. */
    fun defaultDestination(): String = File(primaryExternal(), GAMES_SUBDIR).absolutePath

    /** Caminho amigável para exibição (`/sdcard/...` em vez de `/storage/emulated/0/...`). */
    fun displayPath(path: String): String {
        val p = primaryExternal().absolutePath.trimEnd('/')
        val clean = path.trim().trimEnd('/')
        return when {
            clean == p -> "/sdcard"
            clean.startsWith("$p/") -> "/sdcard/" + clean.removePrefix("$p/")
            else -> clean
        }
    }

    /**
     * Nome curto da pasta para um resumo: a última parte do caminho ou, na raiz de um cartão, o nome
     * dele ([volumeLabel]), porque a última parte seria o código do volume (`1A2B-3C4D`).
     */
    fun shortName(path: String, volumeLabel: String?): String =
        if (removableRoot(path) != null && isVolumeRoot(path)) {
            volumeLabel?.takeIf { it.isNotBlank() } ?: tr("SD card", "Cartão SD")
        } else {
            displayPath(path).substringAfterLast('/')
        }

    /** Normaliza um caminho digitado/escolhido: absoluto, sem barra final, fallback = padrão. */
    fun normalize(path: String?): String {
        var value = path?.trim().orEmpty()
        if (value.isEmpty()) return defaultDestination()
        if (!value.startsWith("/")) value = "/$value"
        while (value.length > 1 && value.endsWith("/")) value = value.dropLast(1)
        return value.ifEmpty { defaultDestination() }
    }

    /** Converte `/sdcard/...` e `/storage/self/primary/...` para o caminho real do primário. */
    fun resolvePrimaryAlias(path: String): String {
        val clean = normalize(path)
        val alias = PRIMARY_ALIASES.firstOrNull { isUnder(clean, it) } ?: return clean
        val rest = clean.removePrefix(alias).trim('/')
        return if (rest.isEmpty()) primaryExternal().absolutePath else File(primaryExternal(), rest).absolutePath
    }

    /** `true` se o caminho está no primário, com qualquer um dos nomes dele. */
    fun isUnderPrimary(path: String): Boolean =
        path.isNotBlank() && isUnder(resolvePrimaryAlias(path), primaryExternal().absolutePath)

    /** `true` se [path] é [root] ou está dentro dela. `/storage/AB` não está dentro de `/storage/A`. */
    fun isUnder(path: String, root: String): Boolean {
        val r = root.trimEnd('/')
        val p = path.trim().trimEnd('/')
        return p == r || p.startsWith("$r/")
    }

    /** O que vem depois de [root]; vazio quando é a própria raiz, `null` quando está fora dela. */
    fun relativeTo(path: String, root: String): String? =
        if (isUnder(path, root)) path.trim().removePrefix(root.trimEnd('/')).trim('/') else null

    /**
     * Raiz do volume removível de um caminho (`/storage/1A2B-3C4D/Games/X` → `/storage/1A2B-3C4D`),
     * montado ou não. `null` para o primário, para outros usuários e para fora de `/storage`.
     */
    fun removableRoot(path: String): String? {
        val clean = path.trim()
        if (isUnderPrimary(clean) || !clean.startsWith("$STORAGE_ROOT/")) return null
        val name = clean.removePrefix("$STORAGE_ROOT/").substringBefore('/')
        if (name == "emulated" || name == "self" || name == "." || name == "..") return null
        return if (VOLUME_NAME.matches(name)) "$STORAGE_ROOT/$name" else null
    }

    /** `true` se o caminho é a própria raiz de um volume (interno, cartão ou USB), não uma pasta dentro dele. */
    fun isVolumeRoot(path: String): Boolean {
        val clean = resolvePrimaryAlias(path)
        return clean == primaryExternal().absolutePath || clean == removableRoot(clean)
    }

    /**
     * O cartão (ou USB) deste caminho não está no aparelho. O Android apaga o ponto de montagem ao
     * ejetar, então a pasta-raiz basta como resposta e não pede `Context`.
     */
    fun isVolumeMissing(path: String, isDirectory: (String) -> Boolean = { File(it).isDirectory }): Boolean =
        removableRoot(path)?.let { !isDirectory(it) } ?: false

    /**
     * Id do documento desta pasta no app Arquivos do Android: `primary:Games/X` ou
     * `1A2B-3C4D:Games/X`. `null` quando a pasta não está em nenhum volume.
     */
    fun documentId(path: String): String? {
        val real = resolvePrimaryAlias(path)
        relativeTo(real, primaryExternal().absolutePath)?.let { return "primary:$it" }
        val root = removableRoot(real) ?: return null
        return root.substringAfterLast('/') + ":" + relativeTo(real, root).orEmpty()
    }
}
