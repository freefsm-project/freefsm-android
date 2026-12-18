# Interim integration checks — #15–22, #26, #28–31

FreeFSM 0.1.0 (1), Room v4, controlled Stage 2 receivers and fictional
changes. Server version: N/A. These checks cover the encrypted local store,
Compose and Android scheduling. Live receipt and batch conformance require G6.

## Reproduction

Build each variant separately. Finish both emulator runs before switching
variants in a checkout: Gradle uses the same debug output paths.

```sh
./gradlew --max-workers=2 -PrecordsCheck :app:assembleDebug :app:assembleDebugAndroidTest
# With ANDROID_SERIAL set on each fresh Google-free AOSP emulator:
bash scripts/check-storage-pressure

./gradlew --max-workers=2 -PschedulingCheck :app:assembleDebug :app:assembleDebugAndroidTest
# On separate fresh emulators, including a reboot and changes to connectivity:
bash scripts/check-scheduling
```

## Expected behavior

- #26/#28: open a populated encrypted v3 store with the v4 opener. Preserve
  the snapshot, cursor, original edits, guards and links. Keep a confirmed
  ancestor's receipt past 90 days for rejected and blocked descendants.
  Look up both uncertain and interrupted original IDs. Submit only the
  already safe retry, once, including across another reopen.
- #28/#30: after a lost reply and a safe lookup, persist a bounded retry.
  Verify an automatic WorkManager wake without another manual trigger,
  the original ID and content, and no immediate resend. Check the batch
  deadline on either side of the boundary and preserve the retry budget
  across delayed lookups.
- #29/#30: distinguish review-only work from a mix of review and scheduled
  retry in Sync now. Reopen and save a blocked follow-up without promising
  sync. Show cancellation impact for fictional edits, add another dependent
  edit during review, refuse the stale preview and require fresh confirmation.
  Only the selected unsent edit is cancelled; its descendants stay blocked.
- #29/#31: refresh retains overlays for outstanding work and drops them
  after cancellation. Confirm receipt timestamps against supplied clocks
  for both individual and batch submissions; reopen and prune strictly
  after the 90-day boundary.

## Builds and scope

Based on `1145c0d`, interim sources `f34b825`. The default debug build,
instrumentation assembly, unit tests, lint and unsigned release assembly
passed offline. The emulator variants used separate output trees.

| Debug application suffix | APK SHA-256 | Instrumentation SHA-256 |
| --- | --- | --- |
| `.records` | `9f83fbc146a8781e19b29d2085acccf17cd0692a8818cb6a815e84b36b981be2` | `7579555911f13ed3318a4fee55630a07de4ab31f526e539bd296b04a91fb17cf` |
| `.scheduling` | `657c3c211c0caaedfe9adeefb47241570b6efda6fa55ab582fd01f0ab9b3b37f` | `3ed6874f6a73e7b942e47267eab20b9191d761ee5935ececbb6d688da2c6ec26` |

