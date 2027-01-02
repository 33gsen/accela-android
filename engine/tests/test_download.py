"""Offline tests for how a download stops, recovers and explains itself.

Run: python3 engine/tests/test_download.py
A fake `dotnet` stands in for DepotDownloader; its outputs are the ones seen while reproducing
"exit code -6" with the real one (disk full, dropped session, files in use, damaged state file).
"""
import json
import os
import signal
import struct
import subprocess
import sys
import tempfile
import unittest
import zipfile
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
ENGINE = os.path.join(HERE, "..", "build", "files", "engine")
sys.path.insert(0, ENGINE)
sys.dont_write_bytecode = True

from accela_engine import config, downloader, manifestinfo  # noqa: E402

FATAL = "Download failed to due to an unhandled exception: "
TRACE = ["   at Some.Frame%d()" % i for i in range(20)]
SPACE = [FATAL + "No space left on device : '/sdcard/Games/Pc/G/a.pak'", "Unhandled exception. System.IO.IOException: No space left on device"] + TRACE
SESSION = [FATAL + "Exception of type 'SteamKit2.AsyncJobFailedException' was thrown.", "Lost connection to Steam. Reconnecting"] + TRACE
LOCKED = [FATAL + "The process cannot access the file '/x/a' because it is being used by another process."] + TRACE
DENIED = [FATAL + "Access to the path '/x/www/fonts' is denied.", "Unhandled exception. System.UnauthorizedAccessException"] + TRACE
STATE = [FATAL + "Attempted to read past the end of the stream.", "   at DepotDownloader.DepotConfigStore.LoadFromFile(String filename)"] + TRACE
OFFLINE = ["Connection to Steam failed. Trying again (#10)...", "Could not connect to Steam after 10 tries", "Error: InitializeSteam failed"]
TOO_LARGE = [FATAL + "Specified file length was too large for the file system. (Parameter 'value')"] + TRACE
ABRT = -signal.SIGABRT


def bad_chunk(n, why="Padding is invalid and cannot be removed."):
    return "Encountered unexpected error downloading chunk %040x: %s" % (n, why)


def varint(n):
    out = b""
    while True:
        out += bytes([(n & 127) | (128 if n > 127 else 0)])
        n >>= 7
        if not n:
            return out


def field(number, value):
    if isinstance(value, bytes):
        return varint(number << 3 | 2) + varint(len(value)) + value
    return varint(number << 3) + varint(value)


def manifest(files, encrypted=False):
    payload = b"".join(field(1, field(1, name.encode()) + field(2, size)) for name, size in files.items())
    metadata = field(1, 2) + (field(4, 1) if encrypted else b"")
    return struct.pack("<II", 0x71F617D0, len(payload)) + payload + struct.pack("<II", 0x1F4812BE, len(metadata)) + metadata


class Causes(unittest.TestCase):
    def test_same_exit_code_different_reasons(self):
        for lines, cause in ((SPACE, "space"), (SESSION, "connection"), (LOCKED, "locked"), (DENIED, "denied"), (STATE, "state"), (TOO_LARGE, "filesize")):
            found, reason = downloader.failure_cause(lines, ABRT)
            self.assertEqual(found, cause)
            # The stack trace used to push it out of the lines that were looked at.
            self.assertTrue(reason.startswith(FATAL.strip()), reason)

    def test_no_connection_from_the_start(self):
        self.assertEqual(downloader.failure_cause(OFFLINE, 1), ("offline", "Error: InitializeSteam failed"))
        self.assertIsNone(downloader.retry_delay("offline", 1), "it already tried ten times")

    def test_unknown_reasons_stay_unknown(self):
        self.assertEqual(downloader.failure_cause([FATAL + "Something new"], ABRT), (None, FATAL + "Something new"))
        self.assertEqual(downloader.failure_cause(["Connecting to Steam3... Done!"], ABRT), ("crash", None))
        self.assertEqual(downloader.failure_cause(["Connecting to Steam3... Done!"], -signal.SIGKILL), (None, None))

    def test_chunk_errors_it_recovered_from_are_not_the_reason(self):
        lines = ["Encountered unexpected error downloading chunk ab: Resource temporarily unavailable (host:443)"] + SPACE
        self.assertEqual(downloader.failure_cause(lines, ABRT)[0], "space")

    def test_only_what_can_change_is_tried_again(self):
        self.assertEqual([downloader.retry_delay("connection", n) for n in (1, 2, 3)], [3, 10, None])
        for cause in ("space", "denied", "refused", "filesize", "key", None):
            self.assertIsNone(downloader.retry_delay(cause, 1))


