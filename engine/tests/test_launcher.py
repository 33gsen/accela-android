"""Offline tests for the host launcher: what it translates, what it binds, when it refuses to run.

Run: python3 engine/tests/test_launcher.py
Stubs stand in for proot, the root helper, mount and chroot, and a temporary folder for /storage,
so nothing here needs root, a network or an ARM64 device.
"""
import os
import shutil
import subprocess
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
BIN = os.path.join(HERE, "..", "build", "files", "bin")
CARD = "1A2B-3C4D"
USB = "usb_disk.0"


class Launcher(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = tmp.name
        self.files = os.path.join(self.root, "files")
        self.engine = os.path.join(self.files, "engine")
        self.storage = os.path.join(self.root, "storage")
        self.log = os.path.join(self.root, "calls")
        os.makedirs(os.path.join(self.engine, "proot"))
        os.makedirs(os.path.join(self.engine, "rootfs", "etc"))
        for name in ("accela", "run-root.sh", "cleanup-mounts.sh"):
            shutil.copy(os.path.join(BIN, name), self.engine)
        for name in (CARD, USB):
            os.makedirs(os.path.join(self.storage, name))
        # The launcher starts it twice: once for the version, once for the engine.
        self.script(os.path.join(self.engine, "proot", "libproot.so"), """
[ "$1" = --version ] && { echo "proot 5.1.107"; exit 0; }
for a in "$@"; do printf 'proot\\t%s\\n' "$a" >> "$CALLS"; done
""")

    def script(self, path, body):
        with open(path, "w") as fh:
            fh.write("#!/bin/sh\n" + body)
        os.chmod(path, 0o755)

    def run_it(self, *args, **env):
        if os.path.exists(self.log):
            os.unlink(self.log)
        return subprocess.run(
            ["sh", os.path.join(self.engine, "accela"), *args], capture_output=True, text=True, timeout=30,
            env={**os.environ, "ACCELA_APP_FILES_DIR": self.files, "ACCELA_STORAGE_ROOT": self.storage,
                 "ACCELA_ROOT_HELPER": "", "ACCELA_MODE": "proot", "CALLS": self.log, **env})

    def calls(self, name="proot"):
        if not os.path.exists(self.log):
            return []
        with open(self.log) as fh:
            rows = [line.rstrip("\n").split("\t", 1) for line in fh]
        return [value for who, value in rows if who == name]

    def binds(self):
        argv = self.calls()
        return [argv[i + 1] for i, a in enumerate(argv) if a == "-b"]

    def card_binds(self):
        return [b for b in self.binds() if b.startswith(self.storage)]

    def same_path(self, volume):
        path = "%s/%s" % (self.storage, volume)
        return "%s:%s" % (path, path)

    def guest_args(self):
        """What the engine reads: the file named after --args-file, in the shared tmp."""
        argv = self.calls()
        name = os.path.basename(argv[argv.index("--args-file") + 1])
        with open(os.path.join(self.engine, "tmp", name)) as fh:
            return fh.read().splitlines()

    # ---- The primary storage: nothing changes --------------------------------------------------

    def test_primary_storage_and_app_files_as_before(self):
        run = self.run_it("download", "--zip", self.files + "/hubcap_manifests/x y.zip",
                          "--dest", "/storage/emulated/0/Games/Fear & Hunger", "--filelist=/storage/self/primary/l.txt",
                          "--dir", "/storage/self/primary", "--exe", "/sdcard/Games/a.exe", "--events-file", "/storage/emulated/0")
        self.assertEqual(run.returncode, 0, run.stderr)
        self.assertEqual(self.guest_args(), [
            "download", "--zip", "/app/hubcap_manifests/x y.zip", "--dest", "/sdcard/Games/Fear & Hunger",
            "--filelist=/sdcard/l.txt", "--dir", "/sdcard", "--exe", "/sdcard/Games/a.exe", "--events-file", "/sdcard"])
        self.assertIn("/storage/emulated/0:/sdcard", self.binds())
        self.assertEqual(self.card_binds(), [])

    def test_health_binds_no_volume(self):
        self.assertEqual(self.run_it("--health").returncode, 0)
        self.assertEqual(self.card_binds(), [])

    # ---- Removable volumes ---------------------------------------------------------------------

    def test_a_card_keeps_its_path_and_is_bound_there(self):
        dest = "%s/%s/Games/ACCELA/Fear & Hunger ação" % (self.storage, CARD)
        run = self.run_it("download", "--zip", self.files + "/x.zip", "--dest", dest)
        self.assertEqual(run.returncode, 0, run.stderr)
        self.assertEqual(self.guest_args(), ["download", "--zip", "/app/x.zip", "--dest", dest])
        self.assertEqual(self.card_binds(), [self.same_path(CARD)])
        self.assertTrue(os.path.isdir(self.engine + "/rootfs" + self.storage + "/" + CARD), "mount point in the guest")

    def test_every_way_of_passing_a_path(self):
        path = "%s/%s/G" % (self.storage, CARD)
        for args in (["list", path + "/x.zip"], ["list", "--zip=" + path], ["goldberg", "--apply", "--dir", path],
                     ["steamless", "--dir", path, "--exe", path + "/a.exe"], ["download", "--filelist", path],
                     ["download", "--events-file=" + path], ["download", "--dest", "%s/%s" % (self.storage, CARD)]):
            self.assertEqual(self.run_it(*args).returncode, 0, args)
            self.assertEqual(self.card_binds(), [self.same_path(CARD)], args)
            self.assertEqual(self.guest_args(), args)

    def test_two_volumes_are_bound_once_each(self):
        self.run_it("download", "--zip", "%s/%s/x.zip" % (self.storage, USB), "--dest", "%s/%s/G" % (self.storage, CARD),
                    "--events-file", "%s/%s/log" % (self.storage, CARD))
        self.assertEqual(self.card_binds(), [self.same_path(USB), self.same_path(CARD)])

    def test_a_missing_card_stops_before_the_engine(self):
        dest = self.storage + "/DEAD-BEEF/Games/G"
        run = self.run_it("download", "--dest", dest)
        self.assertEqual((run.returncode, self.calls()), (12, []))
        self.assertIn("ACCELA: storage volume not mounted: %s/DEAD-BEEF" % self.storage, run.stderr)
        self.assertFalse(os.path.exists(self.engine + "/rootfs" + self.storage), "nothing may be left in the rootfs")

    def test_names_that_are_not_volumes_are_refused(self):
        # `..` would bind the whole of /.
        for name in ("..", ".", "", "a b", "a;id", "a:b", "$(id)", "cartão"):
            run = self.run_it("download", "--dest", "%s/%s/G" % (self.storage, name))
            self.assertEqual((run.returncode, self.calls()), (12, []), name)
            self.assertIn("invalid storage volume", run.stderr)

    def test_other_users_and_self_are_not_volumes(self):
        for path in ("emulated/10/G", "self/primary/G"):
            self.assertEqual(self.run_it("list", "%s/%s" % (self.storage, path)).returncode, 0)
            self.assertEqual(self.card_binds(), [])

    def test_a_similar_prefix_is_not_the_storage_root(self):
        self.assertEqual(self.run_it("list", self.storage + "2/DEAD-BEEF/x.zip").returncode, 0)
        self.assertEqual(self.card_binds(), [])

    # ---- Root mode -----------------------------------------------------------------------------

    def root_tools(self, fail_on="nothing"):
        """A root helper whose mount, umount and chroot only write down what they were asked."""
        tools = os.path.join(self.root, "tools")
        os.makedirs(tools)
        note = "printf '%s\\t%%s\\n' \"$*\" >> \"$CALLS\"\n"
        self.script(tools + "/mount", note % "mount" + 'case "$*" in *%s*) exit 1 ;; esac\n' % fail_on)
        self.script(tools + "/umount", note % "umount")
        self.script(tools + "/chroot", note % "chroot" + "exit 7\n")
        helper = os.path.join(self.root, "helper")
        # run-root.sh puts the system folders first in PATH; the stubs have to win.
        self.script(helper, """
[ "$1" = id ] && { echo "uid=0(root)"; exit 0; }
script="$2"; shift 2
sed 's#^export PATH#PATH="%s:$PATH"; export PATH#' "$script" > "$script.test"
PATH="%s:$PATH" exec sh "$script.test" "$@"
""" % (tools, tools))
        return helper

    def test_root_mode_binds_the_card_and_undoes_it(self):
        run = self.run_it("download", "--dest", "%s/%s/G" % (self.storage, CARD), ACCELA_MODE="root", ACCELA_ROOT_HELPER=self.root_tools())
        self.assertEqual((run.returncode, self.calls()), (7, []), run.stderr)
        inside = os.path.join(self.engine, "rootfs") + "%s/%s" % (self.storage, CARD)
        self.assertIn("--bind %s/%s %s" % (self.storage, CARD, inside), self.calls("mount"))
        self.assertIn(inside, self.calls("umount"))
        with open(self.log) as fh:
            log = fh.read()
        self.assertGreater(log.rindex("umount\t" + inside), log.index("chroot\t"), "undone after the engine ran")

    def test_root_mode_without_a_card(self):
        run = self.run_it("--health", ACCELA_MODE="root", ACCELA_ROOT_HELPER=self.root_tools())
        self.assertEqual(run.returncode, 7, run.stderr)
        self.assertFalse([m for m in self.calls("mount") if CARD in m])

    def test_root_mode_that_cannot_bind_falls_back_to_proot(self):
        run = self.run_it("download", "--dest", "%s/%s/G" % (self.storage, CARD), ACCELA_MODE="root", ACCELA_ROOT_HELPER=self.root_tools(CARD))
        self.assertEqual((run.returncode, self.calls("chroot")), (0, []), run.stderr)
        self.assertIn("falling back to proot", run.stderr)
        self.assertEqual(self.card_binds(), [self.same_path(CARD)])

    def test_cleanup_takes_left_over_cards_too(self):
        inside = os.path.join(self.engine, "rootfs") + "%s/%s" % (self.storage, CARD)
        os.makedirs(inside)
        run = self.run_it("cleanup", ACCELA_ROOT_HELPER=self.root_tools())
        self.assertEqual(run.returncode, 0, run.stderr)
        self.assertIn(inside, self.calls("umount"))


if __name__ == "__main__":
    unittest.main()
