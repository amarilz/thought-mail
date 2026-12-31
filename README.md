# ThoughtMail

ThoughtMail is a Kotlin Multiplatform app for sending short voice notes to your own inbox. The capture screen opens directly to Record. At the first tap, allow microphone access to start recording. Stop opens the review screen. Play is optional. Confirm moves the complete AAC/M4A file into the private pending directory, and Discard removes the draft after confirmation. Confirmed notes survive relaunch; interrupted drafts may be lost.

Recording continues when the app moves to the background, up to 60 seconds. Playback pauses when the app loses focus. Android uses a microphone foreground service during capture, and iOS uses the audio background mode. Confirmed notes are sent one at a time, oldest first, using the settings current at the start of each attempt. The email subject contains the recording time in UTC, to the second, and the body contains the audio size and a mandatory transcript. TinyASR runs on the device and automatically selects Italian or English for each recording. The M4A stays attached. If recognition fails or returns empty text, the note stays in the queue until Retry or Delete. The app stores the transcript privately for retries and deletes it with the note. An in-flight attempt can finish in the background. New attempts start only in the foreground.

The home screen lists waiting notes with their duration and size below Record and shows the reason delivery stopped. Delete removes a note after confirmation. The list is hidden while recording and reviewing. Retry resumes the blocked note. A network failure, interrupted upload or explicit refusal pauses the whole queue across launches. Saving corrected credentials also unlocks an authentication failure. If the complete message was transmitted but the final reply was lost, ThoughtMail automatically retries that note once with the same Message-ID. A second missing reply requires manual Retry. Duplicates are possible. The app persists SMTP acceptance before deleting the audio, so a failed cleanup does not trigger a resend.

## Email settings

Tap Set up email (Email settings once configured) and enter your settings. Gmail uses your email address and app password. Other provider supports a separate SMTP username, implicit TLS (default port 465) and required STARTTLS (default port 587). The sender supports the PLAIN authentication mechanism inside the verified TLS session. The same email address is used for both sender and recipient.

Save stores the configuration on the device. Android encrypts it with an Android Keystore key and writes it to the app's no-backup directory. iOS stores it as a device-only Keychain item accessible while unlocked. Saving the first configuration starts delivery of waiting notes when the app is active.

## Build

- Both builds require Python 3, curl, and Rust with Cargo (edition 2024). The first build downloads the pinned [TinyASR](https://github.com/dkaraush/tinyasr) source and models into build/asr. The models are bundled for offline use.
- Android requires NDK 28.2.13676358, the Rust target aarch64-linux-android, an ARM64 device or emulator, SDK 37.1 and supports Android 11 (API 30) and later. Run `./gradlew :androidApp:assembleDebug` or launch the androidApp configuration in Android Studio.
- iOS requires the Rust targets aarch64-apple-ios and aarch64-apple-ios-sim and Xcode on an Apple Silicon Mac. Open `iosApp/iosApp.xcodeproj` and run the iosApp scheme. The minimum deployment target is iOS 18.5.
- Both apps use the identifier `com.amarildo.thoughtmail`.

## Local SMTP integration test

On an Apple Silicon Mac, install the Android and iOS SDKs, an iPhone 17 simulator runtime, Python 3, OpenSSL with support for `req -addext`, and FFmpeg. Make `adb` available on PATH and start one Android emulator. From the repository root run:

```sh
python3 tests/smtp/run.py
```

The runner creates a synthetic AAC/M4A recording, a short-lived localhost certificate and a random test password in a temporary directory. Two loopback listeners exercise implicit TLS and STARTTLS independently on random ports. Android uses a test-scoped trust store and ADB reverse forwarding. iOS uses a disposable simulator with the test certificate installed. The runner removes its forwarding rules, simulator and temporary files on normal completion.

On each platform, one process saves the synthetic credential and a fresh process reads it from the platform vault before sending. Both clients call the shared Kotlin SMTP sender. The receiver checks the envelope, authentication, subject, attachment name and MIME type, and compares the decoded attachment with the original bytes before issuing its final acceptance. The runner checks FIFO order under both TLS modes. It drops two successive final replies and separately rejects a message after upload, verifies the stopped state, then checks manual retry and local cleanup. It does not use a personal mailbox or send traffic to a mail provider.

## IntelliJ integration runners

Open the repository root in IntelliJ IDEA (or Android Studio), sync Gradle, then select a shared configuration in **Run → Edit Configurations** or the run dropdown.

- **androidIntegrationTest** runs the shared JVM tests, Android capture UI tests and queue-to-SMTP tests. Start one Android emulator first. Its shell entry point is `androidApp/run-integration-tests.sh`.
- **iosIntegrationTest** runs the shared iOS tests, capture XCTest suite and queue-to-SMTP tests. Its Gradle entry point is `./gradlew :iosIntegrationTest`. The capture suite uses the booted simulator or creates a disposable iPhone 17 when none is booted. With multiple simulators, pass `-PiosSimulator=<UDID>` to Gradle.

The capture runners install a separate `com.amarildo.thoughtmail.integration` app. SMTP fixtures run under their own test identities. Both configurations print individual test names, outcomes and durations in the Run tool window. Full device test logs are saved under `build/android-integration/` and `build/ios-integration/`. Both configurations return a failing exit code if any suite fails. Python 3, FFmpeg and OpenSSL with `req -addext` must be available to the IDE process. The Android configuration uses the Shell Script plugin and finds adb on PATH or in the configured Android SDK.

## GitHub releases

Pushing to `main` publishes a source release titled `ThoughtMail X.Y.Z`. You can also run the Release workflow manually on `main`. Set `MARKETING_VERSION` in `iosApp/Configuration/Config.xcconfig` before merging a new release and keep Android's `versionName` in sync. Version `1.0` maps to the Git tag `v1.0.0`. An existing published release is skipped. Release notes group Conventional Commits since the previous release.