class WrongKey(unittest.TestCase):
    """The messages are the ones SteamKit gives for each way a decrypted chunk can be garbage."""

    def lines_until_hopeless(self, lines):
        watch = downloader.ChunkWatch()
        return next((i for i, line in enumerate(lines, 1) if watch.hopeless(line)), None)

    def test_the_same_chunk_again_and_again(self):
        self.assertEqual(self.lines_until_hopeless([bad_chunk(1)] * 100), downloader.BAD_CHUNK_TRIES)

    def test_every_chunk_from_the_start(self):
        self.assertEqual(self.lines_until_hopeless(bad_chunk(n) for n in range(100)), downloader.BAD_CHUNKS_AT_START)

    def test_every_way_of_failing_counts(self):
        reasons = ["Padding is invalid and cannot be removed.", "The input data is not a complete block.",
                   "Unexpected depot chunk compression (first four bytes are 0A1B2C3D).", "Expecting VZstdFooter at end of stream",
                   "CRC does not match decompressed data. VZip data may be corrupted.", "Failed to decompress Zstd (expected 9 bytes, got 0).",
                   "Processed data checksum is incorrect! Downloaded depot chunk is corrupt or invalid/wrong depot key?"]
        for why in reasons:
            self.assertEqual(self.lines_until_hopeless([bad_chunk(1, why)] * 100), downloader.BAD_CHUNK_TRIES, why)

    def test_a_key_that_works_survives_a_few_damaged_chunks(self):
        lines = [" 10.00% /x/a.pak"] + [bad_chunk(n) for n in range(40)]
        self.assertIsNone(self.lines_until_hopeless(lines))

    def test_the_network_may_fail_for_as_long_as_it_wants(self):
        for why in ("Resource temporarily unavailable (host:443)", "The SSL connection could not be established, see inner exception."):
            self.assertIsNone(self.lines_until_hopeless([bad_chunk(1, why)] * 5000), why)
        self.assertIsNone(self.lines_until_hopeless(["Connection timeout downloading chunk %040x" % 1] * 5000))


class Manifest(unittest.TestCase):
    def test_tells_when_names_are_encrypted(self):
        for encrypted in (False, True):
            files, meta = manifestinfo.parse_manifest_bytes(manifest({"a\\b.txt": 5}, encrypted))
            self.assertEqual((files[0]["name"], files[0]["size"], meta["names_encrypted"]), ("a\\b.txt", 5, encrypted))


