# Google-free launch — [#15](https://github.com/freefsm-project/freefsm-android/issues/15)

2026-12-17 · debug 0.1.0 (1), `org.freefsm.android.debug` · server: not
applicable (unpaired, local launch). **Blocked**: required E and D evidence
is incomplete.

| Scenario | Expected | Observed |
| --- | --- | --- |
| Linux host, Temurin 21, Gradle 9.9.4 | Resolve Android dependencies and merge launch manifest | `:app:dependencies --configuration debugRuntimeClasspath` resolved without Play Services or microG. `:app:processDebugMainManifest` passed; merged manifest has min 34, target 37, exported MAIN/LAUNCHER and no Internet permission. |
| Debug APK | Build and verify packaged SDK levels and entry point | `scripts/check-launch` stopped before compilation: Gradle requires user acceptance of the Android SDK license for Platform 37.2. No APK produced. |
| Below minimum: Pixel 4 XL, Android 12 / API 31 | Android rejects installation with `INSTALL_FAILED_OLDER_SDK` | Authorized, no existing debug package. No install attempted without a verified APK. |
| E: AOSP Android 14 / API 34 and Android 17 / API 37 | Install and show FreeFSM without Google services or account | No APK or running AVD; `/dev/kvm` absent on host. |
| D: Pixel 9 Pro XL, GrapheneOS Android 17 / API 37 | Visible launch with no Google account, Play Services or microG | No existing debug package. Ineligible: active profile lists Play Services and Play Store; device reports Google accounts. No installation attempted. |

Repeat the [device checks](../README.md#device-checks) after SDK setup.
Manifest inspection alone does not establish installation or launch.
