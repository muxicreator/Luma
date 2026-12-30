"""Build one Luma APK, publish GitHub Releases, then switch the Android feed."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
REPO = "muxicreator/Luma"
SITE = "https://luma.muxicreator.cn"
SERVER = "novelforge-beijing"
GRADLE = Path("app/build.gradle")
TEXT = json.loads((HERE / "release.zh-CN.json").read_bytes())
SSH = ["ssh", "-o", "BatchMode=yes", "-o", "StrictHostKeyChecking=yes", SERVER]


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def run(*args, cwd=None, data=None, display=False):
    result = subprocess.run([str(a) for a in args], cwd=cwd or ROOT, input=data, check=True,
                            stdout=None if display else subprocess.PIPE)
    return "" if display else result.stdout.decode("utf-8-sig").strip()


def git(*args):
    return run("git", *args)


def gh(*args):
    return run("gh", "release", *args, "--repo", REPO)


def remote(ref):
    row = git("ls-remote", "origin", f"refs/{ref}")
    return row.split()[0] if row else None


def version(value):
    require(re.fullmatch(r"(0|[1-9][0-9]{0,8})(\.(0|[1-9][0-9]{0,8})){2}", value),
            f"Expected a numeric X.Y.Z version, got {value!r}")
    return tuple(map(int, value.split(".")))


def plan(gradle, feed, requested):
    names = re.findall(r"(?m)^ *versionName '([^']+)' *$", gradle)
    codes = re.findall(r"(?m)^ *versionCode (\d+) *$", gradle)
    require(len(names) == len(codes) == 1, "Expected one Android version in app/build.gradle")
    name, code = names[0], int(codes[0])
    old = version(feed["versionName"])
    require(version(name) >= old and code >= feed["versionCode"], "Local version is behind the server")
    if not requested and version(name) == old:
        requested = f"{old[0]}.{old[1]}.{old[2]+1}"
    new = requested or name
    require(version(new) > old and version(new) >= version(name), "Version must increase")
    number = max(code, feed["versionCode"] + 1)
    require(number <= 2100000000, "Version code limit exceeded")
    updated = gradle.replace(f"versionName '{name}'", f"versionName '{new}'", 1)
    updated = updated.replace(f"versionCode {code}", f"versionCode {number}", 1)
    return new, number, updated


def notes_since(base, override):
    if override:
        text = override.read_text(encoding="utf-8-sig").strip()
        require(text, "The notes file is empty")
        return text
    subjects = git("log", "--no-merges", "--format=%s", f"{base}..HEAD", "--", "app/src/main").splitlines()
    items = [s for s in dict.fromkeys(subjects) if not re.fullmatch(r"Release Luma v[0-9.]+", s)]
    return "\n".join("- " + s for s in items) or TEXT["fallback"]


def feed_notes(text):
    if len(text.encode("utf-16-le")) <= 6000:
        return text
    short = text.encode("utf-16-le")[:5800].decode("utf-16-le", errors="ignore")
    return short.rsplit("\n", 1)[0].rstrip() + "...\n" + TEXT["extra"]


def render(previous, tag, apk, sha, notes):
    base = f"https://github.com/{REPO}"
    return (f"**[{TEXT['download']}]({base}/releases/download/{tag}/{apk.name})**"
            f" · {TEXT['requires']} · {apk.stat().st_size/1048576:.1f} MiB"
            f" · [{TEXT['mirror']}]({SITE}/releases/{apk.name})\n\n"
            f"{TEXT['install']}\n\n### {TEXT['changes']}\n\n{notes}\n\n"
            f"**SHA-256**\n\n`{sha}`\n\n"
            f"[{TEXT['compare']}]({base}/compare/{previous}...{tag})\n")


def setup():
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    sdk = Path(sdk) if sdk else Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk"
    require((sdk / "build-tools/36.0.0/apksigner.bat").is_file(), "Set ANDROID_HOME to the Android SDK")
    os.environ["ANDROID_HOME"] = str(sdk)
    cache = os.environ.get("GRADLE_USER_HOME")
    if cache and not Path(cache).anchor:
        os.environ["GRADLE_USER_HOME"] = str(Path(cache).resolve())
    elif cache and not Path(Path(cache).anchor).exists():
        migrated = Path("C:/Software/DevCache/Gradle")
        os.environ["GRADLE_USER_HOME"] = str(migrated if migrated.is_dir() else Path.home() / ".gradle")
    require((Path.home() / ".android/debug.keystore").is_file(), "Original Luma signing identity is missing")


def build(head, updated, apk):
    with tempfile.TemporaryDirectory(prefix="luma-build-") as folder:
        work = Path(folder)
        archive = work / "source.zip"
        git("archive", "--format=zip", "-o", archive, head, "app", "settings.gradle", "gradle",
            "gradlew.bat", "gradle.properties")
        with zipfile.ZipFile(archive) as source:
            source.extractall(work)
        (work / GRADLE).write_text(updated, encoding="utf-8", newline="\n")
        run(work / "gradlew.bat", "--console=plain", "-PlumaSign", ":app:assembleRelease",
            cwd=work, display=True)
        signed = work / "app/build/outputs/apk/release/app-release.apk"
        require(signed.is_file(), "Signed release output missing")
        shutil.copyfile(signed, apk)


def publisher(shell, apk, notes_file, mode):
    return run(shell, "-NoProfile", "-NonInteractive", "-File", HERE / "publish.ps1",
               "-Apk", apk, "-NotesFile", notes_file, mode)


def fetch_feed():
    return json.loads(run("curl.exe", "-fsS", "--max-time", "30", SITE + "/latest.json"))


def probe(url, manifest, full=False):
    with tempfile.TemporaryDirectory(prefix="luma-check-") as folder:
        path = Path(folder) / "check.apk"
        args = [] if full else ["--range", "0-31"]
        status = run("curl.exe", "-fsSL", "--proto", "=https", "--retry", "2", "--max-time", "300",
                     "-o", path, "-w", "%{http_code}", *args, url)
        if full:
            with path.open("rb") as stream:
                digest = hashlib.file_digest(stream, "sha256").hexdigest()
            require(status == "200" and digest == manifest["sha256"], f"Download mismatch at {url}")
        else:
            require(status == "206" and path.stat().st_size == 32, f"Range request failed at {url}")


def view(tag):
    fields = "isDraft,isPrerelease,targetCommitish,assets,body,tagName"
    return json.loads(gh("view", tag, "--json", fields))


def verify_asset(release, apk, manifest):
    assets = release["assets"]
    require(len(assets) == 1 and assets[0]["name"] == apk.name
            and assets[0]["state"] == "uploaded" and assets[0]["size"] == manifest["size"]
            and assets[0]["digest"] == "sha256:" + manifest["sha256"],
            "GitHub APK does not match the signed release")
    return assets[0]["url"]


def publish(shell, tag, head, apk, body, manifest, existing):
    notes_file = apk.parent / "notes.txt"
    if not existing:
        print(f"Creating {tag} draft")
        gh("create", tag, "--draft", "--target", head, "--title", f"{TEXT['title']} {tag}",
           "--notes-file", body)
    release = view(tag)
    require(release["targetCommitish"] == head and not release["isPrerelease"]
            and release["body"].strip().replace("\r\n", "\n") == body.read_text(encoding="utf-8").strip(),
            "Existing GitHub release has a different target or notes")
    if release["isDraft"] and not release["assets"]:
        print("Uploading signed APK to GitHub")
        gh("upload", tag, apk)
        release = view(tag)
    verify_asset(release, apk, manifest)
    print("Preparing versioned download on the server")
    publisher(shell, apk, notes_file, "-PrepareOnly")
    probe(f"{SITE}/releases/{apk.name}", manifest)
    if release["isDraft"]:
        print("Publishing the verified GitHub draft")
        gh("edit", tag, "--draft=false", "--latest")
    latest = view(tag)
    require(not latest["isDraft"] and not latest["isPrerelease"] and remote("tags/" + tag) == head
            and gh("view", "--json", "tagName", "--jq", ".tagName") == tag,
            "GitHub did not publish the expected tag as latest")
    url = verify_asset(latest, apk, manifest)
    probe(url, manifest)
    print("Switching and checking the public update feed")
    command = f"python3 - v{manifest['versionCode']} activate {manifest['sha256']}"
    run(*SSH, command, data=(HERE / "activate.py").read_bytes(), display=True)
    require(fetch_feed() == manifest, "Unexpected live manifest")
    probe(SITE + "/Luma.apk", manifest, full=True)
    print(f"Verified {url}\nVerified {SITE}/latest.json")


def main(args):
    setup()
    feed = fetch_feed()
    previous = "v" + feed["versionName"]
    base = remote("tags/" + previous)
    require(base, f"Missing published tag {previous}")
    git("merge-base", "--is-ancestor", base, "HEAD")
    head = git("rev-parse", "HEAD")
    releases = json.loads(gh("list", "--limit", "100", "--json", "tagName,isLatest,isDraft"))
    latest = next((r["tagName"] for r in releases if r["isLatest"]), None)
    gradle = git("show", f"{head}:{GRADLE.as_posix()}") + "\n"
    if args.version == feed["versionName"] or (not args.version and not args.dry_run
            and f"versionName '{feed['versionName']}'" in gradle
            and not git("diff", "--name-only", base, head, "--", "app/src/main")):
        require(latest == previous, "The latest GitHub version differs from the feed")
        asset = verify_asset(view(previous), Path(f"Luma-{feed['versionName']}-release.apk"), feed)
        probe(asset, feed)
        probe(SITE + "/Luma.apk", feed, full=True)
        print(f"{previous} is already live on both channels. No release created.")
        return
    name, code, updated = plan(gradle, feed, args.version)
    tag = "v" + name
    existing = any(r["tagName"] == tag for r in releases)
    require(latest in (previous, tag), f"Unexpected GitHub latest release {latest}")
    require(remote("tags/" + tag) in (None, head) and (latest != tag or existing), "Conflicting Git tag")
    message = "Release Luma " + tag
    if not args.dry_run:
        require(git("branch", "--show-current") == "main" and not git("status", "--porcelain", "-uall"),
                "Release from a clean main checkout")
        require(git("remote", "get-url", "--push", "origin") in
                (f"https://github.com/{REPO}.git", f"git@github.com:{REPO}.git"), "Unexpected origin")
        upstream = remote("heads/main")
        retry = (git("log", "-1", "--format=%s") == message and git("rev-parse", "HEAD^") == upstream
                 and git("diff", "--name-only", upstream, head) == GRADLE.as_posix())
        require(upstream == head or retry, "Sync main before releasing. Unrelated commits will not be pushed.")
        run(*SSH, "test -w /srv/luma && command -v python3")
    elif git("status", "--porcelain", "-uall"):
        print("Preview uses committed sources only. Local changes are excluded.")
    notes = notes_since(base, args.notes_file)
    folder = ROOT / "build" / ("release-preview" if args.dry_run else "releases") / tag
    folder.mkdir(parents=True, exist_ok=True)
    apk = folder / f"Luma-{name}-release.apk"
    receipt = folder / "source.json"
    summary = folder / "notes.txt"
    body = folder / "github.md"
    saved = None
    if not args.dry_run and receipt.exists():
        saved = json.loads(receipt.read_bytes())
        require(saved["head"] == head, f"Another build owns {folder}")
        if not args.notes_file:
            notes = saved["notes"]
        require(notes == saved["notes"], "Retry with the original release notes")
    else:
        require(not existing or args.dry_run, f"Restore the original signed release folder {folder} to resume")
        print(f"Building {tag} ({code}) from {head[:10]}")
        build(head, updated, apk)
    summary.write_text(feed_notes(notes), encoding="utf-8", newline="\n")
    manifest = json.loads(publisher(args.shell, apk, summary, "-DryRun"))
    require(manifest["versionName"] == name and manifest["versionCode"] == code
            and manifest["notes"] == feed_notes(notes), "APK metadata or notes differ from plan")
    if saved:
        require(saved["sha256"] == manifest["sha256"], "Saved APK changed since the first attempt")
    body.write_text(render(previous, tag, apk, manifest["sha256"], notes), encoding="utf-8", newline="\n")
    print(body.read_text(encoding="utf-8"))
    if args.dry_run:
        print(f"Preview only: {folder}")
        return
    require(git("rev-parse", "HEAD") == head and not git("status", "--porcelain", "-uall"),
            "Checkout changed during the build")
    if updated != gradle:
        (ROOT / GRADLE).write_text(updated, encoding="utf-8", newline="\n")
        git("commit", "--only", "-m", message, "--", GRADLE)
        head = git("rev-parse", "HEAD")
    receipt.write_text(json.dumps(dict(head=head, sha256=manifest["sha256"], notes=notes)), encoding="utf-8")
    if upstream != head:
        git("push", "origin", head + ":refs/heads/main")
    require(remote("heads/main") == head, "Unexpected remote revision")
    publish(args.shell, tag, head, apk, body, manifest, existing)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version")
    parser.add_argument("--shell", required=True)
    parser.add_argument("--notes-file", type=Path)
    parser.add_argument("--dry-run", action="store_true")
    options = parser.parse_args()
    try:
        main(options)
    except (RuntimeError, OSError, ValueError, subprocess.CalledProcessError) as error:
        print(f"Release stopped: {error}", file=sys.stderr)
        sys.exit(1)
