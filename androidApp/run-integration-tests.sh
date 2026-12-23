#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

if ! command -v adb >/dev/null; then
    sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [[ -z "$sdk" && -f local.properties ]]; then
        sdk="$(sed -n 's/^sdk.dir=//p' local.properties)"
    fi
    export PATH="$sdk/platform-tools:$PATH"
fi
# Use the same emulator for instrumentation and for SMTP reverse forwarding.
serial="$(adb -e get-serialno)"
if [[ "$serial" != emulator-* ]]; then
    echo "Start one Android emulator before running androidIntegrationTest." >&2
    exit 1
fi
export ANDROID_SERIAL="$serial"
./gradlew :shared:testAndroidHostTest :androidApp:connectedIntegrationAndroidTest :shared:assembleAndroidDeviceTest \
    -Pthoughtmail.integration=true --console=plain
exec python3 tests/smtp/run.py --platform android --skip-build
