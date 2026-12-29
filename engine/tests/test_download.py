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

from accela_engine import downloader, manifestinfo  # noqa: E402

FATAL = "Download failed to due to an unhandled exception: "
TRACE = ["   at Some.Frame%d()" % i for i in range(20)]
SPACE = [FATAL + "No space left on device : '/sdcard/Games/Pc/G/a.pak'", "Unhandled exception. System.IO.IOException: No space left on device"] + TRACE
SESSION = [FATAL + "Exception of type 'SteamKit2.AsyncJobFailedException' was thrown.", "Lost connection to Steam. Reconnecting"] + TRACE
LOCKED = [FATAL + "The process cannot access the file '/x/a' because it is being used by another process."] + TRACE
DENIED = [FATAL + "Access to the path '/x/www/fonts' is denied.", "Unhandled exception. System.UnauthorizedAccessException"] + TRACE
STATE = [FATAL + "Attempted to read past the end of the stream.", "   at DepotDownloader.DepotConfigStore.LoadFromFile(String filename)"] + TRACE
OFFLINE = ["Connection to Steam failed. Trying again (#10)...", "Could not connect to Steam after 10 tries", "Error: InitializeSteam failed"]
ABRT = -signal.SIGABRT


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
        for lines, cause in ((SPACE, "space"), (SESSION, "connection"), (LOCKED, "locked"), (DENIED, "denied"), (STATE, "state")):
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
        for cause in ("space", "denied", "refused", None):
            self.assertIsNone(downloader.retry_delay(cause, 1))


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
        """One (exit code, output lines) per run; the last one repeats."""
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
for line in lines: print(line, flush=True)
if code == "hang": time.sleep(60)
if code < 0: os.kill(os.getpid(), -code)
sys.exit(code)
""" % (sys.executable, self.runs, self.runs, self.runs, plan))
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


if __name__ == "__main__":
    unittest.main()
