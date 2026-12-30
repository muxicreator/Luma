# Luma · 拾光相册

**[下载安卓安装包 · Download APK](https://luma.muxicreator.cn/Luma.apk)** · Android 10+ · [GitHub Releases](https://github.com/muxicreator/Luma/releases/latest) · [Release details and SHA-256](https://luma.muxicreator.cn/latest.json)

Luma is a local-first Android gallery with a Simplified Chinese interface. It groups photos by people and events, picks highlights from bursts and plays short recaps with photos and video clips. A conversational assistant can find items, add tags and undo its most recent edit.

**Android 10+** · [Build from source](#build) · [Run the checks](#verification) · [Publish a release](deploy/README.md) · [Apache-2.0](LICENSE)

The gallery reads files in place. It never renames, moves or deletes originals. Classification, face grouping, duplicate checks and common Chinese commands work without a server, account or API key. External captioning and query rewriting are optional.

## Getting started

Download the APK above and open it on your Android device. Choose the photos and videos the app may read. Keep the app open during the first scan. Unfinished work resumes on the next launch.

### Updates

If you have 0.2.0 or earlier, open the [latest signed installer](https://luma.muxicreator.cn/Luma.apk) once and choose Update. Keep the existing installation to preserve the gallery index and settings.

Starting with 0.3.0, opening the app checks for updates at most once per 24 hours. You can also check from the welcome screen, the gallery overflow menu or the Orbit profile menu. Manual checks include skipped versions. A failed background check stays silent. Checks fetch a public JSON file over HTTPS without sending media or gallery data.

Choose Download to fetch a newer version. The app checks its size, SHA-256, package ID, version and signing certificate before you can start the Android installer. Android may ask you to allow installation from this source. Return to the app after granting permission and confirm the update in Android. Self-built copies require the same signing key across versions. See the [publisher guide](deploy/README.md) for release operations.

### Moments

- Burst selection compares nearby photos using capture time, perceptual difference and mean color. Recommendations combine sharpness, clipping, exposure, eye openness and smiles when available. Tap a photo to make it the preferred frame. A manual choice is saved for the current burst.
- People uses bundled ML Kit detection and landmark alignment followed by SFace embeddings and local cosine matching. It can group faces across photos and video samples. Tap the management button to name or merge groups. Tap the name on an item's detail panel to split a mistaken assignment. These are tentative clusters, particularly with profiles and small faces. Face vectors, names and preferences are app-private. No face matching service is contacted. Revoking media access removes those files from the active view. Clearing app data deletes the index and preferences.
- Events group successive items on the same day with gaps up to three hours. Repeated labels, captions or notes support themes such as parties and travel. Adjacent travel sessions within 24 hours can join across dates. Tap the rename button to change the title. Capture time falls back to modification time.
- Memories select up to 16 items from events, months, years and past anniversaries, skip screenshots and duplicates and honor burst choices. Collections with identical selections are consolidated. Open a card to inspect the selection or play a silent slideshow with sampled video excerpts up to six seconds. This player does not export a movie.

### Assistant

Use the example buttons or enter a Chinese request. The local parser combines dates, seasons, people, keywords, media type and quantity. It also supports size ordering, picking highlights, playing a recap and referring to previous results. Review results before confirming a favorite, tag or hide action. A tag creates a virtual topic album. The latest edit can be undone in the active conversation if the affected values have not changed.

The optional model button asks for confirmation before sending just the current text to the configured endpoint for search rewriting. The model cannot directly execute edits. This is independent from image captioning below. The built-in grammar does not handle unrestricted conversation.

## Using the gallery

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

Use JDK 17, Android SDK Platform 35 and Build Tools 36.0.0. Set `ANDROID_HOME` and put Android SDK platform tools on `PATH`. The first build downloads Gradle and dependencies. The SFace weights are included in the repository.

On Windows, use PowerShell.

```powershell
.\gradlew.bat assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Linux or macOS, use a shell.

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The build writes app/build/outputs/apk/debug/app-debug.apk. A debug signature is intended for personal testing. Keep the same signing identity when updating an existing installation.

## Verification

The instrumentation runner uses a separate test preference file and synthetic records. It never scans the user's library. Run it on an isolated emulator with Android SDK platform tools on PATH.

```powershell
.\gradlew.bat assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w studio.luma.album.test/studio.luma.album.GalleryChecks
```

Version 0.3.0 passed 32 assertions on an Android 16 x86_64 emulator. The original 0.2.0 APK upgraded in place. A separate lower-version test build with the updater discovered, downloaded and installed 0.3.0 from the public feed. Its installed APK matched the published SHA-256.

### Version 0.2.0 verification

All 17 assertions passed on Android 16 x86_64. Separate interactive checks covered upgrade from 0.1.0, 2,000 MediaStore items with repeated fixtures, two people in four photos including a joint portrait, persistent name search, changing the burst winner, adding tags, undoing favorites and playing a six-item photo and video recap. A mock service received one text query without media or previous chat. No user media, physical phone or production endpoint was involved. The standalone lint CLI reported zero errors and 16 warnings covering draw allocations, regex punctuation and build tools.

## Previous build verification

Android 16 x86_64 emulator, API 36

- Selected access returned only the chosen photo and video. Full access returned 1,999 photos and one video. This scale fixture reused sample images and does not benchmark 2,000 distinct originals.
- Two exact duplicate groups contained 1,989 and 2 files. Folding 1,989 copies and restoring them returned the original two groups. A separate restart retained the hidden state.
- The local model produced searchable labels and topic albums. A truncated image was skipped during a separate failure check.
- A loopback mock accepted 10 requests in a batch, including one video with three JPEG frames. Searching its sample caption returned the video. No live provider or physical phone was tested.
- The APK passed apksigner verification. Standalone Android Lint used the Gradle-generated debug model. It reported zero errors and eleven warnings, mainly drawing allocations and tool compatibility. Gradle script analysis is outside this CLI check.

## License and third-party components

Copyright 2026 muxicreator. Luma source code is licensed under the [Apache License 2.0](LICENSE). Third-party components retain their own terms. See [third-party notices](THIRD_PARTY.md) for the bundled model, Gradle wrapper and SDK dependencies.

## References

- [ML Kit face detection](https://developers.google.com/ml-kit/vision/face-detection/android)
- [OpenCV Zoo SFace](https://github.com/opencv/opencv_zoo/tree/main/models/face_recognition_sface) provides face_recognition_sface_2021dec_int8.onnx, distributed unchanged as app/src/main/assets/sface.onnx with SFACE-LICENSE. SHA-256 is 2b0e941e6f16cc048c20aee0c8e31f569118f65d702914540f7bfdc14048d78a.
- [ONNX Runtime Java](https://onnxruntime.ai/docs/get-started/with-java.html)

- [Android selected media access](https://developer.android.com/about/versions/14/changes/partial-photo-video-access)
- [Bundled ML Kit image labeling](https://developers.google.com/ml-kit/vision/image-labeling/android)
- [Model index reference](https://developers.google.com/ml-kit/vision/image-labeling/label-map)
- [ML Kit SDK disclosure](https://developers.google.com/ml-kit/android-data-disclosure)
