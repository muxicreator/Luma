"""Exercise the Linux publisher against a temporary directory."""
import hashlib
import json
from pathlib import Path
import tempfile
import unittest

from activate import publish


class ActivationTest(unittest.TestCase):
    def test_prepare_retry_activate(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp).resolve()

            def stage(code, content):
                path = root / f"stage-{code:032x}"
                path.mkdir(exist_ok=True)
                data = dict(versionCode=code, versionName=f"1.0.{code}", size=len(content),
                            sha256=hashlib.sha256(content).hexdigest(), notes="Test")
                (path / "latest.json").write_text(json.dumps(data))
                (path / "Luma.apk").write_bytes(content)
                return path

            publish(root, stage(1, b"old"))
            current = root / "current"
            bad = stage(2, b"new")
            (bad / "Luma.apk").write_bytes(b"bad")
            with self.assertRaises(SystemExit):
                publish(root, bad, "prepare")
            publish(root, stage(2, b"new"), "prepare")
            publish(root, stage(2, b"new"), "prepare")
            self.assertEqual((root / "releases/Luma-1.0.2-release.apk").read_bytes(), b"new")
            with self.assertRaises(SystemExit):
                publish(root, stage(2, b"other"), "prepare")
            with self.assertRaises(SystemExit):
                publish(root, "v2", "activate", "wrong")
            self.assertEqual(current.resolve(), root / "v1")
            for _ in range(2):
                publish(root, "v2", "activate", hashlib.sha256(b"new").hexdigest())
            self.assertEqual(current.resolve(), root / "v2")
            self.assertEqual((root / "previous").resolve(), root / "v1")
            with self.assertRaises(SystemExit):
                publish(root, "v1", "activate", hashlib.sha256(b"old").hexdigest())


if __name__ == "__main__":
    unittest.main()
