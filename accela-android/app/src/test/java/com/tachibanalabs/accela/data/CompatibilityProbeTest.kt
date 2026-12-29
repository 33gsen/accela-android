package com.tachibanalabs.accela.data

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CompatibilityProbeTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun probe(vararg files: String): CompatibilityProbe {
        val dir = tmp.newFolder()
        files.forEach { path -> File(dir, path).apply { parentFile?.mkdirs() }.writeText("x") }
        return CompatibilityProbe.of(dir)
    }

    private val missing = CompatibilityProbe(applied = false, reversible = false, fixable = true)
    private val applied = CompatibilityProbe(applied = true, reversible = true, fixable = true)
    private val nothing = CompatibilityProbe(applied = false, reversible = false, fixable = false)

    @Test
    fun `an original game is missing the fix`() {
        assertEquals(missing, probe("game.exe", "Game_Data/Plugins/x86_64/steam_api64.dll"))
        assertEquals(missing, probe("bin/libsteam_api.so"))
        assertEquals("Windows doesn't care about case", missing, probe("Steam_API.dll"))
    }

    @Test
    fun `kept originals mean it is applied and can be undone`() {
        assertEquals(applied, probe("steam_api64.dll", "steam_api64.dll.valve", "steam_settings/steam_interfaces.txt", "steam_appid.txt"))
    }

    @Test
    fun `Unreal games keep the file far down`() {
        val dir = "Engine/Binaries/ThirdParty/Steamworks/Steamv147/Win64"
        assertEquals(missing, probe("$dir/steam_api64.dll"))
        assertEquals(applied, probe("$dir/steam_api64.dll", "$dir/steam_api64.dll.valve"))
    }

    @Test
    fun `a game that ships its own AppID file is still missing the fix`() {
        assertEquals(missing, probe("steam_api.dll", "steam_appid.txt"))
    }

    @Test
    fun `patched outside ACCELA there is no original to bring back`() {
        assertEquals(CompatibilityProbe(applied = true, reversible = false, fixable = true), probe("steam_api.dll", "steam_settings/account.txt"))
    }

    @Test
    fun `games without the file have nothing to fix`() {
        assertEquals(nothing, probe("game.exe", "data/readme.txt"))
        assertEquals("ACCELA's own folders don't count", nothing, probe("game.exe", ".accela/steam_api.dll"))
        assertEquals(nothing, CompatibilityProbe.of(File(tmp.root, "gone")))
    }
}
