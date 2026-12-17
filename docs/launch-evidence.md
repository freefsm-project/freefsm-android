# Google-free launch — [#15](https://github.com/freefsm-project/freefsm-android/issues/15)

2026-12-17 · debug 0.1.0 (1), `org.freefsm.android.debug` · server: not
applicable (unpaired, local launch). **Blocked**: required E and D evidence
is incomplete.

| Scenario | Expected | Observed |
| --- | --- | --- |
| Linux host, Temurin 21, Gradle 9.9.4 | Resolve Android dependencies and merge launch manifest | `:app:dependencies --configuration debugRuntimeClasspath` resolved without Play Services or microG. `:app:processDebugMainManifest` passed; merged manifest has min 34, target 37, exported MAIN/LAUNCHER and no Internet permission. |
| Debug APK | Build and verify packaged SDK levels and entry point | `scripts/check-launch` passed. Build Tools 37.0.0 reported minimum API 34, target API 37 and launcher `org.freefsm.android.MainActivity`. APK SHA-256: `a1bfacf14fa0341eb71bbe1fcfd5d7407b5dee009599af47590813ffa2dc7471`. |
| Below minimum: Pixel 4 XL, Android 12 / API 31 | Android rejects installation with `INSTALL_FAILED_OLDER_SDK` | Passed with the APK above. The current user's install returned `INSTALL_FAILED_OLDER_SDK`; no debug package was present before or after. |
| E: AOSP Android 14 / API 34 and Android 17 / API 37 | Install and show FreeFSM without Google services or account | Emulator results pending. |
| D: Pixel 9 Pro XL, GrapheneOS Android 17 / API 37 | Visible launch with no Google account, Play Services or microG | Blocked: the current profile still has Play Services and Play Store. No install or launch attempted. |

Run the [device checks](../README.md#device-checks) on an eligible physical phone.
