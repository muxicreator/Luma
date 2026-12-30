"""Run the one-command publisher against a local Git remote and fake delivery channels."""
from argparse import Namespace
import copy
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import release as r


class ReleaseTest(unittest.TestCase):
    def test_plan_and_limits(self):
        gradle = "versionCode 3\nversionName '0.3.0'\n"
        feed = dict(versionName="0.3.0", versionCode=3)
        self.assertEqual(r.plan(gradle, feed, None)[:2], ("0.3.1", 4))
        self.assertEqual(r.plan(gradle, feed, "1.0.0")[:2], ("1.0.0", 4))
        with self.assertRaises(RuntimeError):
            r.plan(gradle, feed, "0.2.9")
        clipped = r.feed_notes("\U0001f4f7" * 3000)
        self.assertLessEqual(len(clipped.encode("utf-16-le")), 6000)
        self.assertIn(r.TEXT["extra"], clipped)

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name) / "working tree"
        self.root.mkdir()
        self.replace("ROOT", self.root)
        r.git("init", "-b", "main", "-q")
        r.git("config", "user.name", "Test")
        r.git("config", "user.email", "test@example.invalid")
        r.git("config", "commit.gpgsign", "false")
        (self.root / ".gitignore").write_text("/build/\n")
        app = self.root / "app/src/main"
        app.mkdir(parents=True)
        (self.root / r.GRADLE).write_text("versionCode 3\nversionName '0.3.0'\n")
        r.git("add", ".")
        r.git("commit", "-qm", "Initial release")
        r.git("tag", "v0.3.0")
        (app / "Test.java").write_text("class Test {}")
        r.git("add", ".")
        r.git("commit", "-qm", "Improve image search")
        r.git("clone", "-q", "--bare", ".", "../remote")
        r.git("remote", "add", "origin", "../remote")
        self.initial = r.git("rev-parse", "HEAD")
        self.live = dict(versionName="0.3.0", versionCode=3)
        self.latest = "v0.3.0"
        self.draft = None
        self.steps = []
        self.fail_switch = False
        self.options = Namespace(version=None, dry_run=False, notes_file=None, shell="test")
        real_run = r.run

        def isolated(*args, **kwargs):
            if args[0] == "git":
                if args[1] == "remote":
                    return f"https://github.com/{r.REPO}.git"
                return real_run(*args, **kwargs)
            self.assertEqual(list(args[:-1]), r.SSH)
            if "activate" in args[-1]:
                self.steps.append("activate")
                self.assertFalse(self.draft["isDraft"])
                if self.fail_switch:
                    raise RuntimeError("Switch interrupted")
                self.live = self.prepared
            return ""

        self.replace("run", isolated)
        self.replace("setup", lambda: None)
        self.replace("fetch_feed", lambda: self.live.copy())
        self.replace("build", self.build)
        self.replace("publisher", self.publisher)
        self.replace("gh", self.gh)
        self.replace("probe", lambda *a, **kw: None)

    def replace(self, key, func):
        p = patch.object(r, key, func)
        p.start()
        self.addCleanup(p.stop)

    def build(self, head, updated, apk):
        self.steps.append("build")
        self.assertIn("versionCode 4", updated)
        self.assertIn("versionName '0.3.1'", updated)
        apk.write_bytes(b"fixture")

    def publisher(self, shell, apk, notes, mode):
        self.steps.append(mode)
        self.prepared = dict(versionName="0.3.1", versionCode=4, notes=notes.read_text(encoding="utf-8"),
                             sha256=hashlib.sha256(apk.read_bytes()).hexdigest(), size=apk.stat().st_size)
        return json.dumps(self.prepared)

    def gh(self, action, *args):
        if action == "list":
            return json.dumps([dict(tagName=self.latest, isLatest=True)] +
                              ([dict(tagName="v0.3.1", isLatest=False)] if self.draft and self.draft["isDraft"] else []))
        if action == "view":
            return self.latest if "--jq" in args else json.dumps(self.draft)
        self.steps.append(action)
        if action == "create":
            self.assertIn("--draft", args)
            self.draft = dict(body=args[args.index("--notes-file") + 1].read_text(encoding="utf-8"),
                              targetCommitish=args[args.index("--target") + 1],
                              isDraft=True, isPrerelease=False, assets=[])
        elif action == "upload":
            apk = args[1]
            self.draft["assets"].append(dict(name=apk.name, state="uploaded", size=apk.stat().st_size,
                digest="sha256:" + hashlib.sha256(apk.read_bytes()).hexdigest(), url="https://example.invalid"))
        elif action == "edit":
            self.latest = args[0]
            self.draft["isDraft"] = False
            r.git("push", "-q", "origin", "HEAD:refs/tags/" + self.latest)
        else:
            self.fail(action)

    def test_preview_never_publishes(self):
        self.options.dry_run = True
        r.main(self.options)
        self.assertEqual(self.steps, ["build", "-DryRun"])
        self.assertEqual(r.git("rev-parse", "HEAD"), self.initial)
        self.assertIn("Improve image search", self.prepared["notes"])

    def test_resume_after_publication_and_repeat(self):
        self.fail_switch = True
        with self.assertRaisesRegex(RuntimeError, "Switch interrupted"):
            r.main(self.options)
        self.assertEqual(self.live["versionCode"], 3)
        self.assertEqual(self.steps, ["build", "-DryRun", "create", "upload", "-PrepareOnly", "edit", "activate"])
        self.fail_switch = False
        r.main(self.options)
        self.assertEqual(self.live["versionCode"], 4)
        self.assertIn(self.live["notes"], self.draft["body"])
        self.assertEqual(self.steps.count("create"), 1)
        self.assertEqual(self.steps.count("build"), 1)
        done = copy.copy(self.steps)
        r.main(self.options)
        self.assertEqual(self.steps, done)

    def test_conflicting_digest_stops_before_server(self):
        with patch.object(r, "verify_asset", side_effect=RuntimeError("Mismatch")):
            with self.assertRaisesRegex(RuntimeError, "Mismatch"):
                r.main(self.options)
        self.draft["assets"][0]["digest"] = "wrong"
        with self.assertRaisesRegex(RuntimeError, "GitHub APK"):
            r.main(self.options)
        self.assertNotIn("-PrepareOnly", self.steps)
        self.assertTrue(self.draft["isDraft"])


if __name__ == "__main__":
    unittest.main(buffer=True)
