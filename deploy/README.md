# Android release feed

The Beijing Nginx host serves `https://luma.muxicreator.cn` from `/srv/luma`. The two site configs live in `/etc/nginx/conf.d/`. HTTP serves Certbot webroot challenges from `/usr/share/nginx/html` and redirects other requests to HTTPS. Certbot renews the dedicated certificate with the existing renewal timer and Nginx deploy hook. Routine releases need no Nginx reload.

## Publish from Windows

1. Increment both version fields in `app/build.gradle`. Use a new three-part numeric version and a higher version code.
2. Run the instrumentation checks in the project README and build with `.\gradlew.bat assembleRelease`. Sign the unsigned release with the existing Luma signing identity using Android Build Tools. Keep the keystore outside the checkout.
3. Set `ANDROID_HOME` and use PowerShell with the configured OpenSSH alias. Inspect the dry run, then publish the same APK and notes.

```powershell
$release = @{
    Apk = 'build/releases/Luma-0.3.0-release.apk'
    Notes = 'Describe the release here.'
}
.\deploy\publish.ps1 @release -DryRun
.\deploy\publish.ps1 @release
```

The publisher checks the package, release flags and signing certificate. It stages the APK and derived JSON over SSH. The Python 3.11 activation script verifies size and SHA-256, links the versioned file under `releases/` and atomically replaces the `current` symlink. A reused version name cannot replace different bytes. Each new activation retains the previous target as `previous`.

## Verify and recover

```powershell
$site = 'https://luma.muxicreator.cn'
$feed = Invoke-RestMethod "$site/latest.json"
$feed
$part = Invoke-WebRequest "$site/releases/Luma-$($feed.versionName)-release.apk" -Headers @{Range='bytes=0-31'}
$part.StatusCode
$part.Headers['Content-Range']
$download = [IO.Path]::GetTempFileName()
try {
    Invoke-WebRequest "$site/Luma.apk" -OutFile $download
    if ((Get-FileHash $download).Hash -ne $feed.sha256) { throw 'Unexpected APK hash' }
} finally {
    Remove-Item -LiteralPath $download
}
```

Expect HTTP 206 for the range request. Check the installed version and update prompt on Android. If a newer deployment fails verification, inspect both manifests on the host. To restore the previous feed, run the following in Bash on the host after confirming the target.

```bash
cd /srv/luma && test -f previous/latest.json && test -f previous/Luma.apk &&
ln -s "$(readlink previous)" .rollback && mv -Tf .rollback current
```

Repeat the public probes. The first release has no predecessor. A rollback changes the advertised version for future downloads. Devices that already installed a faulty version need a corrected APK with a higher version code.
