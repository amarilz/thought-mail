# ThoughtMail

ThoughtMail is a Kotlin Multiplatform app for sending short voice notes to your own inbox. This milestone implements email settings and an authenticated SMTP attachment proof of concept. Recording, playback and the persistent delivery queue are planned.

## Email settings

Open the app and enter your settings once. Gmail uses your email address and app password. Other provider supports a separate SMTP username, implicit TLS (default port 465) and required STARTTLS (default port 587). The proof of concept supports the PLAIN authentication mechanism inside the verified TLS session. The same email address is used for both sender and recipient.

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
