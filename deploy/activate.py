"""Prepare immutable APKs and atomically switch the Luma update feed over SSH."""
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import sys


def verify(apk, manifest):
    with apk.open("rb") as stream:
        if (apk.stat().st_size != manifest["size"]
                or hashlib.file_digest(stream, "sha256").hexdigest() != manifest["sha256"]):
            sys.exit("APK integrity check failed")


def publish(root, directory, mode="publish", expected=None):
    pattern = r"v[1-9][0-9]*" if mode == "activate" else r"stage-[0-9a-f]{32}"
    source = (root / directory).resolve()
    if mode not in ("publish", "prepare", "activate") or source.parent != root or not re.fullmatch(pattern, source.name):
        sys.exit("Invalid release path or operation")
    with (root / ".publish.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        current = root / "current"
        manifest = json.loads((source / "latest.json").read_bytes())
        code, name = manifest["versionCode"], manifest["versionName"]
        if not re.fullmatch(r"[0-9]{1,9}(\.[0-9]{1,9}){2}", name) or not 0 < code <= 2147483647:
            sys.exit("Invalid version")
        release = root / f"v{code}"
        if mode == "activate" and (source != release or manifest["sha256"] != expected):
            sys.exit("Prepared release does not match the requested build")
        if current.exists():
            previous = json.loads((current / "latest.json").read_bytes())
            if previous["versionCode"] >= code and previous != manifest:
                sys.exit("Version code must increase")
        if release.exists() and json.loads((release / "latest.json").read_bytes()) != manifest:
            sys.exit("Conflicting prepared release")
        apk = source / "Luma.apk"
        verify(apk, manifest)
        releases = root / "releases"
        releases.mkdir(exist_ok=True)
        target = releases / f"Luma-{name}-release.apk"
        if target.exists():
            verify(target, manifest)
        else:
            os.link(apk, target)
        if not release.exists():
            apk.chmod(0o644)
            (source / "latest.json").chmod(0o644)
            source.chmod(0o755)
            source.rename(release)
        elif source != release:
            verify(release / "Luma.apk", manifest)
        if mode == "prepare":
            print(f"Prepared {name} ({code})")
            return
        if current.resolve() == release:
            return
        for link, value in [("previous", os.readlink(current) if current.is_symlink() else None),
                            ("current", release.name)]:
            if value:
                pending = root / f".{link}.new"
                pending.unlink(missing_ok=True)
                pending.symlink_to(value)
                pending.replace(root / link)
        print(f"Activated {name} ({code}) {manifest['sha256']}")


if __name__ == "__main__":
    publish(Path("/srv/luma"), *sys.argv[1:])
