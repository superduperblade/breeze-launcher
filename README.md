# breeze-launcher

Breeze OS home screen / launcher app for Raspberry Pi 5 (Android TV, Android 16 / API 36).
Kotlin + Jetpack Compose for TV (Material 3).

## Build

Prereqs: JDK 17+ (JDK 21 used), Android SDK platform 37.2 (`platforms;android-37.2`) + build-tools 37.0.0. `minSdk`/`targetSdk` stay 36 to match the Android 16 Pi 5 device image.

```bash
export ANDROID_HOME=/mnt/aosp/android-sdk
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Status: initial scaffold. Features (Jellyfin rows, profiles, app list, themes, remote input) are being implemented.
Always "implemented, untested" until Phase 13 hardware testing.

Media client: **Wholphin** (`https://github.com/damontecres/Wholphin`, GPL-2.0) is the default Jellyfin client to be preinstalled; the launcher links media actions to Wholphin rather than the official Jellyfin app.
