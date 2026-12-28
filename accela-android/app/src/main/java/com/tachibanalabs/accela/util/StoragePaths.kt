package com.tachibanalabs.accela.util

import android.os.Environment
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
 *   `<primário>/...` são equivalentes para o motor. Pastas fora do primário não são visíveis
 *   dentro do proot (o picker restringe ao primário).
 */
object StoragePaths {
    const val GAMES_SUBDIR = "Games/ACCELA"

    private const val FALLBACK_PRIMARY = "/storage/emulated/0"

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

    /** Normaliza um caminho digitado/escolhido: absoluto, sem barra final, fallback = padrão. */
    fun normalize(path: String?): String {
        var value = path?.trim().orEmpty()
        if (value.isEmpty()) return defaultDestination()
        if (!value.startsWith("/")) value = "/$value"
        while (value.length > 1 && value.endsWith("/")) value = value.dropLast(1)
        return value.ifEmpty { defaultDestination() }
    }

    /** Converte `/sdcard/...` para o caminho real do primário (ex.: `/storage/emulated/0/...`). */
    fun resolvePrimaryAlias(path: String): String {
        val clean = normalize(path)
        return when {
            clean == "/sdcard" -> primaryExternal().absolutePath
            clean.startsWith("/sdcard/") -> File(primaryExternal(), clean.removePrefix("/sdcard/")).absolutePath
            else -> clean
        }
    }

    /** `true` se o caminho está no primário (ou em `/sdcard`), portanto visível ao proot. */
    fun isUnderPrimary(path: String): Boolean {
        val p = primaryExternal().absolutePath.trimEnd('/')
        val clean = path.trim().trimEnd('/')
        return clean == p || clean.startsWith("$p/") || clean == "/sdcard" || clean.startsWith("/sdcard/")
    }
}