class Download(unittest.TestCase):
    """Runs the real command line of the engine with a fake downloader."""

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = tmp.name
        self.dest = os.path.join(self.root, "Game")
        self.runs = os.path.join(self.root, "runs")
        os.makedirs(os.path.join(self.root, "dotnet"))
        os.makedirs(os.path.join(self.root, "tmp"))
        self.make_zip({"Data\\big.pak": 4096, "game.exe": 100})

    def make_zip(self, files, encrypted=False):
        self.zip = os.path.join(self.root, "10.zip")
        with zipfile.ZipFile(self.zip, "w") as zf:
            zf.writestr("10.lua", 'addappid(10)\naddappid(11,1,"%s")\nsetManifestid(11,"77",4196)\n' % ("ab" * 32))
            zf.writestr("11_77.manifest", manifest(files, encrypted))

    def fake(self, *runs):
        """One (exit code, output lines) per run; the last one repeats. A number is a pause in seconds, [n] writes n bytes of a file."""
        plan = os.path.join(self.root, "plan.json")
        with open(plan, "w") as fh:
            json.dump(runs, fh)
        path = os.path.join(self.root, "dotnet", "dotnet")
        with open(path, "w") as fh:
            fh.write("""#!%s
import json, os, sys, time
n = len(open(%r).readlines()) if os.path.exists(%r) else 0
with open(%r, "a") as f: f.write("%%d\\n" %% os.getpid())
plan = json.load(open(%r))
code, lines = plan[min(n, len(plan) - 1)]
for line in lines:
    if isinstance(line, float): time.sleep(line)
    elif isinstance(line, list): open(%r, "ab", 0).write(bytes(line[0]))
    else: print(line, flush=True)
if code == "hang": time.sleep(60)
while code == "loop":
    for line in lines: print(line, flush=True)
if code < 0: os.kill(os.getpid(), -code)
sys.exit(code)
""" % (sys.executable, self.runs, self.runs, self.runs, plan, os.path.join(self.root, "content")))
        os.chmod(path, 0o755)

    def start(self):
        env = dict(os.environ, ACCELA_HOME=self.root, DOTNET_ROOT=os.path.join(self.root, "dotnet"),
                   TMPDIR=os.path.join(self.root, "tmp"), PYTHONDONTWRITEBYTECODE="1")
        # Short waits: how long they are is covered above.
        code = ("import sys; sys.path.insert(0, %r); from accela_engine import cli, downloader; "
                "downloader.RETRY_DELAYS = {k: tuple(0.1 for _ in v) for k, v in downloader.RETRY_DELAYS.items()}; "
                "sys.exit(cli.main(sys.argv[1:]))" % ENGINE)
        return subprocess.Popen(
            [sys.executable, "-c", code, "download", "--zip", self.zip, "--appid", "10", "--depot", "11",
             "--dest", self.dest, "--no-steamless", "--no-goldberg"],
            env=env, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)

    def run_it(self):
        proc = self.start()
        out, _ = proc.communicate(timeout=30)
        last = out.strip().splitlines()[-1]
        kind, _, payload = last.partition(" ")
        return kind, json.loads(payload), out

    def count(self):
        if not os.path.exists(self.runs):
            return 0
        with open(self.runs) as fh:
            return len(fh.readlines())

    OK = (0, ["Depot 11 - Downloaded 10 bytes (4196 bytes uncompressed)", "Total downloaded: 10 bytes (4196 bytes uncompressed) from 1 depots"])

    def at(self, percent, name):
        return "%6.2f%% %s/%s" % (percent, self.dest, name)

    def progress(self, out):
        """(bytes done, total) of every PROGRESS line."""
        rows = [dict(t.split("=", 1) for t in ln.split()[1:]) for ln in out.splitlines() if ln.startswith("PROGRESS ")]
        return [(int(r["bytes_done"]), int(r["bytes_total"])) for r in rows], [int(r["speed"]) for r in rows]

    def test_the_percentage_is_of_the_whole_content(self):
        """As printed by the real one: how much of everything is on disk, beside the file just touched."""
        self.make_zip({"a.pak": 500, "b.pak": 300, "c.pak": 200})
        self.fake((0, [self.at(20.00, "a.pak"), self.at(50.00, "a.pak"),
                       self.at(80.00, "b.pak"), self.at(90.00, "not-in-the-list")] + self.OK[1]))
        rows, _ = self.progress(self.run_it()[2])
        self.assertEqual(rows, [(0, 1000), (200, 1000), (500, 1000), (800, 1000), (900, 1000), (1000, 1000), (1000, 1000)])

    def test_a_new_attempt_does_not_go_back(self):
        self.make_zip({"a.pak": 1000})
        self.fake((ABRT, [self.at(60.00, "a.pak")] + SESSION),
                  (0, [self.at(10.00, "a.pak"), self.at(70.00, "a.pak")] + self.OK[1]))
        rows, _ = self.progress(self.run_it()[2])
        done = [b for b, _ in rows]
        self.assertEqual(done, sorted(done))
        self.assertIn(700, done)

    def test_what_was_already_there_is_not_speed_and_the_size_is_the_games(self):
        self.make_zip({"a.pak": 1 << 30})
        self.fake((0, [self.at(100.00, "a.pak"), "Depot 11 - Downloaded 0 bytes (0 bytes uncompressed)"]))
        kind, payload, out = self.run_it()
        rows, speeds = self.progress(out)
        self.assertEqual((kind, payload["total_downloaded_bytes"], payload["total_size_bytes"]), ("DONE", 0, 1 << 30))
        self.assertEqual((rows[-1], set(speeds)), ((1 << 30, 1 << 30), {0}))

    def test_the_speed_is_the_networks_and_recent(self):
        mb = 1 << 20
        speed = downloader.Speed()
        self.assertEqual([speed(300 * mb, 0.0), speed(600 * mb, 0.5)], [0, 0], "too soon to tell")
        speed.restart()  # another file was checked: none of that was downloaded
        self.assertEqual(speed(600 * mb, 1.0), 0)
        self.assertEqual(speed(620 * mb, 3.0), 10 * mb)
        for second in range(4, 31):
            last = speed((620 + 2 * (second - 3)) * mb, float(second))
        self.assertEqual(last, 2 * mb, "the first seconds no longer count")
        self.assertEqual(speed(674 * mb, 60.0), 0, "a stall shows")

    def test_checking_the_files_is_not_downloading(self):
        self.make_zip({"a.pak": 1 << 30})
        lines = []
        for step in range(1, 8):
            lines += ["Validating %s/%d.pak" % (self.dest, step), self.at(step * 10.0, "%d.pak" % step), 0.3]
        self.fake((0, lines))
        speeds = self.progress(self.run_it()[2])[1]
        self.assertEqual(set(speeds), {0})

    def test_a_big_file_moves_before_it_is_complete(self):
        mb = 1 << 20
        self.make_zip({"a.pak": 10 * mb, "big.pak": 90 * mb})
        self.fake((0, [[10 * mb], self.at(10.00, "a.pak"), [20 * mb], 1.2, [20 * mb], 1.2, [50 * mb], self.at(100.00, "big.pak")] + self.OK[1]))
        rows, speeds = self.progress(self.run_it()[2])
        done = [round(b / mb) for b, _ in rows]
        self.assertEqual(done[:5], [0, 10, 30, 50, 100])
        self.assertTrue(all(speeds[2:4]), speeds)

    def test_writing_more_than_the_game_has_never_passes_its_size(self):
        mb = 1 << 20
        self.make_zip({"a.pak": 10 * mb})
        self.fake((0, [[30 * mb], 1.2, self.at(50.00, "a.pak"), 1.2, self.at(100.00, "a.pak")]))
        done = [b for b, _ in self.progress(self.run_it()[2])[0]]
        self.assertEqual((done, max(done)), (sorted(done), 10 * mb))

    def test_files_that_were_there_are_not_speed_while_others_download(self):
        mb = 1 << 20
        self.make_zip({"a.pak": 1000 * mb, "b.pak": 24 * mb})
        self.fake((0, [[2 * mb], 1.2, self.at(97.85, "a.pak"), [2 * mb], 1.2, [2 * mb], 1.2, self.at(100.00, "b.pak")]))
        _, speeds = self.progress(self.run_it()[2])
        self.assertLess(max(speeds), 30 * mb, speeds)

    def test_a_dropped_session_is_tried_again(self):
        self.fake((ABRT, SESSION), self.OK)
        kind, _, out = self.run_it()
        self.assertEqual((kind, self.count()), ("DONE", 2))
        self.assertIn("Trying again (#2)", out)

    def test_it_gives_up_with_the_reason(self):
        self.fake((ABRT, SESSION))
        kind, payload, _ = self.run_it()
        self.assertEqual((kind, payload["code"], self.count()), ("FAILED", "E_DOWNLOAD", 3))
        self.assertEqual({k: payload["details"][k] for k in ("cause", "exit_code", "attempts")},
                         {"cause": "connection", "exit_code": -6, "attempts": 3})
        self.assertIn("(exit code -6): Download failed", payload["message"])

    def test_a_wrong_key_stops_a_downloader_that_never_would(self):
        """Seen with the real one: 6244 of these lines in a minute, not a byte written, no exit."""
        self.fake(("loop", ["Downloading depot 11"] + [bad_chunk(n) for n in range(5)]))
        kind, payload, out = self.run_it()
        self.assertEqual((kind, payload["code"], self.count()), ("FAILED", "E_DOWNLOAD", 1), "one run, no retry")
        self.assertEqual({k: payload["details"][k] for k in ("cause", "attempts", "depot")}, {"cause": "key", "attempts": 1, "depot": "11"})
        self.assertLess(out.count("Padding is invalid"), 60)
        with open(self.runs) as fh, self.assertRaises(ProcessLookupError):
            os.kill(int(fh.readline()), 0)

    def test_a_card_keeps_its_path_all_the_way(self):
        self.dest = os.path.join(self.root, "storage", "1A2B-3C4D", "Games", "Fear & Hunger ação")
        self.fake(self.OK)
        kind, payload, _ = self.run_it()
        self.assertEqual((kind, payload["destination"], os.path.isdir(self.dest)), ("DONE", self.dest, True))

    def test_a_full_disk_is_not_tried_again(self):
        self.fake((ABRT, SPACE))
        kind, payload, _ = self.run_it()
        self.assertEqual((kind, payload["details"]["cause"], self.count()), ("FAILED", "space", 1))
        self.assertIn("No space left on device", payload["message"])

    def test_a_damaged_state_file_is_dropped_once(self):
        state = os.path.join(self.dest, ".DepotDownloader", "depot.config")
        os.makedirs(os.path.dirname(state))
        with open(state, "wb") as fh:
            fh.write(b"\xe3\xe2")
        self.fake((ABRT, STATE), self.OK)
        self.assertEqual((self.run_it()[0], self.count(), os.path.exists(state)), ("DONE", 2, False))

    def test_not_enough_space_stops_before_downloading(self):
        self.make_zip({"huge.pak": 1 << 60})
        self.fake(self.OK)
        kind, payload, _ = self.run_it()
        self.assertEqual((kind, payload["details"]["cause"], self.count()), ("FAILED", "space", 0))
        self.assertGreater(payload["details"]["missing_bytes"], 1 << 59)

    def test_stops_when_nobody_reads_it_any_more(self):
        """What a cancelled job looks like from here: proot swallowed SIGTERM, the app closed the pipe."""
        self.fake(("hang", ["Downloading depot 11"]))
        proc = self.start()
        self.addCleanup(proc.kill)
        for line in proc.stdout:
            if "Downloading depot 11" in line:
                break
        with open(self.runs) as fh:
            child = int(fh.readline())
        proc.stdout.close()
        proc.wait(timeout=10)  # the code is lost with the pipe
        with self.assertRaises(ProcessLookupError):
            os.kill(child, 0)


