#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
device=${1:-}
if [ -z "$device" ]; then
    devices=$(xcrun simctl list devices booted | sed -nE 's/.*\(([[:xdigit:]-]{36})\) \(Booted\).*/\1/p')
    case "$devices" in
        '') device=$(xcrun simctl create "ThoughtMail Capture" com.apple.CoreSimulator.SimDeviceType.iPhone-17)
            trap 'xcrun simctl delete "$device"' EXIT
            xcrun simctl bootstatus "$device" -b ;;
        *'
'*) echo "Select a booted simulator with -PiosSimulator=<UDID>." >&2; exit 1 ;;
        *) device="$devices" ;;
    esac
fi
iosApp/run-capture-tests.sh "$device"
python3 tests/smtp/run.py --platform ios --skip-build
