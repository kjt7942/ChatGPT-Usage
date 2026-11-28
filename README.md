# Codex Usage Personal

Android home-screen widget for monitoring Codex usage. Based on [Codex Usage for Android v0.1.21](https://github.com/guberm/Codex-Usage-Android/tree/v0.1.21) under the MIT license.

Open **Actions → Build personal APK** to run the workflow and download `codex-usage-personal-debug`. Unzip the artifact and install `app-debug.apk` for testing. Sign in on the phone using the code displayed in the app, then add the widget. The build needs no ChatGPT credentials. The app uses the upstream usage endpoint and encrypts OAuth tokens on the device.

## In-app updates

The app checks the latest stable GitHub release when opened and on demand. It offers the release APK download, and Android confirms installation. The currently installed and new APK must use the same signing certificate and an increasing Android version code.

For signed releases, create a dedicated Android signing key and add `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` as repository Actions secrets. Use the same key for every release. The normal build also signs `app-debug.apk` with this key when the secrets are set, so a new debug APK installs over the previous one without uninstalling. Bump both Android version fields and push a matching tag such as `v0.1.23`. The workflow then publishes `ChatGPT-Usage.apk` as the update asset. Debug APKs from the normal build are for testing.
