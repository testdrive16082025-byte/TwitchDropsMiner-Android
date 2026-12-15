# Twitch Drops Miner for Android

An unofficial Android port of [DevilXD/TwitchDropsMiner](https://github.com/DevilXD/TwitchDropsMiner), designed to automatically watch Twitch streams and collect Drops rewards directly from your Android device.

Manage campaigns, choose priority games, automatically switch between eligible streamers, and track your Drops progress — all from your phone.

## Features

- **Twitch Authentication** — Sign in using your Twitch account or manually enter an authentication token.
- **Automatic Drops Mining** — Automatically finds eligible streams and watches them to earn Drops.
- **Automatic Reward Claiming** — Claims rewards when the required watch time is completed.
- **Campaign Tracking** — View active campaigns, available Drops, and watch progress.
- **Channel Selection** — Automatically searches for eligible streamers and switches channels when necessary.
- **Priority Games** — Choose which games should receive mining priority and arrange them in your preferred order.
- **Game Exclusions** — Add games to a blacklist to prevent the miner from selecting them.
- **Mining Filters** — Configure the miner to focus exclusively on priority games.
- **Background Operation** — Continue mining using an Android foreground service with a persistent notification.
- **Progress Monitoring** — Track current activity, watched time, and claimed rewards.

## Screenshots

<!-- Add screenshots here -->

## Requirements

- Android 8.0 (API 26) or newer.
- Internet connection.
- Twitch account.

## Installation

1. Download the latest APK from the [Releases](../../releases) page.
2. Install the APK on your Android device.
3. Open Twitch Drops Miner.
4. Sign in to your Twitch account.
5. Select your preferred games and configure mining priorities.
6. Start the miner.

## Building from Source

### Requirements

- JDK 17
- Android SDK
- Gradle 8.11.1

### Build

Clone the repository:

```bash
git clone YOUR_REPOSITORY_URL
cd YOUR_REPOSITORY_DIRECTORY
```

Build the debug APK:

```bash
gradle assembleDebug
```

The APK will be generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### GitHub Actions

The project includes a GitHub Actions workflow that automatically builds a debug APK when changes are pushed to the `main` or `master` branch.

You can also trigger a build manually through the Actions tab.

## Important Notes

- This is an unofficial third-party application and is not affiliated with, endorsed by, or sponsored by Twitch.
- The application relies on Twitch's internal GraphQL API. Changes to Twitch's API may affect functionality.
- Background operation may depend on Android battery optimization and device-specific restrictions.
- Keep your Twitch authentication token private. Do not share it with anyone.

## Credits

- [DevilXD/TwitchDropsMiner](https://github.com/DevilXD/TwitchDropsMiner) — Original Twitch Drops Miner project.
- [Twitch](https://www.twitch.tv/) — Streaming platform and Drops system.

## Disclaimer

This project is provided for educational and personal use. Use it at your own risk.
