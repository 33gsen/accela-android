"""Offline tests for `accela-engine info` and the Goldberg refresh used by game updates.

Run: python3 engine/tests/test_pics.py
fixtures/pics_raw.json is a trimmed real AccelaPics answer (public Steam metadata only).
"""
import contextlib
import io
import json
import os
import sys
import tempfile
import unittest
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "build", "files", "engine"))
sys.dont_write_bytecode = True

from accela_engine import cli, goldberg, hubcap, pics  # noqa: E402
from accela_engine.errors import EngineError  # noqa: E402

with open(os.path.join(HERE, "fixtures", "pics_raw.json"), encoding="utf-8") as fh:
    RAW = json.load(fh)


def depot(app, depot_id):
    return next(d for d in app["depots"] if d["id"] == depot_id)


class Normalize(unittest.TestCase):
    def test_hollow_knight(self):
        apps, errors = pics.normalize_response(["367520"], RAW)
        self.assertEqual(errors, {})
        app = apps["367520"]
        self.assertEqual((app["name"], app["buildid"], app["branch"]), ("Hollow Knight", "22529139", "public"))
        self.assertEqual((app["time_updated"], app["time_build_updated"]), (1774597047, 1774595114))
        win = depot(app, "367521")
        self.assertEqual(win["oslist"], ["windows"])
        self.assertEqual(win["manifest"], {"gid": "257781644874438846", "size": 5231995691, "download": 1091282960})

    def test_language_dlc_and_shared_depots(self):
        app = pics.normalize_response(["1091500"], RAW)[0]["1091500"]
        self.assertEqual(depot(app, "1091502")["language"], "polish")
        self.assertEqual(depot(app, "2060310")["dlcappid"], "2060310")
        shared = depot(app, "228988")
        self.assertEqual((shared["depotfromapp"], shared["sharedinstall"], shared["manifest"]), ("228980", True, None))
        self.assertNotIn("workshopdepot", [d["id"] for d in app["depots"]])

    def test_every_requested_app_is_answered_once(self):
        ids = ["1002300", "999999999", "42"]
        apps, errors = pics.normalize_response(ids, RAW)
        self.assertEqual(sorted(list(apps) + list(errors)), sorted(ids))
        self.assertEqual(errors["999999999"]["code"], "E_APPINFO")
        self.assertEqual(errors["42"]["code"], "E_STEAM")

    def test_incomplete_answer_is_not_reported_as_unknown_app(self):
        _, errors = pics.normalize_response(["5"], {"complete": False, "unknown": ["5"], "apps": {}})
        self.assertEqual(errors["5"]["code"], "E_STEAM")

    def test_private_app(self):
        app, err = pics.normalize_app("1", {"missing_token": True, "kv": {}})
        self.assertIsNone(app)
        self.assertIn("private", err["message"])

    def test_branch_fallback_skips_password_branches(self):
        raw = {"kv": {"common": {"name": "X"}, "depots": {
            "branches": {"old": {"buildid": "5", "timeupdated": "10"},
                         "beta": {"buildid": "7", "timeupdated": "20"},
                         "secret": {"buildid": "9", "timeupdated": "99", "pwdrequired": "1"}},
            "11": {"manifests": {"beta": {"gid": "123", "size": "4"}}},
        }}}
        app, _ = pics.normalize_app("1", raw)
        self.assertEqual((app["branch"], app["buildid"]), ("beta", "7"))
        self.assertEqual(app["depots"][0]["manifest"], {"gid": "123", "size": 4, "download": None})

    def test_dlc_kept_in_an_app_of_its_own_joins_the_game(self):
        def files(gid, **config):
            return {"config": config, "manifests": {"public": {"gid": gid, "size": "9", "download": "4"}}}
        game = {"dlc": ["20", "30", "40", "50"], "kv": {"common": {"name": "G"}, "depots": {
            "branches": {"public": {"buildid": "1"}}, "11": files("1"), "21": {**files("2"), "dlcappid": "20"}}}}
        dlc = {
            "20": {"kv": {"common": {"name": "Old"}, "depots": {"21": files("99")}}},
            "30": {"kv": {"common": {"name": "New"}, "depots": {
                "branches": {"public": {"buildid": "3"}}, "31": files("3", oslist="windows"), "32": files("4", oslist="linux"),
                "33": {"config": {}}, "34": {**files("5"), "sharedinstall": "1"}, "35": {**files("6"), "depotfromapp": "10"}}}},
            "40": {"kv": {"common": {"name": "Only a licence"}}},
        }
        raw = {"apps": {"10": game}, "dlc": dlc}
        app = pics.normalize_response(["10"], raw)[0]["10"]
        self.assertEqual([d["id"] for d in app["depots"]], ["11", "21", "31", "32"])
        self.assertEqual(depot(app, "21")["manifest"]["gid"], "2")
        self.assertEqual([(d["name"], d["dlcappid"], d["oslist"]) for d in app["depots"][2:]],
                         [("New", "30", ["windows"]), ("New", "30", ["linux"])])

    def test_dlc_answer_may_be_missing_or_strange(self):
        for listed, dlc in ((["20"], None), (["20"], {"20": None}), (["20"], {"20": {"kv": {"depots": "x"}}}), ("20", "x"), (7, {}), ({"0": "20"}, {})):
            raw = {"apps": {"10": {"dlc": listed, "kv": {"common": {"name": "G"}, "depots": {"11": {}}}}}, "dlc": dlc}
            self.assertEqual([d["id"] for d in pics.normalize_response(["10"], raw)[0]["10"]["depots"]], ["11"])

    def test_tolerates_garbage(self):
        raw = {"kv": {"common": {"name": {"x": 1}}, "depots": {
            "branches": "nope", "10": None, "11": {"config": "x", "manifests": {"public": "777"}},
            "12": {"manifests": {"public": {"gid": "0"}}}}}}
        app, err = pics.normalize_app("1", raw)
        self.assertIsNone(err)
        self.assertIsNone(app["buildid"])
        self.assertEqual([d["id"] for d in app["depots"]], ["11", "12"])
        self.assertEqual(app["depots"][0]["manifest"]["gid"], "777")
        self.assertIsNone(app["depots"][1]["manifest"])


