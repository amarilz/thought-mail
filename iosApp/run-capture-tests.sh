#!/bin/sh
set -eu
device=${1:?Pass a booted disposable simulator UDID}
cd "$(dirname "$0")/.."
bundle=com.amarildo.thoughtmail.integration
project=iosApp/iosApp.xcodeproj
destination="platform=iOS Simulator,id=$device"
mkdir -p build/ios-integration
logs=$(mktemp -d "build/ios-integration/run.XXXXXX")
echo "Full Xcode build log: $logs/build.log"
xcodebuild -project "$project" -scheme iosAppIntegrationTests -destination "$destination" THOUGHTMAIL_APP_ID="$bundle" -derivedDataPath build/xcode-capture build-for-testing > "$logs/build.log" 2>&1 || {
    tail -n 40 "$logs/build.log" >&2
    exit 1
}
xcrun simctl install "$device" build/xcode-capture/Build/Products/Debug-iphonesimulator/ThoughtMail.app
xcrun simctl privacy "$device" grant microphone "$bundle"
python3 iosApp/report-test-progress.py "$logs" xcodebuild -project "$project" -scheme iosAppIntegrationTests -destination "$destination" THOUGHTMAIL_APP_ID="$bundle" -derivedDataPath build/xcode-capture -parallel-testing-enabled NO test-without-building
