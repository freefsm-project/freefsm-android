# Interim integration checks — #26, #28–31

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

No physical checks were run for this revision. The earlier #26 and #30
device evidence applies to the builds recorded there. Recheck the populated
migration and scheduling changes (including delayed safe lookup and mixed
Sync status) on a Google-free phone before claiming physical coverage here.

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
