# Developer guide

Everything you need to build, debug and release Axon Launcher. For what the launcher does and how to install it,
see the [README](../README.md).

- [Building](#building)
- [Setting up a TV over ADB](#setting-up-a-tv-over-adb)
- [A phone as a devkit](#a-phone-as-a-devkit)
- [Developer menu](#developer-menu)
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

## A phone as a devkit

Any Android phone (tested with a Pixel 6) runs the launcher for testing. On a device that isn't a TV, the launcher
shows itself in landscape in the largest 16:9 area that fits, with black bars beside it, scaled so the area is
960 × 540 dp like a 1080p TV. Layouts match the TV, only smaller. The phone keeps its own home screen and Home
button: the launcher doesn't ask to become the default home app or to turn on the Home button service.

```bash
# Phone: Developer options > Wireless debugging > Pair device with pairing code
adb pair <phone-ip>:<pairing-port> <pairing-code>
adb connect <phone-ip>:<port>          # the port shown on the Wireless debugging screen
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

Open **Axon Launcher** from the app drawer. The 16:9 frame can't be turned off on a phone. It works by touch: a tap opens a tile or button, holding a tile opens
its options, a swipe scrolls the app row, all apps and the search results, and a tap beside a panel or dialog
closes it like Back. To move a tile, choose Move in its options, tap where it should go, then tap the tile to
finish. For the remote (D-pad, OK held for app options, Back), mirror the phone with
[scrcpy](https://github.com/Genymobile/scrcpy) and use the arrow keys, Enter and Esc, or send keys over ADB:

```bash
scrcpy -s <phone-ip>:<port>
adb shell input keyevent DPAD_RIGHT    # DPAD_UP/DOWN/LEFT/RIGHT, DPAD_CENTER, BACK
adb shell input keyevent --longpress DPAD_CENTER
```

Google TV's own screens (profiles, TV settings, inputs) don't exist on a phone, so those buttons show a message
instead.

The player shows what plays on the phone once the launcher has notification access; on first start it asks for it.
Presses on the player work like earbuds, by touch or OK: once play/pause, twice next, three times previous, hold
opens the app.

## Developer menu

Open **Settings → About Axon Launcher** and press the **Axon Launcher** version entry five times quickly. The
**Developer options** appear in About from then on (or unlock them with `--ez developer true`).

The menu shows the version, Android version, device, whether the Home button service and the media listener are
connected, the app count, the update state, the display mode (resolution, refresh rate, HDR), cores, ABI and memory,
where the progress bar is drawn, notification access, the TV frame and the language and region. Below that, switches for every tool:

| Group | Tools |
|---|---|
| Test data | Demo view, test accounts, test media, 20 test apps, 3 test HDMI inputs, test movies, low remote battery, network type, fixed clock |
| Overlays | 8 dp alignment grid, frame rate, key log, right-to-left layout, 30 % larger text, progress bar outline |
| Performance | Progress bar (own thread, own thread with GPU, in the launcher), diagnostic log |
| Devkit | Touch, player presses (250 to 700 ms apart) |
| Simulations | Update with fake download, failed update check, offline search, low memory |
| Maintenance | Check for updates now, reconnect services, ask for permissions again, ask for media access, clear search history, reset usage order, write state to the log, turn off all test values, hide the menu |

The whole menu (demo view, test media and test movies on):

<table>
  <tr>
    <td width="50%"><img alt="Developer options: the status card with version, Android, device, services, apps, update and language, then Demo view" src="images/developer-1.webp"></td>
    <td width="50%"><img alt="Test data: test media, test apps, test inputs, test movies, low remote battery, network and fixed clock" src="images/developer-2.webp"></td>
  </tr>
  <tr>
    <td width="50%"><img alt="Overlays: alignment grid, frame rate, key log, right to left and large text" src="images/developer-3.webp"></td>
    <td width="50%"><img alt="Simulations: update, failed update check, search offline and low memory" src="images/developer-4.webp"></td>
  </tr>
  <tr>
    <td width="50%"><img alt="Maintenance: check for updates, reconnect services, permissions, search history, usage order and log" src="images/developer-5.webp"></td>
    <td width="50%"><img alt="The end of the menu: turn off all test values and hide developer options" src="images/developer-6.webp"></td>
  </tr>
</table>


### Every menu entry over ADB

Each entry of the developer menu can also be run over ADB, exactly like pressing it in the menu (switches
toggle):

```bash
adb shell am broadcast -a app.axon.launcher.action.CONFIG --es dev <entry>
```

| Menu entry | `<entry>` | Same as |
|---|---|---|
| Demo view | `demo` | `--ez demo true` / `false` |
| Test accounts | `testProfiles` | `--es testProfiles on` / `off` |
| Test media | `testMedia` | `--es testMedia on` / `off` |
| Test apps | `testApps` | `--ei testApps 20` / `0` |
| Test inputs | `testInputs` | `--ei testInputs 3` / `0` |
| Test movies | `testTitles` | `--es testTitles on` / `off` |
| Low remote battery | `lowBattery` | `--ei remoteBattery 12` / `-1` |
| Network | `network` (next type) | `--es network wifi` |
| Fixed clock | `clock` | `--es clock 9:41` / `off` |
| Alignment grid | `grid` | `--ez grid true` |
| Frame rate | `fps` | `--ez fps true` |
| Key log | `keys` | `--ez keys true` |
| Right to left | `rtl` | `--ez rtl true` |
| Large text | `fontScale` | `--ef fontScale 1.3` |
| Progress bar outline | `barOutline` | `--ez barOutline true` |
| Progress bar | `progressBar` (next mode) | `--es progressBar own` / `gpu` / `launcher` |
| Diagnostic log | `trace` | `--ez trace true` |
| Touch | `touch` | `--ez touch false` |
| Player presses | `playerPressGap` (next gap) | `--ei playerPressGap 350` |
| Simulate an update | `simulateUpdate` | `--ez simulateUpdate true` |
| Simulate a failed update check | `simulateUpdateFailure` | `--ez simulateUpdateFailure true` |
| Search offline | `offlineSearch` | `--ez offlineSearch true` |
| Simulate low memory | `trimMemory` | `--ez trimMemory true` |
| Check for updates now | `checkUpdate` | `--ez checkUpdate true` |
| Reconnect services | `rebind` | `--ez rebind true` |
| Ask for permissions again | `permissions` | `--ez resetPermissions true` |
| Ask for media access | `mediaAccess` | – |
| Clear search history | `clearHistory` | `--ez clearHistory true` |
| Reset usage order | `clearUsage` | `--ez clearUsage true` |
| Write state to the log | `dumpState` | `--ez dumpState true` |
| Turn off all test values | `resetDev` | `--ez resetDev true` |
| Hide developer options | `disable` | turns off all test values, then `--ez developer false` |
| Open the developer menu | `open` | `--es open developer` |

An unknown entry is ignored and logged.

Test values only change what the screen shows. Test accounts, media, apps, inputs and movies never reach Google TV, a
media session or the app list on the TV, and a restart of the launcher shows the real data again (only the
demo view and the unlocked menu are remembered).

## Debug and test commands

All commands go through one broadcast. Only senders holding the `DUMP` permission (ADB or root) can use it, so
other apps on the TV can't change anything.

```bash
adb shell am broadcast -a app.axon.launcher.action.CONFIG <extras>
```

Several extras can be combined in one call.

### Test data

| Extras | What it does |
|---|---|
| `--ez demo true` | Demo view for screenshots: every profile shows as "Axon" without a picture, the clock shows 4:20 PM, the weather is always a sunny 21°C and popular apps come first. Kept until `--ez demo false`. |
| `--es testProfiles on` | Test accounts Alex, Sam, Maximilian-Alexander, Kim and Jo (a long name for layout checks). Your own: `--es testProfiles 'Mia,Noah'`. Off: `--es testProfiles off`. Switching between them only changes the screen. |
| `--es testMedia on` | Lorem Ipsum playing in the player, with a plain music note instead of a cover or app icon; play/pause works. Your own: `--es testMedia 'Title|Artist'`. Off: `--es testMedia off`. |
| `--ei testApps 30` | Adds 30 placeholder apps to the app list and the home row (0 removes them). |
| `--ei testInputs 3` | Adds HDMI inputs "HDMI 1 (test)" and so on (0 removes them). |
| `--es testTitles on` | The movie and show search answers every query with public domain films (Nosferatu, A Trip to the Moon and others) instead of JustWatch. Their posters are drawn on the TV from a colour gradient and the title, with no network request, and they have no streaming offers. Titles that contain the query come first. Off: `--es testTitles off`. |
| `--ei remoteBattery 12` | Shows the remote's battery at 12 % (-1 shows the real level again). |
| `--es network wifi` | Network icon: `wifi`, `ethernet`, `none`, or `off` for the real one. |
| `--es clock 9:41` | Fixed clock (24-hour input, shown in the TV's format). `off` shows the real time. |

### Overlays

| Extras | What it does |
|---|---|
| `--ez grid true` | 8 dp alignment grid, with stronger lines every 48 dp (the launcher's screen margin). |
| `--ez fps true` | Frames per second in the top left corner. It asks for every frame itself, so turn it off for normal use. |
| `--ez keys true` | Shows the last six remote buttons that reach the launcher. |
| `--ez rtl true` | Mirrored right-to-left layout, to check Arabic without changing the language. |
| `--ef fontScale 1.3` | Text size multiplier on top of the system's (0.5 to 2). |
| `--ez barOutline true` | Tints the progress bar's own surface, margin included. |

### Performance and devkit

| Extras | What it does |
|---|---|
| `--es progressBar own` | Where the player's progress bar is drawn. `own` (default): its own surface, in software on its own thread; the launcher's window doesn't redraw while music plays. `gpu`: its own surface, drawn with the GPU on the launcher's render thread. `launcher`: in the launcher, which redraws every frame while playing. Below Android 10 always `launcher`. |
| `--ez trace true` | Diagnostic log under `AxonTrace`: recompositions, touch gestures, progress bar hand-over. |
| `--ez touch false` | Turns off taps, holds and swipes on touch screens. |
| `--ei playerPressGap 350` | Longest pause between presses on the player that still counts them together (100 to 1500 ms). |

### Simulations

| Extras | What it does |
|---|---|
| `--ez simulateUpdate true` | Opens the update window with a made-up version 9.9.9 and a Lorem ipsum changelog. **Update** runs a six-second fake download with the progress bar; nothing is installed. **Later** ends the simulation. |
| `--ez simulateUpdateFailure true` | Settings → Check for updates shows "GitHub can't be reached". |
| `--ez offlineSearch true` | The movie and show search fails as if offline (`false` to end). |
| `--ez trimMemory true` | Runs the low-memory path: cached artwork is released and reloaded when needed. |

### Screens and settings

| Extras | What it does |
|---|---|
| `--es open <screen>` | Opens `home`, `search`, `allApps`, `settings`, `profiles`, `inputs`, `about`, `developer` or `update` (a known update, otherwise the simulation). |
| `--es theme light` | `light` or `dark`. |
| `--es accent violet` | Accent colour: `cyan`, `violet`, `green`, `orange` or `rose`. |
| `--ez sounds false` | Interface sounds on or off. |
| `--ez weather false` | Weather next to the clock on or off. |
| `--es homeMode recent` | `recent` (sorted by use) or `classic` (custom layout). |
| `--ez developer true` | Unlocks the developer menu (`false` hides it). |

### Maintenance

| Extras | What it does |
|---|---|
| `--ez checkUpdate true` | Asks GitHub for a new release right now. |
| `--ez rebind true` | Reconnects the Home button service and the media listener. |
| `--ez resetPermissions true` | Runs the first-start permission prompts again. |
| `--ez clearHistory true` | Clears the search history. |
| `--ez clearUsage true` | Forgets when apps were last opened, so the automatic row starts with popular apps again. |
| `--ez dumpState true` | Writes the visible state (screen, apps, profile, player, network, update, services, test values) to the log. |
| `--ez resetDev true` | Turns off every test value and the demo view. |

### Backup and restore

| Extras | What it does |
|---|---|
| `--ez exportConfig true` | Writes the settings to `/sdcard/Android/data/app.axon.launcher/files/axon-backup.json` and to the log. |
| `--ez importConfig true` | Restores the settings from that file and restarts the home screen. |
| `--es importJson '<json>'` | Restores the settings from the text itself. |

A backup holds the home row, hidden apps, home mode, theme, accent colour, sounds, weather, the Home and
Assistant button, remote buttons and input names. Usage, search history, the weather location and developer
values are never included. To move the setup to another TV:

```bash
adb -s <old-tv> shell am broadcast -a app.axon.launcher.action.CONFIG --ez exportConfig true
adb -s <old-tv> pull /sdcard/Android/data/app.axon.launcher/files/axon-backup.json
adb -s <new-tv> push axon-backup.json /sdcard/Android/data/app.axon.launcher/files/
adb -s <new-tv> shell am broadcast -a app.axon.launcher.action.CONFIG --ez importConfig true
```

### Other commands

| Extras | What it does |
|---|---|
| `--ez debug true` | Logs every window change, the key code of every remote button and the city the weather was found for. `false` turns it off. |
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
| `Weather: …` | Weather lookups: location from the IP address (with `--ez debug true`) and failures. |
| `Backup: …` | Export and restore of the settings. |
| `State: …` | Output of `--ez dumpState true` or **Write state to the log**. |

With the diagnostic log on (`--ez trace true`): `adb logcat -s AxonTrace`.

## Releases and automatic updates

The launcher asks `https://api.github.com/repos/axon05/axon-launcher/releases/latest` for the newest release
(on every start of the launcher, every return to it, every five minutes while it's visible, and from
**Settings → Check for updates**; requests are conditional, so unchanged answers don't count against GitHub's rate
limit). A release is offered when its tag
(`v1.2.3`) is a higher version than the installed one and it has an `.apk` asset.

To publish a release:

1. Raise `versionCode` and `versionName` in `android/app/build.gradle.kts`.
2. Build the release APK with the release key and name it `axon-launcher.apk`.
3. Write `docs/releases/v<versionName>-tests.md` (devices, planned tests with expected results) before testing,
   then test on the TV and fill in the results.
4. Write `docs/releases/v<versionName>.md` and add it to [docs/releases](releases/README.md).
5. Create a GitHub release with tag `v<versionName>`, attach the APK and link both files in the notes.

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

[Documentation](…/docs/releases/v1.2.3.md) · [Test protocol](…/docs/releases/v1.2.3-tests.md)

---

**Update:** offered right on your TV, or via Settings → Check for updates.
**New install:** `adb install -r axon-launcher.apk`, then follow the setup in the README.

Requires Android TV 9 or newer · SHA-256: `…`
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
  Weather.kt               Weather for the top bar (location from the IP address, Open-Meteo)
  Backup.kt                Settings backup as JSON (unit tested)
  DevTools.kt              Developer test values laid over the state (unit tested)
  ui/                      Jetpack Compose screens (home, all apps, search, settings, about, developer menu,
                           update window, developer overlays)
android/app/src/main/res/
  values*/strings.xml      Interface texts in 16 languages
  font/google_sans_flex.ttf  Google Sans Flex (SIL Open Font License 1.1)
```
