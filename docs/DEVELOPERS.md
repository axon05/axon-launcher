# Developer guide

Everything you need to build, debug and release Axon Launcher. For what the launcher does and how to install it,
see the [README](../README.md).

- [Building](#building)
- [Setting up a TV over ADB](#setting-up-a-tv-over-adb)
- [Debug and test commands](#debug-and-test-commands)
- [Logs](#logs)
- [Releases and automatic updates](#releases-and-automatic-updates)
- [Project layout](#project-layout)

## Building

Requirements: the Android SDK (`android/local.properties` with `sdk.dir=…`) and JDK 17 or newer.

```bash
cd android
./gradlew assembleDebug testDebugUnitTest      # debug build and unit tests
./gradlew assembleRelease                      # shrunk release build
```

Release builds are signed with the key in `~/.config/axon-launcher/signing.properties` when that file exists:

```properties
storeFile=/home/you/.config/axon-launcher/release.jks
storePassword=…
keyAlias=axon
keyPassword=…
```

Without it, release builds use the debug key. Keep the release key backed up: updates only install over a build
signed with the same key.

## Setting up a TV over ADB

```bash
adb connect <tv-ip-address>
adb install -r android/app/build/outputs/apk/release/app-release.apk

# Home button service and notification access
adb shell settings put secure enabled_accessibility_services app.axon.launcher/app.axon.launcher.KeyRemapService
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener app.axon.launcher/app.axon.launcher.MediaNotificationService

# Optional: lets the launcher keep its services enabled after updates and restarts
adb shell pm grant app.axon.launcher android.permission.WRITE_SECURE_SETTINGS
```

Android TV may hide accessibility settings for sideloaded apps; `adb shell appops set app.axon.launcher
ACCESS_RESTRICTED_SETTINGS allow` unlocks them.

### Language

The launcher follows the TV's language. To test another language for the launcher only:

```bash
adb shell cmd locale set-app-locales app.axon.launcher --locales ja-JP   # any supported language
adb shell cmd locale set-app-locales app.axon.launcher --locales ""      # back to the TV's language
```

## Debug and test commands

All commands go through one broadcast. Only senders holding the `DUMP` permission (ADB or root) can use it, so
other apps on the TV can't change anything.

```bash
adb shell am broadcast -a app.axon.launcher.action.CONFIG <extras>
```

| Extras | What it does |
|---|---|
| `--ez debug true` | Logs every window change and the key code of every remote button. `false` turns it off. |
| `--ez demo true` | Demo view for screenshots: every profile shows as "Axon" without a picture, the clock shows 4:20 PM and popular apps come first. Kept until `--ez demo false`. |
| `--ez simulateUpdate true` | Opens the update window with a made-up version 9.9.9 and a Lorem ipsum changelog. **Update** runs a six-second fake download with the progress bar; nothing is installed. **Later** ends the simulation. |
| `--es front <packages>` | Puts these apps at the front of the automatic home row, in this order. Example: `--es front com.netflix.ninja,com.google.android.youtube.tv` |
| `--es searchIn <package> --es query <term>` | Runs an in-app search exactly like the search screen. Example: `--es searchIn com.spotify.tv.android --es query 'Queen'` |
| `--es config '<json>'` | Renames HDMI inputs and assigns remote buttons, see below. |

### Remote buttons and input names

```bash
adb shell am broadcast -a app.axon.launcher.action.CONFIG --es config \
  '{"inputNames":{"input.hw1":"Game console"},"buttons":{"183":"com.netflix.ninja","184":"input.hw1"}}'
```

- `inputNames`: home screen input id → name. Input ids are `input.` plus the last part of Android's input id.
- `buttons`: Android key code → app package or input id. Home, Back, the D-pad, OK, volume and power can't be
  assigned. To find a button's key code, turn on `--ez debug true` and press it while watching the log.

## Logs

Everything the launcher logs uses the tag `AxonLauncher`:

```bash
adb logcat -s AxonLauncher
```

Useful lines:

| Message | Meaning |
|---|---|
| `Key service ready …` | The Home button service connected. |
| `Google home in front after the service connected; showing Axon` | Axon covered Google TV's home after an update or restart. |
| `Key service was not bound; re-enabled it` | Android left the service unbound after an update; it was reconnected. |
| `Search typer: …` | Progress of typing a search term into another app. |
| `Update check failed` / `Update installed` | Result of the update check and of an installation. |

## Releases and automatic updates

The launcher asks `https://api.github.com/repos/axon05/axon-launcher/releases/latest` for the newest release
(at most every six hours, and from **Settings → Check for updates**). A release is offered when its tag
(`v1.2.3`) is a higher version than the installed one and it has an `.apk` asset.

To publish a release:

1. Raise `versionCode` and `versionName` in `android/app/build.gradle.kts`.
2. Build the release APK with the release key and name it `axon-launcher.apk`.
3. Create a GitHub release with tag `v<versionName>` and attach the APK.

The launcher downloads the APK, checks that it is this app in a higher version, and hands it to Android's
package installer, which asks the user to confirm and refuses a different signing key.

### Release notes

The release description is shown in the update window on the TV. Everything above the first `---` line is
shown; put install hints and checksums below it:

```markdown
## What's new
- **Short title.** One or two sentences about the change.

## Improvements
- One line per improvement.

---

**Update:** offered right on your TV.
SHA-256: `…`
```

`## ` lines become headings and `- ` lines bullets on the TV; bold, code and links are shown as plain text.

## Project layout

```
android/app/src/main/java/app/axon/launcher/
  HomeActivity.kt          The home screen activity: state, actions, permissions, ADB commands
  KeyRemapService.kt       Accessibility service: Home button, covering Google TV's home, remote buttons
  DeviceCatalog.kt         Apps and HDMI inputs from the system
  LauncherCatalog.kt       Rules for the app list, inputs, remote buttons (unit tested)
  AppOrder.kt              Home row order and popular apps (unit tested)
  ContentSearch.kt         Movie and show search via JustWatch
  SearchTyper.kt           Types a search term into another app's search
  MediaNotificationService.kt  Media sessions for the player
  Updater.kt               Update check, download and installation
  ui/                      Jetpack Compose screens (home, all apps, search, settings, update window)
android/app/src/main/res/
  values*/strings.xml      Interface texts in 16 languages
  font/google_sans_flex.ttf  Google Sans Flex (SIL Open Font License 1.1)
```
