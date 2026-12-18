# RepForge

**Forge your strongest self.** RepForge is an offline Android training app. It uses the device date for age and workout selection. A fresh install starts with an empty workout history.

## Install

Install the signed release APK on an Android 8.0 or newer device. Open the APK on the phone, or use ADB once you have built it.

```powershell
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Weekly routine

| Day | Plan |
| --- | --- |
| Monday | Legs A |
| Tuesday | Push A |
| Wednesday | Pull A |
| Thursday | Legs B |
| Friday | Push B |
| Saturday | Pull B |
| Sunday | Optional active recovery or complete rest |

Training sessions show a five-minute treadmill warm-up and a ten-minute cooldown by default. The cooldown can be extended to 15 minutes, and both stages support custom duration, speed and incline targets. Resistance set logs use kilograms internally. Beginner mode caps eligible exercises at two sets. Settings can return individual days to full volume as you build up.

The app includes a 54-exercise library, 109 local illustrations, editable daily plans, persistent workout and timer state, history, progress charts, measurements, private photos, optional reminders, and front and rear muscle coverage. Progress charts use the recorded sets. Overload suggestions require two qualifying workouts and a two-day recovery interval. Assistance is recorded as a counterweight.

## Build and verify

Open the project directory in Android Studio Rabbit 2 or later with Android SDK Platform 36 and SDK Build Tools 36.0.0. Select a supported JDK such as JDK 21 for Gradle. The wrapper pins Gradle 9.6.0. Set `ANDROID_HOME` or let Android Studio create `local.properties`. The first build needs access to Google Maven and Maven Central to obtain build dependencies. [Android Studio and Gradle compatibility](https://developer.android.com/build/releases/about-agp).

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
.\gradlew.bat connectedDebugAndroidTest
```

Use `bash gradlew` in place of `.\gradlew.bat` on macOS or Linux. Instrumentation tests require an Android emulator or connected device.

## Signed release

On Windows, run the release script with `-CreateKey` for the first release. It creates a local signing key and runs the unit tests and release lint when `-Verify` is supplied. For subsequent releases, use the same key and run the script without `-CreateKey`.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/build-release.ps1 -CreateKey -Verify
```

The signed APK is written to `app/build/outputs/apk/release/app-release.apk`. The keystore and its Windows-protected password are stored under `%LOCALAPPDATA%\RepForge\signing`. Keep a secure backup of the key and its passphrase for future updates. On other platforms, supply `REPFORGE_SIGNING_STORE` and `REPFORGE_SIGNING_PASSWORD` for a PKCS#12 keystore with alias `repforge`, then run `assembleRelease`. [Android app signing](https://developer.android.com/studio/publish/app-signing.html).

To set an initial profile for a personal build, place a JSON file at `app/src/main/assets/data/profile.local.json` with a `profile` object and optional `weightKg` number. The profile supports `name`, `dob` as YYYY-MM-DD, `height` in centimeters, `gymTime` as HH:MM, `days` as ISO weekday numbers, `occupation`, and `lifestyle`. The file is Git-ignored and packaged into the local APK, so distribute that APK only to its intended recipient. Without this file, users can enter their details under Profile.

To move data from a debug-signed installation to a release signed with a different key, save a backup from Settings first. Uninstall the debug build, install the release, then restore that backup. [Android app signing and updates](https://developer.android.com/studio/publish/app-signing.html).

The asset validator requires Python and Pillow. It checks every program, guide, step reference, WebP decode, and duplicate-image condition. The contact sheet can be regenerated from the checked-in images.

```powershell
python -m pip install Pillow
python tools/exercise_assets.py --contact docs/exercise-contact-sheet.png
```

- [Exercise illustration contact sheet](docs/exercise-contact-sheet.png)
- [Artwork provenance and prompt set](docs/ASSETS.md)

## Storage and privacy

Room persists the profile, plans, workout snapshots, measurements, and photo references in private SQLite storage. DataStore holds preferences. Photos are copied into app-private storage. Each session stores its own exercise order and targets so later plan edits preserve historical records. Workout and timer state survive process restarts.

Use Settings to save a full JSON backup with photos, export a data-only JSON file, or export completed workout rows as CSV. Restoring a backup replaces local data after confirmation. RepForge validates the backup before applying it. The import size limit is 48 MB. Backup files contain personal data and are saved to the storage location you select. Automatic cloud backup is disabled.

Optional reminder delivery is subject to Android's notification permission and ordinary alarm batching. The app itself does not request internet access.

