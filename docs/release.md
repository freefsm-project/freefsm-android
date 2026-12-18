# APK distribution

**Official signer — custodian-approved public certificate SHA-256:**

`36082850ac8a55964d9321033a287f2dc1dfe072fcd8e29096d4e5d4ba716f40`

The [restore and signing drill](evidence/80.md) passed on 2026-12-18 UTC.
Do not repeat setup or regenerate the key. **Distribution remains blocked**
pending custody and device evidence. Signer approval does not authorize
further signing or publication.

The official channel is [FreeFSM Android Releases](https://github.com/freefsm-project/freefsm-android/releases).
Use **Pre-release** for installation and upgrade trials. Stable publication
requires [final certification](https://github.com/freefsm-project/freefsm-android/issues/84).

## Stable update discovery

For stable releases, increase the three-part numeric `versionName` as well
as `versionCode`. Tag the reviewed commit with that exact name or its
`v`-prefixed form (for example `v1.2.0`). Use unpadded decimal components
of at most nine digits. Supply readable release notes in the GitHub body.
Keep preview builds marked **Pre-release**. The app queries the official
repository's `releases/latest` endpoint and compares numeric components
locally. Drafts, prereleases and unrecognized tags cannot offer an update.

Under **Account**, **Check for updates** makes a one-time request. Automatic
checks default off; enabling them checks immediately and on new app launches.
The setting belongs to this installation, independent of server pairing.
Disabling cancels an active check and stops automatic requests. An available
version appears in Jobs and Account. **Not now** dismisses the result;
only **Open release on GitHub** requests an external page. Download and
Android installation remain separate user actions. See [evidence](evidence/81.md).

## Before the first public build

The FreeFSM project owns one dedicated, long-lived production signing key.
The human leading the [project map](https://github.com/freefsm-project/freefsm-android/issues/7#issuecomment-6132451392)
is its initial custodian. The custodian must:

1. Maintain the key on a protected signing station, separate from developer
   and CI machines. Use a dedicated encrypted keystore outside source and
   build trees. Restrict access to named release custodians with individual
   accounts and MFA; keep credentials separately in the project vault.
   Review grants on handoff and revoke departing access.
2. Keep an encrypted offline recovery copy in a separate secured location,
   with separately recoverable credentials. Document holders, access approvals,
   recovery steps and signings in the private project register. Restore in
   isolation, sign a test build and verify against the original certificate
   before first use and after custody changes. On loss or suspected compromise,
   stop publication and escalate to project owners. A new key is not a drop-in
   replacement.
3. Export the **public certificate** as DER (`keytool -exportcert -keystore
   "$STORE" -alias "$ALIAS" -file release.der`). Compare `sha256sum release.der`
   independently with the restored certificate and confirm it differs from
   development. Commit the reviewed 64-digit lowercase SHA-256 fingerprint
   in this document before publication. Distribute it independently to
   operators. Never bootstrap trust from the APK being checked.

Record only public fingerprint, approval and recovery drill date/result in
public evidence. Keep secrets out of Git, Gradle, workflows, command arguments,
logs and release assets. Use interactive password prompts on the station.

## Build and sign

Use the [build prerequisites](../README.md#build-and-inspect). From a clean,
reviewed commit set `versionName` to the intended release version and ensure
`versionCode` exceeds **every** published code, including prereleases. Commit
those changes before building. Keep `org.freefsm.android` for every release;
development uses `org.freefsm.android.debug`.

```sh
./gradlew :app:assembleRelease
scripts/test-release
unsigned=app/build/outputs/apk/release/app-release-unsigned.apk
sha256sum "$unsigned"
```

`scripts/test-release` exercises verification with temporary test material.
Never distribute its output. Record the commit and unsigned hash, transfer
the unsigned APK to the signing station, and verify that hash against the
approved build record. Use trusted Build Tools 37.0.0 and the reviewed checker.
Set `unsigned` to the transferred file, `STORE` and `ALIAS` locally, `PIN` to
the independently recorded certificate digest and `apk` to a fresh output path.

```sh
tools="$ANDROID_HOME/build-tools/37.0.0"
"$tools/zipalign" -c -P 16 4 "$unsigned"
"$tools/apksigner" sign --ks "$STORE" --ks-key-alias "$ALIAS" \
  --v4-signing-enabled false --out "$apk" "$unsigned"
scripts/check-release "$apk" "$PIN"
```

Stop on any failure. Compare printed version and code with the approved
record and verify the prior official APK with the same pin. For the first
prerelease use the custody record alone. Never modify a signed APK.

Keep a prerelease handoff record: approved commit/tag, version code and name,
unsigned build SHA-256, approved signed SHA-256, independently trusted public
certificate pin, prior official baseline (release URL, hash and highest code),
and the fresh download URL, digest and comparison result. Use prior code `0`
only for the first prerelease. Record hashes as 64 lowercase hex digits.

## Distribution and installation trial

1. Verify `gh repo view --json nameWithOwner` returns `freefsm-project/freefsm-android`.
   On the official Releases page create a draft at the reviewed tag/commit.
   Mark **Pre-release**, disable latest, attach only the signed APK and include
   its SHA-256, public signer digest, version/code, changes, Android minimum,
   tested server/API versions, required capabilities/server upgrades and
   supported forward app upgrade paths. Identify untested combinations and
   limitations explicitly. Obtain custodian approval before publishing.
2. Download from that prerelease page to a fresh location. For a strict
   comparison use the approved record, **not** values read from the download:
   `scripts/check-release "$download" "$PIN" "$code" "$name" "$signed_sha256" "$prior_code"`.
   This also requires a code above the baseline. The two-argument check only
   verifies signing, package and SDK/build constraints. Retain the verified
   download and record for the next in-place upgrade.
3. Follow the [device checks](../README.md#device-checks) for all three trials:
   clean Google-free AOSP emulators at API 31 and latest stable (E), and
   any supported physical phone (D), including a Pixel 4 XL with microG.
   Every workflow must work without Google Play Services, a Google account,
   Firebase or microG. A Google-free phone is optional; both E runs are required.
   Transfer the verified bytes unchanged, open in Files, allow this source
   if required, confirm Android's install prompt and revoke that permission
   afterwards. Launch and verify FreeFSM appears. Repeat with a higher-code
   prerelease verified against the same pin; Android must offer an update
   and retain the installation. Never uninstall, clear storage or downgrade
   to work around rejection.
4. Record URLs, hashes, signer, versions, device model/image and OS, expected
   and observed installation and launch, and failures in [evidence](evidence/80.md).
   Exercise [offline upgrade preservation](https://github.com/freefsm-project/freefsm-android/issues/82)
   separately before certification. Missing required results block release.
