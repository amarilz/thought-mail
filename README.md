# ThoughtMail

ThoughtMail is a Kotlin Multiplatform app for sending short voice notes to your own inbox. The capture screen opens directly to Record. At the first tap, allow microphone access to start recording. Stop opens the review screen. Play is optional. Confirm moves the complete AAC/M4A file into the private pending directory, and Discard removes the draft. Confirmed notes survive relaunch; interrupted drafts may be lost.

Recording continues when the app moves to the background, up to 60 seconds. Playback pauses when the app loses focus. Android uses a microphone foreground service during capture, and iOS uses the audio background mode. The pending queue currently stores confirmed audio locally. Automated delivery from this queue is a separate milestone; the SMTP integration test exercises the sender independently.

## Email settings

Open Email settings and enter your settings once. Gmail uses your email address and app password. Other provider supports a separate SMTP username, implicit TLS (default port 465) and required STARTTLS (default port 587). The proof of concept supports the PLAIN authentication mechanism inside the verified TLS session. The same email address is used for both sender and recipient.

Save stores the configuration on the device. Android encrypts it with an Android Keystore key and writes it to the app's no-backup directory. iOS stores it as a device-only Keychain item accessible while unlocked. Saving settings does not send an email.

## Build

- Android requires SDK 37.1 and supports Android 11 (API 30) and later. Run `./gradlew :androidApp:assembleDebug` or launch the androidApp configuration in Android Studio.
- iOS requires Xcode on an Apple Silicon Mac. Open `iosApp/iosApp.xcodeproj` and run the iosApp scheme. The minimum deployment target is iOS 18.5.
- Both apps use the identifier `com.amarildo.thoughtmail`.

## Local SMTP integration test

On an Apple Silicon Mac, install the Android and iOS SDKs, an iPhone 17 simulator runtime, Python 3, OpenSSL with support for `req -addext`, and FFmpeg. Make `adb` available on PATH and start one Android emulator. From the repository root run:

```sh
python3 tests/smtp/run.py
```

The runner creates a synthetic AAC/M4A recording, a short-lived localhost certificate and a random test password in a temporary directory. Two loopback listeners exercise implicit TLS and STARTTLS independently on random ports. Android uses a test-scoped trust store and ADB reverse forwarding. iOS uses a disposable simulator with the test certificate installed. The runner removes its forwarding rules, simulator and temporary files on normal completion.

On each platform, one process saves the synthetic credential and a fresh process reads it from the platform vault before sending. Both clients call the shared Kotlin SMTP sender. The receiver checks the envelope, authentication, subject, attachment name and MIME type, and compares the decoded attachment with the original bytes before issuing its final acceptance. The runner expects four distinct accepted messages. It does not use a personal mailbox or send traffic to a mail provider.

## Capture tests

Use disposable simulators with their microphone input configured for testing. The integration tests exercise the real platform recorders and create local notes.

- Android UI tests: `./gradlew :androidApp:connectedDebugAndroidTest` with an emulator running.
- iOS UI tests: `iosApp/run-capture-tests.sh <booted-simulator-udid>`.
- Shared capture state tests: `./gradlew :shared:testAndroidHostTest`.
