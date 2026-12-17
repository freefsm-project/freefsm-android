# Launch evidence — [#15](https://github.com/freefsm-project/freefsm-android/issues/15)

## Android 12 minimum — current build

2026-12-17 · debug 0.1.0 (1), `org.freefsm.android.debug` · unpaired, local
launch. APK SHA-256: `ba75a9a75702ff25496ab222a06419092ce420709d8ccf98f84d413f865eac74`.

| Scenario | Expected | Observed |
| --- | --- | --- |
| Debug APK | Minimum API 31, target API 37, launcher entry point | Passed. `scripts/check-launch` assembled the APK and Build Tools 37.0.0 confirmed both levels and `org.freefsm.android.MainActivity`. |
| Development only: Pixel 4 XL, CalyxOS Android 12 / API 31 with microG | Strict mode refuses; `--development` installs and shows FreeFSM | Passed. Strict screening refused before installation. First install and in-place update for the current user both returned `Success`, `Status: ok` and `FreeFSM visible` in the debug package's UI hierarchy. This is not Google-free evidence. |
| E: AOSP Android 11 / API 30 | `INSTALL_FAILED_OLDER_SDK` and no debug package afterwards | Not run. |
| E: AOSP Android 12 / API 31 and latest stable Android 17 / API 37 | Google-free install and visible launch on each | Not run. |
| D: supported Google-free physical phone | Strict install and visible launch | Pending for this APK. Only the development phone was authorized. |

The local SDK lacks the emulator and system images, and `/dev/kvm` is
unavailable. Run the [device checks](../README.md#device-checks) on a working
emulator host and a fresh Google-free phone.

## Historical only — Android 14 minimum (before baseline change)

2026-12-17 · debug 0.1.0 (1), `org.freefsm.android.debug` · server: not
applicable (unpaired, local launch). **Physical check passed.** Required
emulator evidence remains blocked.

| Scenario | Expected | Observed |
| --- | --- | --- |
| Linux host, Temurin 21, Gradle 9.9.4 | Resolve Android dependencies and merge launch manifest | `:app:dependencies --configuration debugRuntimeClasspath` resolved without Play Services or microG. `:app:processDebugMainManifest` passed; merged manifest has min 34, target 37, exported MAIN/LAUNCHER and no Internet permission. |
| Debug APK | Build and verify packaged SDK levels and entry point | `scripts/check-launch` passed. Build Tools 37.0.0 reported minimum API 34, target API 37 and launcher `org.freefsm.android.MainActivity`. APK SHA-256: `a1bfacf14fa0341eb71bbe1fcfd5d7407b5dee009599af47590813ffa2dc7471`. |
| Below minimum: Pixel 4 XL, Android 12 / API 31 | Android rejects installation with `INSTALL_FAILED_OLDER_SDK` | Passed with the APK above. The current user's install returned `INSTALL_FAILED_OLDER_SDK`; no debug package was present before or after. |
| E: AOSP x86_64 Android 14 / API 34 rev 4 | Install and show FreeFSM without Google services or account | Blocked before boot: the QEMU main loop hung. |
| E: AOSP x86_64 Android 17 / API 37.0 rev 6 | Install and show FreeFSM without Google services or account | Blocked before boot: the emulator segfaulted. |
| E: AOSP x86_64 API 33 rev 2 | Android rejects installation with `INSTALL_FAILED_OLDER_SDK` | Blocked before boot: the emulator segfaulted. |
| D: Pixel 9 Pro XL, GrapheneOS Android 17 / API 37 | Visible launch with no Google account, Play Services or microG | Passed with the APK above. The fresh foreground user passed the package and account checks. `scripts/check-launch` installed for that user, started `MainActivity` (`Status: ok`) and found `FreeFSM` in the debug app's UI hierarchy. |

The E attempts used Android Emulator 37.3.10 with software CPU emulation
(KVM unavailable) and SwiftShader. The debug APK prepared at `28a33c6` had
SHA-256 `c534ab39bd282dd6408e4c647ae87384d46561561f3134012e9da0eda8b3a6ae`.
No emulator booted, so there was no install or app launch result.

Repeat the [device checks](../README.md#device-checks) on a working emulator host.
