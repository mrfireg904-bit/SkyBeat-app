# SkyBeat — Offline Android Music Player

A modern, lightweight Android music player built with **Kotlin**, **Jetpack Compose**, and **Media3 ExoPlayer**, styled in **Sky Blue, White, and Crimson Red**.

## Features
- **All Phone Audio Files:** Scans all device audio tracks via `MediaStore.Audio` (`READ_MEDIA_AUDIO` on Android 13+, `READ_EXTERNAL_STORAGE` on Android 12 and below).
- **Sorting by Name & Time:** Sort tracks alphabetically by **Name**, by **Duration** (length), or by **Date Added** (ascending or descending), plus instant search filtering.
- **Sleep Timer:** Built-in countdown timer presets (`5`–`60` min), custom slider (`1`–`120` min), and an **End of current track** mode.
- **Dark Mode:** Instant Light / Dark theme toggle persisted across launches.
- **Exact Playback Resumption:** Automatically saves the active audio track and exact playback position (on pause, seek, periodic ticks, and when swiping the app away from Recents) so reopening the app restores the track right at that duration on the home screen.

---

## Installing from GitHub

### Option 1: Download pre-built APK via GitHub Actions / Releases
1. Push this repository to GitHub (or create a release tag such as `git tag v1.0.0 && git push origin v1.0.0`).
2. Open the **Actions** tab (or **Releases** page for tagged builds) in your GitHub repository.
3. Download **`SkyBeat-APK`** (`SkyBeat-debug.apk`) and install it on your Android phone (enable *Install unknown apps* if prompted).

### Option 2: Build APK locally from source
```bash
# Generate debug.keystore once if not present
keytool -genkeypair -v -keystore debug.keystore -storepass android \
  -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 \
  -validity 10000 -dname "CN=Android Debug,O=Android,C=US"

# Build installable APK
./gradlew :app:assembleDebug
```
The generated APK will be at:
`app/build/outputs/apk/debug/app-debug.apk`
