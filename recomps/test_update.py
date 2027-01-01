import json
import unittest

import update


def asset(name, downloads=1, size=10, digest="sha256:aa"):
    return {"name": name, "size": size, "downloadCount": downloads, "downloadUrl": "https://x/" + name, "digest": digest}


def release(tag, *assets, date="2026-01-01T00:00:00Z", test=False, draft=False):
    return {"tagName": tag, "isPrerelease": test, "isDraft": draft, "publishedAt": date, "releaseAssets": {"nodes": list(assets)}}


def repo(name, *releases, stars=5, archived=False):
    return {"nameWithOwner": name, "stargazerCount": stars, "isArchived": archived, "releases": {"nodes": list(releases)}}


def seed(name, app=1, needs="windows", **more):
    return {"appid": app, "game": "Game", "name": name, "repo": name, "needs": needs, **more}


class UpdateTest(unittest.TestCase):
    def test_picks_the_arm64_apk(self):
        found = update.pick_apk([asset("a-x86_64.apk", 99), asset("a-universal.apk", 50), asset("a-arm64-v8a.apk"), asset("a-armeabi-v7a.apk", 80)])
        self.assertEqual("a-arm64-v8a.apk", found["name"])

    def test_no_apk_for_this_cpu(self):
        self.assertIsNone(update.pick_apk([asset("a-x86.apk")]))

    def test_pattern_tells_two_games_apart(self):
        both = [asset("Sam-TFE.apk", 9), asset("Sam-TSE.apk")]
        self.assertEqual("Sam-TSE.apk", update.pick_apk(both, r"(?i)TSE.*\.apk$")["name"])

    def test_newest_finished_release_wins_over_a_test_one(self):
        r = repo("a/b", release("old", asset("a.apk"), date="2025-01-01T00:00:00Z"), release("beta", asset("a.apk"), date="2026-03-01T00:00:00Z", test=True),
                 release("new", asset("a.apk"), date="2026-02-01T00:00:00Z"), release("empty", date="2026-04-01T00:00:00Z"))
        self.assertEqual("new", update.pick_release(r)[0]["tagName"])

    def test_downloads_add_up_across_releases(self):
        r = repo("a/b", release("2", asset("a.apk", 3)), release("1", asset("a.apk", 4), asset("patch.zip", 100)))
        self.assertEqual(7, update.entry(seed("a/b"), r)["downloads"])

    def test_answers_with_holes_do_not_count(self):
        self.assertTrue(update.whole(repo("a/b", release("1", asset("a.apk")))))
        for broken in (None, {"releases": None}, repo("a/b", None), repo("a/b", {**release("1"), "releaseAssets": None}), repo("a/b", release("1", None))):
            self.assertFalse(update.whole(broken))

    def test_a_silent_project_keeps_what_was_known(self):
        known = {"1": {"name": "Game", "versions": [{"repo": "A/B", "needs": "windows", "downloads": 9, "version": "old"}]}}
        games, lost = update.build([seed("a/b")], {}, known)
        self.assertEqual(("old", []), (games["1"]["versions"][0]["version"], lost))

    def test_a_project_that_took_its_apk_down_leaves(self):
        known = {"1": {"name": "Game", "versions": [{"repo": "a/b", "needs": "windows", "downloads": 9}]}}
        self.assertEqual(({}, ["a/b"]), update.build([seed("a/b")], {"a/b": repo("a/b", release("1"))}, known))

    def test_versions_accela_can_complete_come_first(self):
        many = {"a/switch": repo("a/switch", release("1", asset("a.apk", 900))), "a/small": repo("a/small", release("1", asset("a.apk", 2))),
                "a/big": repo("a/big", release("1", asset("a.apk", 50)))}
        games, _ = update.build([seed("a/switch", needs="console:switch"), seed("a/small"), seed("a/big")], many, {})
        self.assertEqual(["a/big", "a/small", "a/switch"], [v["repo"] for v in games["1"]["versions"]])

    def test_a_steam_sign_in_is_less_trouble_than_a_console_copy(self):
        many = {n: repo(n, release("1", asset("a.apk", d))) for n, d in (("a/switch", 900), ("a/login", 5), ("a/pc", 1))}
        games, _ = update.build([seed("a/switch", needs="console:switch"), seed("a/login", needs="account"), seed("a/pc")], many, {})
        self.assertEqual(["a/pc", "a/login", "a/switch"], [v["repo"] for v in games["1"]["versions"]])

    def test_what_is_left_to_the_person_goes_along_and_comes_after_a_sign_in(self):
        also = {"en": "Get the mod.", "pt": "Pegue o mod."}
        many = {n: repo(n, release("1", asset("a.apk", d))) for n, d in (("a/mod", 900), ("a/login", 5), ("a/pc", 1))}
        games, _ = update.build([seed("a/mod", also=also), seed("a/login", needs="account"), seed("a/pc")], many, {})
        self.assertEqual(["a/pc", "a/login", "a/mod"], [v["repo"] for v in games["1"]["versions"]])
        self.assertEqual(also, games["1"]["versions"][2]["also"])

    def test_the_hand_over_goes_along_with_the_package_filled_in(self):
        made = update.entry(seed("a/b", package="com.x", take={"as": "hand", "to": "Android/data/{package}/files"}, clean=True),
                            repo("a/b", release("1", asset("a.apk"))))
        self.assertEqual(("Android/data/com.x/files", True), (made["take"]["to"], made["clean"]))

    def test_what_is_different_about_a_version_goes_along(self):
        line = {"en": "Bigger cards", "pt": "Cartas maiores"}
        self.assertEqual(line, update.entry(seed("a/b", line=line), repo("a/b", release("1", asset("a.apk"))))["line"])

    def test_every_game_with_a_choice_says_what_is_different_in_both_languages(self):
        for game in [g for name in ("recomps.json", "others.json") for g in update.known(update.HERE / name).values()]:
            for v in game["versions"] if len(game["versions"]) > 1 else []:
                self.assertTrue(v.get("line", {}).get("en") and v["line"].get("pt"), v["repo"])

    def test_games_outside_steam_bring_their_art_along(self):
        about = {"x-b": {"art": {"cover": "https://x/c.png"}, "tags": [{"en": "Racing", "pt": "Corrida"}]}}
        many = {n: repo(n, release("1", asset("a.apk"))) for n in ("a/a", "a/b")}
        games, _ = update.build([seed("a/b", app="x-b", needs="console:n64", wants={"en": "US", "pt": "americana"}), seed("a/a", app="x-a", needs="none")], many, {}, about)
        self.assertEqual(["x-a", "x-b"], list(games))
        self.assertEqual(about["x-b"]["art"], games["x-b"]["art"])
        self.assertEqual("US", games["x-b"]["versions"][0]["wants"]["en"])

    def test_the_file_is_one_game_per_line_and_reads_back(self):
        games = {"10": {"name": "Ação", "versions": []}, "x-a": {"name": "B", "versions": []}}
        text = update.text(games, "2027-01-01T10:00Z")
        self.assertEqual({"schema": 1, "updated": "2027-01-01T10:00Z", "games": games}, json.loads(text))
        self.assertEqual(4, text.count("\n"))

    def test_accela_1_8_0_can_still_read_the_steam_list(self):
        self.assertLess((update.HERE / "recomps.json").stat().st_size, update.OLD_APP_LIMIT)


if __name__ == "__main__":
    unittest.main()
