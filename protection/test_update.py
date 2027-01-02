"""python3 protection/test_update.py"""
import json
import pathlib
import tempfile
import unittest

import update

TITLE = '<div id="appHubAppName" class="apphub_AppName" role="heading">Game &amp; Co</div>'


def drm(text):
    return f'<div class="DRM_notice">\n {text} </div>'


def anticheat(name, kind="DRM_notice"):
    return f'<div class="anticheat_section {kind}" > <div>Uses it</div> <div class="anticheat_name">{name}<span class="anticheat_uninstalls"> - Requires manual removal</span></div> </div>'


class Page(unittest.TestCase):
    def test_denuvo_and_the_anticheat_are_told_apart(self):
        both = update.page(TITLE + drm("Incorporates 3rd-party DRM: EA app. Denuvo Anti-tamper") + anticheat("EA Javelin Anticheat"))
        self.assertEqual(both, {"name": "Game & Co", "denuvo": True, "antiCheat": ["EA Javelin"], "online": True, "hard": True})
        only = update.page(TITLE + anticheat("Denuvo"))
        self.assertEqual((only["denuvo"], only["antiCheat"]), (False, ["Denuvo Anti-Cheat"]))

    def test_other_notices_say_nothing(self):
        says = update.page(TITLE + drm("Requires 3rd-Party Account: EA") + '<div class="DRM_notice"data-panel="{}"> <div>Requires agreement to a 3rd-party EULA</div><a>Denuvo EULA</a></div>')
        self.assertFalse(says["denuvo"] or says["online"])

    def test_a_page_that_is_not_a_game(self):
        self.assertIsNone(update.page("<html>Denuvo</html>"))

    def test_what_steam_tried_counts(self):
        self.assertTrue(update.page(TITLE + "#SteamFrame_TestResult_UnsupportedAntiCheatConfiguration")["hard"])

    def test_a_mild_one(self):
        says = update.page(TITLE + anticheat("VAC (Valve Anti-Cheat)", "anticheat_nonkernel_notice"))
        self.assertEqual((says["antiCheat"], says["online"], says["hard"]), (["VAC"], True, False))


class Sources(unittest.TestCase):
    def test_the_curator_says_who_took_it_out(self):
        part = '<div class="recommendation"> <a data-ds-appid="%d" href="https://store.steampowered.com/app/%d/%s?x"> <div class="recommendation_desc"> %s </div>'
        games = update.reviews(part % (1, 1, "Some_Game", "Uses Denuvo. Proof below.") + part % (2, 2, "Other", "No longer using Denuvo.") + part % (3, 3, "Third", "Not using Denuvo on Steam."))
        self.assertEqual(games, {"1": ("Some Game", True), "2": ("Other", False), "3": ("Third", False)})

    def test_the_community_list(self):
        games = update.community([
            {"name": "A", "status": "Denied", "anticheats": ["BattlEye", "Unknown (Custom)"], "storeIds": {"steam": "1"}},
            {"name": "B", "status": "Broken", "anticheats": ["EAC"], "storeIds": {}},
        ])
        self.assertEqual(games, {"1": ("A", ["BattlEye"], "Denied")})


class Merge(unittest.TestCase):
    def test_whoever_says_it_is_believed(self):
        store = {"1": {"name": "Store", "denuvo": True, "antiCheat": [], "online": False, "hard": False}}
        games = update.merge(store, {"1": ("x", False), "2": ("Curator", True), "3": ("Gone", False)}, {"4": ("List", ["Easy Anti-Cheat"], "Supported")})
        self.assertEqual(games, {
            "1": {"name": "Store", "denuvo": True}, "2": {"name": "Curator", "denuvo": True},
            "4": {"name": "List", "antiCheat": ["Easy Anti-Cheat"]}})

    def test_only_the_ones_that_watch_matches_are_mild(self):
        def one(names, status):
            return update.merge({}, {}, {"1": ("A", names, status)})["1"].get("onlineOnly", False)
        self.assertTrue(one(["VAC", "PunkBuster"], "Running"))
        self.assertTrue(one(["PunkBuster"], "Broken"))
        self.assertTrue(one([], "Supported"))
        self.assertFalse(one([], "Broken"))
        self.assertFalse(one(["Tavern"], "Denied"))
        self.assertFalse(one(["VAC", "BattlEye"], "Supported"))

    def test_one_name_however_it_is_written(self):
        names = ["VAC (Valve Anti-Cheat)", "Anti-Cheat Expert (ACE)", "RedKard (1047 Games)", "Unknown (Custom)", "EasyAntiCheat", "Server-side: the game uploads your run and our server drives it again"]
        self.assertEqual([update.named(n) for n in names], ["VAC", "Anti-Cheat Expert", "RedKard", None, "Easy Anti-Cheat", None])
        self.assertEqual(update.merge({"1": {"name": "A", "antiCheat": ["IRONSHIELD"], "online": True, "hard": True}}, {}, {"1": ("A", ["IronShield"], "Running")})["1"]["antiCheat"], ["IRONSHIELD"])

    def test_an_overlay_is_not_an_anticheat(self):
        self.assertEqual(update.community([{"name": "A", "status": "Denied", "anticheats": ["PlayStation Overlay"], "storeIds": {"steam": "1"}}]), {})

    def test_the_file_can_be_read_back(self):
        with tempfile.TemporaryDirectory() as folder:
            path = pathlib.Path(folder, "games.json")
            data = {"version": 1, "updated": "x", "games": {"1": {"name": "Pokémon", "denuvo": True}, "2": {"antiCheat": []}}}
            update.write(path, data)
            self.assertEqual(json.loads(path.read_text("utf8")), data)


if __name__ == "__main__":
    unittest.main()