class Lua(unittest.TestCase):
    KEY = "ab" * 32
    TEXT = """-- 10's Lua and Manifest Created by Hubcap Manifest
-- Game
-- MAIN APPLICATION
addappid(10, 1, "%(k)s") -- Game
-- MAIN APP DEPOTS
addappid(11, 1, "%(k)s") -- Game Content
-- SHARED DEPOTS (from other apps)
addappid(12, 1, "%(k)s") -- Redist
-- DLCS WITH DEDICATED DEPOTS
-- First (AppID: 20)
addappid(20)
addappid(21, 1, "%(k)s") -- First - DLC
-- addappid(22, 1, "MISSING_KEY") -- First - da_DK (no key available)
-- Second (Deluxe) (AppID: 30)
addappid(31, 1, "%(k)s") -- Second
-- DLCS WITHOUT DEDICATED DEPOTS
addappid(41, 1, "%(k)s") -- Odd
""" % {"k": KEY}

    def package(self, tmp):
        path = os.path.join(tmp, "a.zip")
        with zipfile.ZipFile(path, "w") as zf:
            zf.writestr("10.lua", self.TEXT)
            for depot_id in ("11", "12", "21", "31", "41"):
                zf.writestr("%s_77.manifest" % depot_id, b"")
        return hubcap.load_zip(path, parse_manifests=False)

    def test_sections_tell_whose_a_depot_is(self):
        depots = hubcap.parse_lua_text(self.TEXT)["depots"]
        self.assertEqual({k: d["dlcappid"] for k, d in depots.items()},
                         {"11": None, "12": None, "21": "20", "22": "20", "31": "30", "41": None})

    def test_content_without_a_key_is_listed_and_never_downloaded(self):
        with tempfile.TemporaryDirectory() as tmp:
            info = self.package(tmp)
        listed = {d["id"]: (d["has_key"], d["available"], d["dlcappid"]) for d in info.to_listing()["depots"]}
        self.assertEqual((listed["21"], listed["22"]), ((True, True, "20"), (False, False, "20")))
        self.assertNotIn("MISSING_KEY", json.dumps(info.to_listing()))


