# FreeFSM Android

The unpaired Kotlin/Compose launch screen works offline without an account,
server or Google runtime services. The app declares `INTERNET` and
`ACCESS_NETWORK_STATE` for network access and connectivity checks.

## Build and inspect

Use JDK 21, Bash, `sha256sum` and the Android SDK. Set `JAVA_HOME` and
`ANDROID_HOME` and install `platform-tools`,
`platforms;android-37.2` and `build-tools;37.0.0` with SDK Manager. Review the
SDK license prompts locally. The Gradle wrapper downloads the pinned Gradle
distribution; the first build needs network access for build dependencies.

```sh
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
scripts/check-launch
```

This runs `./gradlew :app:assembleDebug`, prints the SHA-256 of
`app/build/outputs/apk/debug/app-debug.apk` and checks the packaged debug ID,
minimum Android 12 (API 31), target API 37 and launcher with `aapt2`. This is a build check
only. The debug ID is separate from the release ID.

For unsigned release builds, disposable signing checks, project key custody
and verifying official APKs, see [APK distribution](docs/release.md).

## Device checks

Every workflow must work without Google Play Services, a Google account,
Firebase or microG. Their presence on a phone does not disqualify it.

* **E — emulators:** verify every workflow on both clean Google-free AOSP
  Android 12 (API 31) and latest stable Android (currently 17, API 37).
  Keep package and account screening enabled. A failure without Google
  services blocks release even if the same workflow passes on a phone.
* **D — physical phone:** run representative integrated journeys and hardware
  checks on any supported phone (stable API 31+), including the Pixel 4 XL
  with microG. A Google-free phone is desirable but optional. Record the
  actual environment, scenario, build, model/OS, server version if applicable,
  expected and observed results or blocker. Omit serials and account data.

### Physical phone checks

Use only the authorized device and unlocked foreground test profile.
Set `SERIAL` from `adb devices`, `U` to the **approved** numeric user ID
and `API` to the expected API (31 on the CalyxOS Pixel 4 XL). Before each
phase confirm the model, profile and screen; stop on mismatch. After reboot
wait for the operator to unlock and return to the same profile.

```sh
adb -s "$SERIAL" shell getprop ro.product.model
adb -s "$SERIAL" shell am get-current-user
adb -s "$SERIAL" shell am get-started-user-state "$U"
```

The user must match `U` and report `RUNNING_UNLOCKED`. Scope installs and
instrumentation to `--user "$U"`. APK code is shared across users: only
update a dedicated test package known to be exclusive to that profile.
Do not clear data, uninstall or switch profiles to work around a refusal.

For a debug launch on a supported phone, including one with microG:

```sh
scripts/check-launch --development "$SERIAL" "$API"
```

This mode installs or updates (`-r`) for the current user, launches the
app and checks for visible FreeFSM text. Its “Development only” message
means it skips Google screening. Record the observed launch for D, never
as E or proof of a clean install or signed upgrade.

Older proof recipes (`check-storage`, G3, `check-g4`, `check-g5`,
`check-records`, `check-scheduling`) require a screened profile to reproduce
their original conditions. Keep their checks intact. On other phones use
the corresponding manual app journey for D and record only what it verifies.
If a scenario needs that specific harness, use a compatible test profile
or record the gap. Never run emulator-only helpers on a phone.

### Emulator launch checks

Use fresh, unlocked emulators with debugging authorized and no accounts. Choose AOSP
**default** system images, not Google APIs or Play Store images. For example,
using the SDK command-line tools on Linux x86-64, repeat for `30`, `31` and
`37.0` (the Android 17 AOSP image). Use the host's supported ABI.

```sh
api=31
image="system-images;android-$api;default;x86_64"
sdkmanager emulator "$image"
avdmanager create avd -n "freefsm-$api" -k "$image" -d pixel_6
"$ANDROID_HOME/emulator/emulator" -avd "freefsm-$api" -no-snapshot
```

After boot, unlock the device and get its serial from `adb devices`. In a
second terminal, supply that serial and the expected **integer** API:

```sh
scripts/check-launch emulator-5554 31
```

* Below 31, require `INSTALL_FAILED_OLDER_SDK` and no debug package afterwards.
  Use Android 11 (API 30) for the adjacent boundary.
* On API 31 and latest stable (API 37), require a successful install and visible
  FreeFSM text in the launched app's UI hierarchy. The script screens for
  common Google and microG packages and Google accounts. Never use
  `--development` for E.

Select the clean test profile explicitly before running. The check targets
the current Android user, refuses an existing debug install and leaves successful installations
in place. Use a fresh AVD or clean test device for another run. Record the
build hash, OS/image and outcome without serials or account data.

See [launch evidence](docs/launch-evidence.md) for current coverage.

### Early acceptance checks

Build the default pair with
`./gradlew --max-workers=2 :app:assembleDebug :app:assembleDebugAndroidTest`.
Run each mode on its own fresh, unlocked English AOSP emulator (API 31 or 37,
user 0, no accounts) with `ANDROID_SERIAL` set to that emulator:

```sh
python3 -u scripts/check-early.py ui
python3 -u scripts/check-early.py regional
python3 -u scripts/check-early.py split
python3 -u scripts/check-early.py history
```

`ui` checks launch, navigation, forms, presentation and offline diagnostics,
including the system picker and chooser. Use `diagnostics` for just the
offline diagnostics portion. `regional` changes keyboard, clock
and time-zone settings. `split` needs Pillow and the stock 1080×2400 phone
layout with three-button navigation; it rotates, resizes and runs alongside
Settings. `history` seeds and clears an oversized fictional diagnostic log.
Discard the emulator after each mode. See [interim evidence](docs/evidence/interim-14.md).
