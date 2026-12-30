"""Run over SSH with a staged release directory below /srv/luma."""
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import sys

root = Path("/srv/luma")
staged = Path(sys.argv[1]).resolve()
if staged.parent != root or not re.fullmatch(r"stage-[0-9a-f]{32}", staged.name):
    sys.exit("Invalid staging path")
lock = (root / ".publish.lock").open("a")
fcntl.flock(lock, fcntl.LOCK_EX)
current = root / "current"
manifest = json.loads((staged / "latest.json").read_bytes())
code, name = manifest["versionCode"], manifest["versionName"]
if not re.fullmatch(r"[0-9]{1,9}(\.[0-9]{1,9}){2}", name) or not 0 < code <= 2147483647:
    sys.exit("Invalid version")
if current.exists():
    previous = json.loads((current / "latest.json").read_bytes())
    if previous == manifest:
        sys.exit(0)
    if previous["versionCode"] >= code:
        sys.exit("Version code must increase")
apk = staged / "Luma.apk"
with apk.open("rb") as stream:
    if apk.stat().st_size != manifest["size"] or hashlib.file_digest(stream, "sha256").hexdigest() != manifest["sha256"]:
        sys.exit("APK integrity check failed")
releases = root / "releases"
releases.mkdir(exist_ok=True)
target = releases / f"Luma-{name}-release.apk"
if target.exists():
    with target.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != manifest["sha256"]:
            sys.exit("Refusing to overwrite a versioned APK")
    apk.unlink()
    os.link(target, apk)
else:
    os.link(apk, target)
apk.chmod(0o644)
(staged / "latest.json").chmod(0o644)
staged.chmod(0o755)
release = root / f"v{code}"
staged.rename(release)
for link, value in [("previous", os.readlink(current) if current.is_symlink() else None),
                    ("current", release.name)]:
    if value:
        pending = root / f".{link}.new"
        pending.unlink(missing_ok=True)
        pending.symlink_to(value)
        pending.replace(root / link)
print(f"Activated {name} ({code}) {manifest['sha256']}")