class Query(unittest.TestCase):
    def test_appid_arguments(self):
        self.assertEqual(pics.parse_appids(["1,2", "2", " 3 "]), ["1", "2", "3"])
        for bad in ([], ["abc"], ["0"], ["-1"], ["99999999999"], ["1;rm"]):
            with self.assertRaises(EngineError) as ctx:
                pics.parse_appids(bad)
            self.assertEqual(ctx.exception.code, "E_USAGE")

    def test_retries_once_without_cached_servers(self):
        calls = []

        def runner(ids, timeout, cache):
            calls.append(cache)
            if len(calls) == 1:
                raise EngineError("E_STEAM", "could not connect")
            return RAW

        apps, _ = pics.query(["367520"], runner=runner)
        self.assertIn("367520", apps)
        self.assertIsNotNone(calls[0])
        self.assertIsNone(calls[1])

    def test_total_failure_raises(self):
        def runner(ids, timeout, cache):
            raise EngineError("E_STEAM", "offline")

        with self.assertRaises(EngineError) as ctx:
            pics.query(["1"], runner=runner)
        self.assertEqual((ctx.exception.code, ctx.exception.exit_code), ("E_STEAM", 5))

    def test_one_failing_batch_keeps_the_others(self):
        ids = [str(i) for i in range(1, 101)] + ["367520"]

        def runner(chunk, timeout, cache):
            if "367520" not in chunk:
                raise EngineError("E_STEAM", "offline")
            return RAW

        apps, errors = pics.query(ids, runner=runner)
        self.assertEqual((list(apps), len(errors)), (["367520"], 100))

    def _cli(self, argv):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = cli.main(argv)
        return code, json.loads(out.getvalue())

    def test_cli_prints_pure_json(self):
        original, pics._run_helper = pics._run_helper, lambda ids, t, c: RAW
        try:
            code, data = self._cli(["info", "367520", "--appids", "999999999"])
        finally:
            pics._run_helper = original
        self.assertEqual((code, data["ok"]), (0, True))
        self.assertEqual((list(data["apps"]), list(data["errors"])), (["367520"], ["999999999"]))

    def test_cli_usage_error(self):
        code, data = self._cli(["info", "nope"])
        self.assertEqual((code, data["ok"], data["error"]["code"]), (2, False, "E_USAGE"))


class GoldbergRefresh(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.gold = os.path.join(self.tmp.name, "gold")
        self.game = os.path.join(self.tmp.name, "game")
        os.makedirs(self.game)
        for rel in ("windows/steam_api.dll", "windows/steam_api64.dll",
                    "linux/libsteam_api.so", "linux/libsteam_api64.so", "steam_settings/a.ini"):
            self.write(os.path.join(self.gold, rel), "goldberg " + rel)

    def write(self, path, text):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w") as fh:
            fh.write(text)

    def read(self, name):
        with open(os.path.join(self.game, name)) as fh:
            return fh.read()

    def test_update_replaces_stale_backup_and_reapplies(self):
        dll = os.path.join(self.game, "steam_api64.dll")
        self.write(dll, "steam v1")
        goldberg.apply_goldberg(self.game, "1", self.gold)
        self.write(dll, "steam v2")  # what a depot update does
        goldberg.apply_goldberg(self.game, "1", self.gold, refresh_originals=True)
        self.assertEqual(self.read("steam_api64.dll"), "goldberg windows/steam_api64.dll")
        self.assertEqual(self.read("steam_api64.dll.valve"), "steam v2")

    def test_reapplying_never_backs_up_goldberg_itself(self):
        self.write(os.path.join(self.game, "steam_api64.dll"), "steam v1")
        for _ in range(3):
            goldberg.apply_goldberg(self.game, "1", self.gold, refresh_originals=True)
        self.assertEqual(self.read("steam_api64.dll.valve"), "steam v1")


if __name__ == "__main__":
    unittest.main()