No physical checks were run for those interim APKs. The earlier #26 and #30
device evidence applies to the builds recorded there. See the later
[physical recheck](#physical-d-recheck) for coverage on `83820f3`.

## Observed on Google-free AOSP x86_64

Android 12/API 31 `SE1A.220826.006.A1/10064458` and Android 17/API 37
`CE2A.260420.051.A3/16571990`: `check-storage-pressure` passed **36 test
executions plus four intentional process deaths on each**. The v3 snapshot,
recovery, blocked form, cancellation, batch timing, refresh and receipt
retention scenarios above matched expectations. The first v3 fixture
expected insertion order instead of the store's ID order; the counts above
are from the corrected build.

`check-scheduling` passed on both images. Five trigger tests included the
real automatic safe retry (after at least 15 seconds, original edit, one
confirmation, no further deadline) and terminal-only versus mixed Sync now
messages. Three retry queue checks included exhaustion across delayed
lookups. The competing-store and migration suites also passed. Observed
upper bounds from reconnect to effect, without forcing work:

| API | After reboot | Foreground return |
| --- | --- | --- |
| 31 | 4,334 ms | 1,350 ms |
| 37 | 8,022 ms | 2,303 ms |

An independent baseline trace showed `RUNNING_UNLOCKING` after
`sys.boot_completed` on API 37. The updated emulator script rechecks the
same foreground user with a 60-second readiness deadline before reconnecting.
Host controls accepted unlocking followed by unlocked, rejected the wrong
user immediately and rejected persistent unlocking at timeout. API 37
`check-scheduling` passed again (7,710 ms after reboot, 3,350 ms on
foreground return); this boot was already unlocked at the first probe.
App/test SHA-256:
`d01838ce3a39d04e9b1f48ce572b157ca497fae8c430133bfb35eec36fd3a160` /
`ed3a2b58ba3cf9e56bec265bb6d2b35b12526e6ad888fa3ebe90671ed031d131`.

## Early acceptance and diagnostics

See [early acceptance checks](../../README.md#early-acceptance-checks) for
the checked-in emulator commands. Use default debug APKs, not a scheduling
or records build. The runner requires successful instrumentation summaries
with the expected counts. The earlier `18-run` relied on the adb exit code,
which was zero even on an assertion failure. Host checks rejected empty
output, zero or partial counts, an ignored test and captured failure output.

On both AOSP images above, the pre-optimization app (`f34b825` production
sources, debug SHA-256 `a858d15381f346c69cf7bb0b9b43b0a5d581caa4d3de9bf806112439d066f34e`)
passed launcher, navigation (2), forms (6), presentation (4), diagnostics
(7 plus 1 seed), the real offline picker/chooser and `history` (4,999,988
canonical bytes retained, then cleared). The real picker file and chooser
matched the exact preview; Back returned without selecting a recipient.
Live split screen exercised rotation, resize, Back, both apps resumed and
checked Dark, Light and System appearance against visible background colors.
API 31's launcher returned no accessibility tree in Recents, so its menu
uses the documented emulator layout and the assertions inspect the actual
split result. These runs used intermediate instrumentation; no production
account or server was involved.

### Regional visibility (#18)

API 37 reproduced four failures in eight regional runs across keyboard
and clock changes. The Compose tree contained both the exact corrected input
and `9.007.199.254.740.993,10 USD`. Waiting five seconds still failed.
In a six-run bounds probe, every failure (4) reported a 107 px window
offset and a 211 px wrap-content host with global bounds ending at y=211;
the total's window bounds were y=275–318. Both passing runs had zero offset
and y=168–211. The fixture now uses a full-window column with safe drawing
padding and retains the original immediate visibility and error assertions.

With `65fd4cf`, `regional` passed twice per API on fresh emulators: all
eight two-test invocations per API (keyboard enabled/disabled, Tokyo 12h
and Honolulu 24h). App SHA-256 `97d88b4120f1df40cf901db0c5a5bb03ba02e6cf4a5959fc1643b6462279d5d0`;
test SHA-256 `6b5b88bbeaaf88f152adf65ca6de97eb337df9f2bbecb7205d9a7aa25d8d571e`.

### Capacity and isolation (#21–22)

`8c54341` production sources, default debug SHA-256
`97d88b4120f1df40cf901db0c5a5bb03ba02e6cf4a5959fc1643b6462279d5d0`.
`diagnostics` passed 9 tests plus 1 seed and the real picker and chooser on
each image. The diagnostic test APK (`ca91351406b68669e0e81a5c7e2c4b1098b6464465200b66a281d29ec7a23337`)
also contained a temporary, unused regional failure probe, since removed.

The earlier API 31 investigation measured **19,232 ms** from opening to
composition at capacity, split between history processing and formatting.
The new capacity test also timed out at 10 seconds on the old implementation.
The committed test measures from the Diagnostics action until a preview
row is observable, so the intervals are similar but not identical. With
178,571 repeated canonical events plus an older row and malformed input,
the preview appeared in **1,413 ms on API 31 and 2,245 ms on API 37**.
Every exported occurrence matched the preview and the sanitized file
matched the byte cap. These timings are for this repeated-event fixture,
not a bound for arbitrary distinct histories.

Mixed-event export retained order, multiplicity and the original region
after mutating the source list and default format locale. Small shares,
read-only large streams, cancellation, unavailable handlers and revocation
of new stream opens after clearing all passed. Clearing and reopening left
an encrypted pending edit, its bytes, cursor, predecessor and completed
receipt intact. Targeted history JVM tests and lint passed. No new physical
diagnostics or split-screen checks were performed on those builds.

## Physical D recheck

2026-12-18 · Pixel 4 XL, Android 12/API 31 `SQ1D.220205.003` with microG ·
`83820f3`, 0.1.0 (1), isolated `org.freefsm.android.debug.pixelcheck83820f3`.
Same [app and instrumentation hashes as #81](81.md#physical-d--2026-12-18).
This counts for D; clean Google-free AOSP coverage remains independently
required. All receivers and edits were fictional.

| Instrumentation | Observed |
| --- | --- |
| `PairingStoreTest.versionThreeKeepsReceiptsAndReconcilesInterruptedWorkBeforeReplay` | 1/1, 29.805 s. Populated encrypted v3→v4 migration matched the expectations above across reopen, including two lookups and only one safe send. |
| `SyncTriggerTest` | 5/5, 106.451 s. Launch, durable save, Sync now, exhausted edit recovery, review-only versus mixed status and automatic retries passed. Safe lookup set a deadline at least 15 s out; the original edit retried once with one receipt and no remaining deadline. |
| `RetryQueueTest` | 3/3, 14.080 s. Controlled clocks verified delayed lookup, throttle and retry budget across exhaustion. |
| `DiagnosticExportTest.mixedReportKeepsItsOriginalEventsAndRegionThroughExport` | 1/1, 2.960 s. In-memory export preserved event order, multiplicity and original formatting region. |

The migration fixture is not an offline upgrade from a signed prerelease.

### Physical follow-up — same Pixel, 2026-12-18

Manual D journeys, not a run of the screened emulator or secondary-user
scripts. Wi-Fi was initially on, mobile data and airplane mode off.
Disabled Wi-Fi and verified no active default network for offline checks.

**Scheduling.** Installed the archived `interim14-sched-recheck` pair
(`d01838ce…` / `ed3a2b58…`, full hashes above) as fresh `.debug.scheduling`
packages for the unlocked foreground user. USB powered, active standby
bucket, no device-idle exemption. Used `ReconciliationTest` with the
fictional receiver; no forced jobs or live server.

- Foreground: `seed` passed offline. Launched the app, checked an empty
  effects ledger and resumed activity, then enabled Wi-Fi. Observed
  `c05b9cdc-882a-4e81-b22d-f0c19f95054b` within 8.5 s from the enable
  command including polling. After four more seconds `confirmed` passed:
  exactly that effect and receipt, no pending edit and one enqueued
  30-minute CONNECTED periodic request.
- Reboot preparation: offline `seed` and `queued` passed for
  `22a06578-a745-4a61-a530-eeee157cb903`. Verified the pending ID,
  periodic constraint and empty ledger. Reopened offline, went Home,
  rechecked no default network and no effect, then rebooted.
- **Post-boot, unassisted:** after operator unlock, verified the same
  device and foreground user, increased boot count, both installed APK
  hashes, no default network and an empty ledger. Restored Wi-Fi without
  launching FreeFSM. No effect within the 180 s observation window.
  JobScheduler showed connectivity satisfied but `TIMING_DELAY` and
  `WITHIN_QUOTA` unsatisfied, with standby bucket `NEVER` and over
  18 minutes until the earliest run. Continued observing without
  intervention. At 91 s past that earliest time the ledger was still
  empty and the job still not ready with both constraints unsatisfied.
- **Post-boot, eligibility restored:** returned only the isolated scheduling
  package to its pre-reboot `ACTIVE` standby bucket with
  `am set-standby-bucket --user 0 org.freefsm.android.debug.scheduling active`.
  Without launching the app or forcing a job, observed the original ID
  within 32.81 s of that change; quota was satisfied and the next run
  scheduled about 30 minutes out. Four seconds later `confirmed` passed
  (1/1, 2.084 s): one matching effect and receipt, no pending edit and
  one enqueued CONNECTED 30-minute request. This verifies automatic
  reconciliation after restoring eligibility, **not** an unassisted
  post-reboot pass on this Pixel. See [#30](30.md) for the separate
  physical run on a different phone.

Final device check: Wi-Fi on with an active default network, mobile data
and airplane mode off, portrait lock 0, auto-rotate off, night mode on,
stay-awake setting 7, native 1440×3040 and scheduling bucket `ACTIVE`.

**Diagnostics.** Verified the installed isolated `83820f3` pair against
the [#81 hashes](81.md#physical-d--2026-12-18). Offline, the remaining
eight tests passed: `DiagnosticExportTest` excluding the previously
covered mixed report (6/6, 27.415 s), `BlockedDiagnosticsTest` (1/1,
5.672 s), `AccountDiagnosticsTest` (1/1, 4.553 s). Capacity preview
appeared in 3,667 ms. Passed the same stream, cancellation, error,
MediaStore snapshot and encrypted-work isolation expectations above.

- Used the Account test's fictional failures for the real system dialogs.
  The initial host UI dump failed to parse; a fresh read showed the build,
  Sync and file transfer rows. Saved through DocumentsUI to the previously
  absent `Download/FreeFSM-diagnostics.txt`. The app reported success and
  file bytes matched the three-row preview. Removed that test file.
  Android's resumed ChooserActivity displayed identical text. Back without
  selecting a recipient returned to the unchanged preview, still offline.
- Applied the `check-early.py history` input to the isolated app. Exactly
  4,999,988 canonical bytes remained. Clear diagnostics removed the private
  history file and showed “No recent failures on this device.”

**Window changes.** On the same isolated build, Time → Sync retained
Sync across portrait to landscape rotation. Back selected Time; rotating
back retained Time. Recents → Split screen with Settings resized Account
from full height to the upper pane. Both activities were resumed at each
appearance selection. Dark, Light and System each showed the corresponding
checked option and matched the full-screen dominant background for that
option (Display P3 screenshot RGB `19/29/28`, `247/250/249`, `19/29/28`;
system night mode on). Exited split, restored System and verified the
original portrait lock. Resize was via split, not a display-size override.
