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

## Everyday development

For the authorized Pixel 4 XL running CalyxOS Android 12 with microG, unlock
the intended profile and use its device serial from `adb devices`:

```sh
scripts/check-launch --development "$SERIAL" 31
```

This installs or updates the debug APK for the current Android user with
`adb install -r` (keeps app data), starts the launcher and checks for visible
FreeFSM text. It skips Google package and account screening. **Development
runs do not count as Google-free verification.**

## Device checks

Use fresh, unlocked test devices with USB debugging authorized. Choose AOSP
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
  FreeFSM text in the launched app's UI hierarchy. Repeat on a supported
  physical Google-free phone with its own serial and API. Confirm the OS
  has no Play Services, microG or Google account before testing; the script
  also screens for common packages and Google accounts.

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