class Space(unittest.TestCase):
    PLAN = {"depots": [{"id": "1"}, {"id": "2"}]}

    def missing(self, dest, free, files, encrypted=False):
        data = {str(i + 1): {"sizes": {k.lower(): v for k, v in f.items()}, "names": {k.lower(): k for k in f},
                             "names_encrypted": encrypted} for i, f in enumerate(files)}
        stat = mock.Mock(f_bavail=free, f_frsize=1)
        with mock.patch.object(downloader.os, "statvfs", return_value=stat):
            return downloader.missing_space(dest, self.PLAN, data)

    def test_counts_what_is_really_on_disk(self):
        mb = 1024 * 1024
        margin = downloader.SPACE_MARGIN
        with tempfile.TemporaryDirectory() as dest:
            files = [{"Data/A.pak": 8 * mb}, {"b.pak": 4 * mb}]
            self.assertEqual(self.missing(dest, 12 * mb + margin, files), 0)
            self.assertEqual(self.missing(dest, 10 * mb + margin, files), 2 * mb)
            os.makedirs(os.path.join(dest, "Data"))
            with open(os.path.join(dest, "Data", "A.pak"), "wb") as fh:
                fh.write(os.urandom(8 * mb))
                fh.flush()
                os.fsync(fh.fileno())
            self.assertLessEqual(self.missing(dest, 4 * mb + margin, files), 64 * 1024)
            # Only pre-allocated by an earlier try: nothing is written yet.
            with open(os.path.join(dest, "b.pak"), "wb") as fh:
                fh.truncate(4 * mb)
            self.assertGreaterEqual(self.missing(dest, margin, files), 4 * mb)

    def test_a_file_in_two_parts_of_the_game_counts_once(self):
        with tempfile.TemporaryDirectory() as dest:
            self.assertEqual(self.missing(dest, downloader.SPACE_MARGIN + 100, [{"a": 100}, {"a": 100}]), 0)

    def test_a_complete_game_needs_nothing(self):
        with tempfile.TemporaryDirectory() as dest:
            with open(os.path.join(dest, "a"), "wb") as fh:
                fh.write(b"x" * 100)
                fh.flush()
                os.fsync(fh.fileno())
            blocks = os.stat(os.path.join(dest, "a")).st_blocks * 512
            if blocks < 100:
                self.skipTest("small files take no blocks here")
            self.assertEqual(self.missing(dest, 0, [{"a": 100}, {}]), 0)

    def test_unreadable_names_never_block_an_existing_game(self):
        with tempfile.TemporaryDirectory() as dest:
            self.assertGreater(self.missing(dest, 0, [{"xx": 100}, {}], encrypted=True), 0)
            open(os.path.join(dest, "game.exe"), "w").close()
            self.assertEqual(self.missing(dest, 0, [{"xx": 100}, {}], encrypted=True), 0)


