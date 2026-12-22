#!/bin/sh
set -eu
device=${1:?Pass a booted disposable simulator UDID}
cd "$(dirname "$0")/.."
project=iosApp/iosApp.xcodeproj
destination="platform=iOS Simulator,id=$device"
xcodebuild -project "$project" -scheme iosAppIntegrationTests -destination "$destination" -derivedDataPath build/xcode-capture build-for-testing
xcrun simctl install "$device" build/xcode-capture/Build/Products/Debug-iphonesimulator/ThoughtMail.app
xcrun simctl privacy "$device" grant microphone com.amarildo.thoughtmail
xcodebuild -project "$project" -scheme iosAppIntegrationTests -destination "$destination" -derivedDataPath build/xcode-capture -parallel-testing-enabled NO test-without-building
