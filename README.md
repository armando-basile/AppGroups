<div align="center">

# App Groups

**Group your Android apps into popups and open them from the home screen with a single tap.**

Create folders of apps that look and behave like any other launcher icon: a custom label, a custom icon, and a clean bottom-sheet popup with the apps you chose, in the order you chose.

[![CI](https://github.com/armando-basile/AppGroups/actions/workflows/ci.yml/badge.svg)](https://github.com/armando-basile/AppGroups/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/armando-basile/AppGroups?display_name=tag&sort=semver)](https://github.com/armando-basile/AppGroups/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/armando-basile/AppGroups/total)](https://github.com/armando-basile/AppGroups/releases)
[![Last commit](https://img.shields.io/github/last-commit/armando-basile/AppGroups)](https://github.com/armando-basile/AppGroups/commits/main)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)

[**Download the latest APK**](https://github.com/armando-basile/AppGroups/releases/latest) · [Features](#features) · [Screenshots](#screenshots) · [Install](#install) · [Build from source](#build-from-source)

</div>

<p align="center">
  <img src="docs/screenshots/groups.png" alt="App Groups: the list of app groups" width="220">
  <img src="docs/screenshots/popup.png" alt="App Groups: the popup with the apps of a group" width="220">
  <img src="docs/screenshots/reorder.png" alt="App Groups: drag and drop to reorder apps" width="220">
</p>

## Why App Groups?

Launcher folders are great until you want the same tidy look *everywhere*: on every home screen page, with a label and icon you control, and without a heavy widget. App Groups gives each group of apps its own home screen icon and opens the apps in a fast popup.

- Fewer icons on your home screen, with the apps one tap away.
- One group per theme: work, banking, streaming, smart home, health, social, tools.
- Free to use, with no ads, no accounts, no analytics and no tracking. The only network access is the optional update check against this repository.

## Features

- **Unlimited groups** with your own **label** and **icon**.
- **Two kinds of icons**: use the icon of any installed app, or pick a symbol from the built-in Material icon set on a colour of your choice.
- **Popup with your apps** in a bottom sheet: choose 3, 4 or 5 columns and 3, 4 or 5 visible rows, then scroll for the rest.
- **Web apps (PWA) in your groups**: add any site by its address — App Groups fetches its icon and the popup opens it like any other app. Nothing gets installed and nothing is added to your home screen.
- **Drag and drop ordering** to place every app exactly where you want it.
- **Preview** a group from the app before adding anything to the home screen.
- **Home screen widget (1x1)** that is drawn to look like a launcher icon and has **no corner badge**. Icon size and label size are adjustable to match your launcher.
- **Notification badges (optional)** showing active notification counts on app icons inside the popup and their combined total on 1x1 home widgets.
- **Pinned shortcut** as an alternative when you need an icon where a widget can't go. Some launchers add a small app badge to shortcuts.
- **Backup and restore** to a folder you choose, or to any location offered by the system file picker, including **Google Drive**. The app remembers the file and updates it next time.
- **In-app updates** from GitHub Releases: check manually or at startup, with a SHA-256 and signature check before anything is installed.
- **Apps are read through the official launcher APIs**, which also cover other user profiles on the device.
- **Dark and light theme**, Material You dynamic colours, English and Italian.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/groups.png" alt="List of app groups with preview and add-to-home buttons" width="200"><br><sub>Your groups</sub></td>
    <td align="center"><img src="docs/screenshots/popup.png" alt="Popup showing the apps of the Google group" width="200"><br><sub>The popup</sub></td>
    <td align="center"><img src="docs/screenshots/editor.png" alt="Group editor with label, colour and symbol icon picker" width="200"><br><sub>Label and icon</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/reorder.png" alt="Reorder screen with draggable app icons" width="200"><br><sub>Drag and drop ordering</sub></td>
    <td align="center"><img src="docs/screenshots/settings.png" alt="Settings with popup grid size, widget look and updates" width="200"><br><sub>Settings and updates</sub></td>
    <td></td>
  </tr>
</table>

## Install

1. Download `AppGroups-vX.Y.Z.apk` from the [latest release](https://github.com/armando-basile/AppGroups/releases/latest).
2. Open it on your phone. Android asks you to allow installing apps from your browser or file manager: this is expected for apps that are not on Google Play.
3. **If Google Play Protect blocks the installation** (*"App blocked to protect your device"*): because App Groups declares `BIND_NOTIFICATION_LISTENER_SERVICE` for the optional notification badges and is distributed outside Google Play, Play Protect's Enhanced Fraud Protection may block sideloading from a browser or file manager without showing an *"Install anyway"* button. You can install it in either of these ways:
   - **Via ADB from a computer (recommended, no need to disable Play Protect):**
     ```bash
     adb install -r AppGroups-vX.Y.Z.apk
     ```
   - **Directly on the phone:** open **Google Play Store → profile icon → Play Protect → ⚙ (Settings)**, temporarily turn off **Scan apps with Play Protect**, install the APK, and turn Play Protect back on immediately afterwards.
4. Open **App Groups**, tap **+**, name the group, choose an icon and the apps, then save.

**Requirements:** Android 8.0 (API 26) or newer.

Each release also ships a `.sha256` file, so you can verify the download:

```bash
sha256sum -c AppGroups-vX.Y.Z.apk.sha256
```

### Add a group to the home screen

**Widget (recommended, no badge).** Long-press the home screen, open **Widgets**, find **App Groups**, drag the 1x1 widget to a free cell and pick the group. Open **Settings** in the app to match the icon and text size to your launcher.

**Pinned shortcut.** Tap the home icon next to the group in the list and confirm. On some devices you first have to allow *Home screen shortcuts* for the app in the system settings. Some launchers draw a small badge on pinned shortcuts: that is done by the launcher and cannot be turned off by the app.

### Notification badges

Notification badges are **optional** and disabled by default. When enabled, each app icon in the popup shows its active notification count and each **1x1 home widget** shows the total count for the apps in that group (pinned shortcuts do not support dynamic badges). App Groups only reads package names and notification counts — never notification text or content.

To enable them:

1. Open **App Groups → Settings → Notification badges** and turn on **Show notification badges**.
2. Tap **Open notification access** and enable **App Groups**.
3. **If Android 13+ denies access** (*"Restricted setting"* / *"Access denied"*): sideloaded apps have restricted settings locked by default. To unlock it:
   1. Return to **App Groups → Settings → Notification badges** and tap **Open app info** (or open *Android Settings → Apps → App Groups*).
   2. Tap the **⋮** menu in the top-right corner and select **Allow restricted settings** (on some devices, such as Realme UI / Android 15–16, this option may appear at the bottom of the *App info* page), then confirm with your PIN or fingerprint.
   3. Go back, tap **Open notification access**, and enable **App Groups**.

### Updates

Open **Settings → Updates** to check for a new version, or turn on *Check for updates at startup*. When a newer release exists the app downloads it, verifies it and hands it to the system installer. Android asks once for the *Install unknown apps* permission.

### Backup and restore

Tap the cloud icon in the group list.

- **Local folder:** choose a folder once, then use **Back up now** and **Restore**.
- **File or Google Drive:** **Save to file** opens the system picker where you can choose Drive. Next time, **Update saved backup** overwrites the same file.

The backup is a single `AppGroupsConfigs.json` with groups, apps, order, icons and look settings. Home screen widgets are not part of it, so add them again after restoring on a new device.

## Compatibility

Developed and tested on a Realme GT 7T running Realme UI 7.0 (Android 16). It uses only public Android APIs, so it should work on other devices with Android 8.0 or newer, but behaviour of home screen widgets and pinned shortcuts depends on the launcher.

## Build from source

You need JDK 21 and the Android SDK (platform 36).

```bash
git clone https://github.com/armando-basile/AppGroups.git
cd AppGroups

# debug build
./gradlew assembleDebug

# unit tests and lint
./gradlew testDebugUnitTest lintDebug
```

The usual tasks (debug/release builds, tests, lint, install on a device) are wrapped in `./dev.sh`, which also picks a JDK 21 when the system default is too new for Gradle. The build commands accept the app version, so a new APK can actually install over the one already on the device (Android refuses equal or lower `versionCode`):

```bash
./dev.sh debug                 # assembleDebug with the Gradle defaults
./dev.sh debug v1.4.0          # versionName 1.4.0, versionCode 1004000 (same formula as the release workflow)
./dev.sh install --bump        # installs a debug build with versionCode = installed + 1
./dev.sh debug --code 42 --name 1.5.0-rc1
./dev.sh ci                    # tests + lint + debug build, like CI
./dev.sh help                  # all commands
```

Release builds are signed with a key read from the environment (`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`). Without them a local `assembleRelease` falls back to the debug key.

### Publishing a release

Pushing a tag like `v1.2.3` runs the [release workflow](.github/workflows/release.yml), which builds and signs the APK and publishes it with its checksum. The version name and code come from the tag, so no file needs to be edited.

```bash
git tag v1.2.3
git push origin v1.2.3
```

The repository needs these Actions secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`. Keep the keystore safe: an app can only be updated by a build signed with the same key.

## Tech stack

Kotlin, Jetpack Compose with Material 3, `LauncherApps` and `ShortcutManager`, App Widgets, `NotificationListenerService`, `PackageInstaller`, GitHub Actions.

## Contributing

Bug reports and ideas are welcome: please [open an issue](https://github.com/armando-basile/AppGroups/issues). Pull requests run the CI workflow (unit tests, lint and a debug build).

## Keywords

Android app folders, app groups, app launcher popup, home screen shortcuts, app drawer organizer, launcher folder widget, group apps on home screen.
