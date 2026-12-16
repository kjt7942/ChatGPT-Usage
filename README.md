# Codex Usage Personal

Android home-screen widget for monitoring Codex usage. Based on [Codex Usage for Android v0.1.21](https://github.com/guberm/Codex-Usage-Android/tree/v0.1.21) under the MIT license.

Open **Actions → Build personal APK** to run the workflow and download `codex-usage-personal-debug`. Unzip the artifact and install `app-debug.apk` for testing. Sign in on the phone using the code displayed in the app, then add the widget. The build needs no ChatGPT credentials. The app uses the upstream usage endpoint and encrypts OAuth tokens on the device.

## Claude and Antigravity usage

The app does not sign in to Claude: Anthropic does not allow third-party apps to do that. Instead, `tools/claude_usage_collector.py` runs as part of the Claude Code status line on your computer and uploads only the 5-hour and weekly percentages and reset times.

1. Create a secret gist containing a file named `claude-usage.json`, and put its id in `~/.config/claude-usage/gist_id`. The collector uploads with the signed-in `gh` CLI.
2. In `~/.claude/settings.json`, set the status line command to run the collector: `python3 /path/to/tools/claude_usage_collector.py`. If you already have a status line, pass the same stdin to both.
3. In the app, choose **Set Claude data address** and enter `https://gist.githubusercontent.com/<user>/<gist id>/raw/claude-usage.json`.

For Antigravity, sign in with `agy login`, then run `tools/antigravity_usage_collector.py` from cron (for example every 10 minutes). It reads `agy usage --json`, which makes no model call, and uploads `antigravity-usage.json` to the same gist. Enter that file's raw address under **Set Antigravity data address**. The widget shows the first quota group; the app lists all of them.

Claude values update while Claude Code is in use. To keep them current at other times, install `tools/claude_usage_collector.py` as `~/.config/claude-usage/collector.py` and run `tools/claude_usage_poll.py` from the same folder with cron (for example every 5 minutes). A secret gist is unlisted, not private: anyone who has the address can read it.

## In-app updates

The app checks the latest stable GitHub release when opened and on demand. It offers the release APK download, and Android confirms installation. The currently installed and new APK must use the same signing certificate and an increasing Android version code.

For signed releases, create a dedicated Android signing key and add `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` as repository Actions secrets. Use the same key for every release. The normal build also signs `app-debug.apk` with this key when the secrets are set, so a new debug APK installs over the previous one without uninstalling. Bump both Android version fields and push a matching tag such as `v0.1.23`. The workflow then publishes `ChatGPT-Usage.apk` as the update asset. Debug APKs from the normal build are for testing.
