#!/usr/bin/env bash
set -euo pipefail
[[ ${ANDROID_SERIAL:?} =~ ^emulator-[0-9]+$ ]]
device() { adb -s "$ANDROID_SERIAL" "$@"; }
device shell getprop ro.build.fingerprint
packages=$(device shell pm list packages)
accounts=$(device shell 'dumpsys account | grep -oE "Accounts:|type=com\.google"')
[[ $packages == *package:android* && $accounts == *Accounts:* ]]
[[ ! $packages =~ com\.google\.android\.(gms|gsf)|com\.android\.vending|org\.microg ]]
[[ $accounts != *type=com.google* ]]
echo "Google-free API $(device shell getprop ro.build.version.sdk)"
device install -r app/build/outputs/apk/debug/app-debug.apk
device install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

step() {
    local output
    output=$(device shell am instrument -w -r -e g2Step "$1" -e g2Id "$id" \
        -e class org.freefsm.android.G2 \
        org.freefsm.android.debug.test/androidx.test.runner.AndroidJUnitRunner)
    echo "$1: $output"
    if [[ $1 == die-* ]]; then
        grep -Fq "boundary=$1" <<< "$output"
        grep -Fq 'Process crashed' <<< "$output"
    else
        grep -Fq "passed=$1" <<< "$output"
        grep -Fq 'OK (1 test)' <<< "$output"
    fi
}

for point in before-local after-local; do
    id=$(cat /proc/sys/kernel/random/uuid)
    step "die-$point"
    if [[ $point == before-local ]]; then
        step empty
    else
        step pending
    fi
done
step race
step confirmed

for point in before-start after-start before-remote after-remote; do
    id=$(cat /proc/sys/kernel/random/uuid)
    step save
    step "die-$point"
    case $point in
        before-start) step pending ;;
        after-start) step uncertain-unsent ;;
        before-remote) step uncertain-rolled-back ;;
        after-remote) step uncertain-committed ;;
    esac
    step reconcile
    if [[ $point == before-remote ]]; then
        step confirmed-after-retry
    else
        step confirmed
    fi
done
