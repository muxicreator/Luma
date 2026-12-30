# Luma for Android

A read-only, Chinese-language personal gallery for Android 10 and newer. The included app is a local test build. No service account, external server or API key is required to browse or classify items.

## Run

1. Install the APK on an Android phone. Select photos and videos in the Android permission dialog. Android 14 or newer can grant access to only a subset.
2. Keep the gallery open during the first scan. Tap progress to pause the local model and tap again to resume. Reopening the app or using the top-right refresh action scans the current MediaStore selection. Successful analysis is cached by URI, size and modification time.
3. Browse topics, months or source folders. Search by substring, with spaces between required terms. File names, folder names, local date, type, labels, notes and captions are indexed. Automatic labels can be inaccurate. Custom tags are additive.
4. Review duplicates in the organizer. Only equal-sized files are hashed with SHA-256. Folding keeps a favorite first, then prefers non-screenshot files. It hides remaining copies from this gallery only. Restore one or all from the hidden collection. This does not free disk space.
5. Tap a thumbnail for details. Original files and playback open in the system viewer. The app never renames, moves or deletes originals.

## Optional descriptions

Configure a vision-capable Chat Completions endpoint under the organizer. Enter a base URL ending in /v1, a model ID and optionally a bearer key. An example LAN endpoint is http://192.168.1.8:1234/v1. Use HTTPS for remote servers. The phone must be able to reach the service. A LAN server is a separate model run by the user. The built-in classifier is a small on-device model.

The client appends /chat/completions and expects choices[0].message.content. Keys stay in activity memory only. Reopen settings and save again after restarting the app. Only the URL and model name are persisted. Never put keys in the URL. Check the destination and item count before accepting the preview upload. Batch mode skips hidden, captioned and verified duplicate items. It stops after an error or when the activity stops. Tap the status bar to stop after the current request.

The app submits a re-encoded JPEG for a photo or up to three for a video. Video sampling targets 15%, 50% and 85% of the duration and falls back to a thumbnail for short or unsupported videos. No audio is transcribed. External analysis can incur provider charges. ML Kit processes media locally and may send SDK diagnostics. The index, favorites and hidden flags live inside the app database. Uninstalling or clearing app data removes them. Modified files may lose their previous annotations.

## Build

Use JDK 17, Android SDK Platform 35 and Build Tools 36.0.0. Set ANDROID_HOME and run the following in PowerShell.

```powershell
.\gradlew.bat assembleDebug
```

The build writes app/build/outputs/apk/debug/app-debug.apk. A debug signature is intended for personal testing. Keep the same signing identity when updating an existing installation.

## Verification

Android 16 x86_64 emulator, API 36

- Selected access returned only the chosen photo and video. Full access returned 1,999 photos and one video. This scale fixture reused sample images and does not benchmark 2,000 distinct originals.
- Two exact duplicate groups contained 1,989 and 2 files. Folding 1,989 copies and restoring them returned the original two groups. A separate restart retained the hidden state.
- The local model produced searchable labels and topic albums. A truncated image was skipped during a separate failure check.
- A loopback mock accepted 10 requests in a batch, including one video with three JPEG frames. Searching its sample caption returned the video. No live provider or physical phone was tested.
- The APK passed apksigner verification. Standalone Android Lint used the Gradle-generated debug model. It reported zero errors and eleven warnings, mainly drawing allocations and tool compatibility. Gradle script analysis is outside this CLI check.

## References

- [Android selected media access](https://developer.android.com/about/versions/14/changes/partial-photo-video-access)
- [Bundled ML Kit image labeling](https://developers.google.com/ml-kit/vision/image-labeling/android)
- [Model index reference](https://developers.google.com/ml-kit/vision/image-labeling/label-map)
- [ML Kit SDK disclosure](https://developers.google.com/ml-kit/android-data-disclosure)
