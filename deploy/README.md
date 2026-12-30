# Publish Luma on Windows

Double-click `release.cmd` at the repository root, or run the same workflow from PowerShell.

```powershell
.\release.ps1
```

This publishes a public GitHub Release and updates the Android feed at [luma.muxicreator.cn](https://luma.muxicreator.cn/latest.json). Start from a clean `main` synchronized with `muxicreator/Luma`. Commit and push application changes first. Run the [device checks](../README.md#verification) on an isolated emulator for changes to app behavior.

## Version and notes

By default, changes in `app/src/main` trigger the next patch version. The script takes the higher of the configured Android version code and the current feed code plus one. It uses a newer version name already committed in Gradle when available. If only documentation or build tooling changed, an ordinary run checks the current downloads without publishing. Use an explicit version for a build-only release or a larger version jump.

```powershell
# Preview the next patch without changing Git or either service.
.\release.ps1 -DryRun

# Publish a specific version with automatic notes.
.\release.ps1 -Version 0.4.0

# Alternatively, supply your own UTF-8 notes.
.\release.ps1 -Version 0.4.0 -NotesFile .\build\changes.txt
```

The default notes use distinct non-merge commit subjects affecting `app/src/main` since the tag in the public feed, newest first. They keep the original language. The GitHub page adds Chinese installation instructions, both download links, size, SHA-256 and a comparison link. The app receives the same changes as plain text, shortened to fit 3,000 UTF-16 code units. Use `-NotesFile` for curated Chinese copy.

A preview builds from the committed snapshot and writes the signed APK, `notes.txt` and `github.md` under `build/release-preview/vX.Y.Z/`. It reads the live feed and GitHub metadata. Its links refer to the proposed version.

## Workstation setup

Use Windows PowerShell or PowerShell 7, Python 3.11+, Git, GitHub CLI with repository write access, OpenSSH, curl, JDK 17 and Android SDK 35 with Build Tools 36.0.0. The publisher uses `ANDROID_HOME`, `ANDROID_SDK_ROOT` or the SDK under `%LOCALAPPDATA%\Android`. It uses the existing SSH alias `novelforge-beijing` with a trusted host key.

The signed release build enables `-PlumaSign` to use the original Android signing identity in `%USERPROFILE%\.android\debug.keystore`. Only the certificate used by existing releases is accepted. Keep its backup outside Git. Ordinary `assembleRelease` builds remain unsigned.

## Publication and retries

1. Build a clean Git archive in a temporary directory. Validate the APK package name, version, signing certificate, release flags, size and SHA-256. Commit and push only the version bump in `app/build.gradle` if needed.
2. Create a GitHub draft for the exact commit and check its uploaded APK digest. Prepare a versioned APK on the server. Check that a public byte-range request succeeds before publishing the draft as Latest.
3. Verify the public GitHub tag and asset, then atomically switch the server's `current` symlink. Check the public JSON and the SHA-256 of a full download from [Luma.apk](https://luma.muxicreator.cn/Luma.apk).

The two services switch sequentially. If a transfer or check fails, fix the reported issue and rerun the same command from the same checkout. Keep `build/releases/vX.Y.Z/` intact, including `source.json`, until both channels pass. The script reuses the original APK and notes, checks any existing draft or public release and refuses conflicting artifacts. A release already live on both channels is verified without creating another version.

## Server maintenance

The Beijing Nginx host serves `/srv/luma` using the two site configs in this directory. Certbot uses the HTTP webroot at `/usr/share/nginx/html`, a dedicated certificate and the existing renewal timer and deploy hook. Routine releases need no Nginx reload. The server requires Python 3.11+.

The lower-level `deploy/publish.ps1` publishes to the server alone. Use the root entry point for normal releases. The server retains historical APKs and a `previous` pointer. To restore the prior feed in an emergency, inspect both manifests and run the following in Bash on the host.

```bash
cd /srv/luma && test -f previous/latest.json && test -f previous/Luma.apk &&
ln -s "$(readlink previous)" .rollback && mv -Tf .rollback current
```

Verify the advertised version and APK after recovery. This leaves GitHub unchanged. Devices that installed a faulty version require a corrected APK with a higher version code.

## Publisher tests

Run `python -B deploy/test_release.py` on the build machine. It uses a local Git remote and simulated publication endpoints. Run `python3 -B deploy/test_activate.py` on Linux to exercise the server transaction in a temporary directory.
