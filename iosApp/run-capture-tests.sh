#!/bin/sh
set -eu
device=${1:?Pass a booted disposable simulator UDID}
cd "$(dirname "$0")/.."
bundle=com.amarildo.thoughtmail.integration
project=iosApp/iosApp.xcodeproj
destination="platform=iOS Simulator,id=$device"
xcodebuild -project "$project" -scheme iosAppIntegrationTests -destination "$destination" THOUGHTMAIL_APP_ID="$bundle" -derivedDataPath build/xcode-capture build-for-testing
xcrun simctl install "$device" build/xcode-capture/Build/Products/Debug-iphonesimulator/ThoughtMail.app
xcrun simctl privacy "$device" grant microphone "$bundle"
xcodebuild -project "$project" -scheme iosAppIntegrationTests -destination "$destination" THOUGHTMAIL_APP_ID="$bundle" -derivedDataPath build/xcode-capture -parallel-testing-enabled NO test-without-building
