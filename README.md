# UniMate

Your Smart University Companion

UniMate is a native, offline-first Android app for university timetables, lecture reminders, and attendance. Phase 01 opens on an empty Home screen and lets students set the appearance to light, dark, or the device setting.

## Set up the project

1. Use JDK 17 or 21 and set `JAVA_HOME` to its installation directory. Android Studio users can select the JDK in the IDE's Gradle settings.
2. Install Android SDK Platform 35, Build Tools 35.0.0, and Platform Tools with Android Studio's SDK Manager or `sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"`. Accept the applicable licenses.
3. Open the repository root in Android Studio, or point `ANDROID_HOME` at your SDK. Android Studio can set the SDK path in the ignored `local.properties`.
4. Sync Gradle or run the wrapper from the repository root. The first build needs network access to fetch the wrapper distribution and dependencies. The installed app runs offline.

The app ID and namespace are `com.unimate.app`. The minimum SDK is 26 (Android 8.0), and the compile and target SDKs are 35 (Android 15). The wrapper pins Gradle 8.10.2, and [the version catalog](gradle/libs.versions.toml) pins the build plugins and libraries.

## Build and verify on Windows

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. Unit test results are in `app/build/reports/tests/testDebugUnitTest/index.html`, and the lint report is at `app/build/reports/lint-results-debug.html`.

With an API 26+ emulator running or a USB debugging device connected, verify the Home empty state, navigate to Settings, switch appearance, and relaunch to check that the preference persists.

```powershell
adb devices -l
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n com.unimate.app/.MainActivity
```

## Measure the release APK

`.\gradlew.bat assembleRelease` applies R8 code optimization and resource shrinking. It produces an unsigned APK for local size checks. Measure the final signed artifact before distribution against the target of 15,000,000 bytes.

```powershell
(Get-Item app/build/outputs/apk/release/app-release-unsigned.apk).Length
```

## Development

The [roadmap and requirements](docs/ROADMAP.md) describe the planned ten phases, architecture, and verification expectations. Keep signing material, credentials, SDK paths, and local build artifacts out of Git. Work in feature branches, verify before committing, and merge through review into `develop`. `main` is the stable branch.
