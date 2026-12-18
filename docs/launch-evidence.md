# Launch evidence — [#15](https://github.com/freefsm-project/freefsm-android/issues/15)

The manifest observations below apply to the recorded builds. The current
app declares `INTERNET` and `ACCESS_NETWORK_STATE`; unpaired launch still
works offline. See the [interim checks](evidence/interim-14.md).

The “Development only” label below reflects the rule at the time of the
run. Under the [current device checks](../README.md#device-checks), the
Pixel 4 XL with microG qualifies for D. Its launch does not establish E.

## Android 12 minimum

2026-12-17 · debug 0.1.0 (1), `org.freefsm.android.debug` · unpaired, local
launch (no server). APK SHA-256 by run:

- Local build and both physical phones: `ba75a9a75702ff25496ab222a06419092ce420709d8ccf98f84d413f865eac74`.
- AOSP x86_64 emulators at `2ab9e06`: `9ea5741201ef4bf6bbd9b83b3e401750718acb7a7718abe16682dd596315c9f8`.

| Scenario | Expected | Observed |
| --- | --- | --- |
| Debug APK | Minimum API 31, target API 37, launcher entry point | Passed. `scripts/check-launch` assembled the APK and Build Tools 37.0.0 confirmed both levels and `org.freefsm.android.MainActivity`. |
| Development only: Pixel 4 XL, CalyxOS Android 12 / API 31 with microG | Strict mode refuses; `--development` installs and shows FreeFSM | Passed. Strict screening refused before installation. First install and in-place update for the current user both returned `Success`, `Status: ok` and `FreeFSM visible` in the debug package's UI hierarchy. This is not Google-free evidence. |
| E: AOSP Android 11 / API 30 | `INSTALL_FAILED_OLDER_SDK` and no debug package afterwards | Passed. Android rejected installation with `INSTALL_FAILED_OLDER_SDK`; the package was absent before and after (`PASS 30`). |
| E: AOSP Android 12 / API 31 | Google-free install and visible launch | Passed. Strict package and account checks passed, installation returned `Success` and, despite `am start -W` reporting `Status: timeout`, the UI check found `FreeFSM` in the debug package (`FreeFSM visible`, `PASS 31`). |
| E: AOSP Android 17 / API 37 (latest stable) | Google-free install and visible launch | Passed with KVM. Strict screening passed, installation returned `Success` and `MainActivity` cold-started in 565 ms (`Status: ok`). It held focus and the UI hierarchy showed `FreeFSM` in `org.freefsm.android.debug`. |
| D: Pixel 9 Pro XL, Android 17 / API 37 | Google-free in-place update and visible launch | Passed. Installation returned `Success`, `MainActivity` started in 682 ms (`Status: ok`), and the UI hierarchy showed `FreeFSM` in `org.freefsm.android.debug`. |

The Pixel 9 Pro XL had the historical API 34 minimum APK documented below.
After verifying the installed APK hash, package name and matching signing
certificate, we used `adb install --user "$user" -r` to preserve app data.
The same foreground user passed the strict package and account checks before
the update and after launch: no Play Services, Play Store, Google Services
Framework, microG or Google account detected.

**Emulator coverage is complete.** The API 37 KVM run (`kvm-evidence.log`,
`kvm-check.log`, `ui1.xml`) reused the cached APK from the API 30 and 31
checks (`matrix-2ab9e06.log`) without rebuilding. Its SHA-256 matched the
emulator build above. Both phones used the local build listed above.

### Software emulation without KVM

Earlier API 37 software runs did not verify visible launch. In
`matrix-2ab9e06.log`, Settings held focus after the launch timed out.
In `retry-2ab9e06.log`, Android's activity and window services were
unavailable before installation.

On Linux x86_64 with Android Emulator 37.3.10, `-gpu swangle` let all three
images boot without KVM. Create a fresh AOSP **default** AVD as in the
[device checks](../README.md#device-checks), then replace the emulator command
with the following (`api` is `30`, `31` or `37.0`):

```sh
ANDROID_I_WANT_MY_TCG=yes "$ANDROID_HOME/emulator/emulator" \
  -avd "freefsm-$api" -accel off -gpu swangle -no-window -no-snapshot \
  -no-audio -cores 2 -memory 2048 -skin 480x800 -no-boot-anim
```

Boot took about 5–7 minutes. In another terminal, set `SERIAL` to the AVD
from `adb devices` and `api` to the same image version. Once
`adb -s "$SERIAL" shell getprop sys.boot_completed` returns `1`, run:

```sh
adb -s "$SERIAL" shell input keyevent KEYCODE_WAKEUP
adb -s "$SERIAL" shell wm dismiss-keyguard
adb -s "$SERIAL" shell input keyevent HOME
scripts/check-launch "$SERIAL" "${api%%.*}"
```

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
