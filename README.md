# breeze-launcher

Breeze OS home screen / launcher app for Raspberry Pi 5 (Android TV, Android 16 / API 36).
Kotlin + Jetpack Compose for TV (Material 3).

## Build

Prereqs: JDK 17+ (JDK 21 used), Android SDK platform 37.2 (`platforms;android-37.2`) + build-tools 37.0.0.
`minSdk`/`targetSdk` stay 36 to match the Android 16 Pi 5 device image.

```bash
export ANDROID_HOME=/mnt/aosp/android-sdk
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Implemented (untested until Phase 13)

- Compose for TV home screen: full-screen hero backdrop, Continue Watching and Latest Additions rows
  loaded from the Jellyfin API, progress bars, dynamic Apps row.
- D-pad focus navigation everywhere; first item focused automatically; Back never closes Home.
- Jellyfin login (`/Users/AuthenticateByName`), resume/latest rows, authenticated image loading.
- Jellyfin token encrypted with AES-GCM using a key in the Android Keystore (not stored in plaintext).
- Profiles (local-only or Jellyfin-connected), profile switching, Settings overlay.
- Two themes: Glass Dark and Airy Light (persisted).
- Settings auto-update toggles (persisted) for both **Wholphin** (`com.github.damontecres.wholphin`)
  and **Jellyfin** (`org.jellyfin.androidtv`). Both apps are listed in the Apps row when installed.
  Actual updater engine (GitHub Releases API checks + installs) is a later phase.
- Media card click launches Wholphin (preinstalled media client); Jellyfin app is also available in Apps.

Media client: **Wholphin** (`https://github.com/damontecres/Wholphin`, GPL-2.0) is the default Jellyfin client;
the official **Jellyfin for Android TV** app (`jellyfin/jellyfin-androidtv`) is kept as a second option.

Status: implemented, untested. First-boot setup wizard will be a separate component in a later phase.