class ProxyEnvTest(unittest.TestCase):
    """What the .NET programs inherit from the app about the network's proxy."""

    KEYS = ("http_proxy", "https_proxy", "all_proxy", "no_proxy")

    def env(self, **given):
        with mock.patch.dict(os.environ, given, clear=True):
            got = config.child_env()
        return {k: got[k] for k in self.KEYS if k in got}

    def test_none_unless_the_app_found_one(self):
        self.assertEqual(self.env(), {})
        self.assertEqual(self.env(ACCELA_PROXY=""), {})
        self.assertEqual(self.env(ACCELA_PROXY="socks5://10.0.0.1:1080"), {})
        self.assertEqual(self.env(ACCELA_NO_PROXY=".corp"), {})
        # Whatever the host had set isn't the app's word.
        self.assertEqual(self.env(https_proxy="http://10.0.0.9:1"), {})

    def test_every_kind_of_connection_gets_it(self):
        proxy = "http://10.0.0.1:3128"
        self.assertEqual(self.env(ACCELA_PROXY=proxy), {k: proxy for k in self.KEYS[:3]})
        self.assertEqual(self.env(ACCELA_PROXY=proxy, ACCELA_NO_PROXY=".corp,intranet")["no_proxy"], ".corp,intranet")


if __name__ == "__main__":
    unittest.main()
