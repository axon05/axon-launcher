<picture>
  <source media="(prefers-color-scheme: dark)" srcset="images/header-developers-dark.svg">
  <img alt="Developer guide: build, test and release Axon Launcher" src="images/header-developers-light.svg" width="100%">
</picture>

Everything you need to build, debug and release Axon Launcher. For what the launcher does and how to install it,
see the [README](../README.md). When something doesn't work, see [Troubleshooting](TROUBLESHOOTING.md).

- [Building](#building)
- [Setting up a TV over ADB](#setting-up-a-tv-over-adb)
- [A phone as a devkit](#a-phone-as-a-devkit)
- [Developer menu](#developer-menu)
- [Debug and test commands](#debug-and-test-commands)
- [Network debugging](#network-debugging)
- [Logs](#logs)
- [Releases and automatic updates](#releases-and-automatic-updates)
- [Graphics](#graphics)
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

### CI

Every push and pull request runs `.github/workflows/ci.yml` on GitHub: unit tests, Android Lint and a debug build.
Lint errors fail the run. Test and lint reports and the debug APK are attached to each run. No signing key is on
GitHub; release builds are made and signed locally.

### Benchmarks and Baseline Profile

The `benchmark` module holds the Baseline Profile generator and the Macrobenchmarks. The Baseline Profile
(`app/src/main/baseline-prof.txt`) lists the code that runs at start and while browsing; Android compiles it ahead
of time on install, so the home screen starts faster after an update and the first moves don't stutter.

Run them on the TV with ADB as below, **not** with Gradle's `connected…` tasks: those uninstall the launcher
afterwards, and all its settings with it. The `benchmarkRelease` and `nonMinifiedRelease` builds are signed like
release builds, so they install over the installed launcher and keep its data.

```bash
cd android
TV=192.168.178.50:5555
run() {  # runs one class; the Home button service is switched on again afterwards
  adb -s $TV shell am instrument -w -e class app.axon.launcher.benchmark.$1 \
    app.axon.launcher.benchmark/androidx.test.runner.AndroidJUnitRunner
  adb -s $TV shell settings put secure enabled_accessibility_services app.axon.launcher/app.axon.launcher.KeyRemapService
  adb -s $TV shell settings put secure accessibility_enabled 1
}

# Baseline Profile: generate on the non-shrunk build (readable names), then copy it into the app.
./gradlew :app:assembleNonMinifiedRelease :benchmark:assembleNonMinifiedRelease
adb -s $TV install -r app/build/outputs/apk/nonMinifiedRelease/app-nonMinifiedRelease.apk
adb -s $TV install -r -t benchmark/build/outputs/apk/nonMinifiedRelease/benchmark-nonMinifiedRelease.apk
run BaselineProfileGenerator
adb -s $TV pull /sdcard/Android/media/app.axon.launcher.benchmark/BaselineProfileGenerator_generate-startup-prof.txt \
  app/src/main/baseline-prof.txt

# Benchmarks: start (StartupBenchmark) and frame times while moving (BrowseBenchmark).
./gradlew :app:assembleBenchmarkRelease :benchmark:assembleBenchmarkRelease
adb -s $TV install -r app/build/outputs/apk/benchmarkRelease/app-benchmarkRelease.apk
adb -s $TV install -r -t benchmark/build/outputs/apk/benchmarkRelease/benchmark-benchmarkRelease.apk
run StartupBenchmark
run BrowseBenchmark

# Afterwards: the normal release build again.
./gradlew assembleRelease && adb -s $TV install -r app/build/outputs/apk/release/app-release.apk
```

| Class | Measures |
|---|---|
| `StartupBenchmark` | Time to the first frame of the home screen in a fresh process, 10 runs, with nothing compiled and with the Baseline Profile |
| `BrowseBenchmark` | Frame times for 20 moves in the app row and 10 moves to the dock and back, 2 runs each |
| `BaselineProfileGenerator` | Start, the app row, the dock, all apps, search and settings, recorded into the profile |

Each run takes about 40 s on the TV, which evaluates its own trace. While a benchmark runs, Android switches
accessibility services off, so the Home button opens Google TV's home until `run` switches it on again. The
results are printed and saved under `/sdcard/Android/media/app.axon.launcher.benchmark/`. The launcher's Home
button service runs in its process and Android restarts it at once, so the process is never fully gone; a "fresh
process" start means the service is up but nothing of the home screen has run yet, as after an update or a
restart of the TV. Put the numbers into the release's test protocol.

### Accessibility

The home screen moves its own selection and keeps the accessibility focus, so it announces the selected app,
button, profile or player while a screen reader such as TalkBack is on. Closed screens are hidden from the accessibility tree. Check names with
`adb shell uiautomator dump`: every focusable control must have a text or a content description.

The launcher builds the accessibility tree only while an accessibility service other than its own Home button
service is on, such as TalkBack: keeping it up to date cost about a quarter of the main thread while moving the
selection. Without one, `uiautomator dump` shows a few empty nodes, so turn on TalkBack to check names:

```bash
OLD=$(adb shell settings get secure enabled_accessibility_services)
adb shell settings put secure enabled_accessibility_services \
    "$OLD:com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService"
adb shell uiautomator dump && adb shell cat /sdcard/window_dump.xml
adb shell settings put secure enabled_accessibility_services "$OLD"
adb shell am force-stop com.google.android.marvin.talkback
```

Stop TalkBack's process at the end: turned off through the setting, it keeps running and announces the time
every time the TV wakes up.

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

## Testing tools

The tools for testing on the TV are in [android-tv-devtools](https://github.com/axon05/android-tv-devtools), its
README documents each one. Clone it next to this repo and set the TV, the phone and the package:

```bash
git clone https://github.com/axon05/android-tv-devtools && cd android-tv-devtools
export TV=<tv-ip>:5555 REMOTE=<phone serial> PKG=app.axon.launcher
```

- **A phone as a Bluetooth remote** (`bt-remote/`, `remote/`). `adb shell input keyevent` puts keys straight into
  the TV's input queue. A real remote's presses come over the TV's Bluetooth adapter and HID host instead, with
  their own timing, and that is where jank shows. The phone app sends real HID reports and the TV classes it like
  the Google TV remote. `remote/pair.sh` pairs it once, `remote/keys.sh DUDURRLL 450` presses keys.
- **Frames over remote presses**: `measure/frames.sh DUDUDUDUDU 600` (gfxinfo), `measure/trace.sh` with
  `late_frames.py` and `slow_frames.py` (Perfetto). Compile the launcher first, as users get it:
  `adb shell cmd package compile -m speed-profile -f app.axon.launcher`. To see which composables recompose, add
  the tracer from `docs/compose-tracing.md` to a local build.
- **Load**: `tv/load.sh cpu|ram|apps|stop|state`; `measure/stress.sh examples/axon-scenarios.sh` measures the home
  screen's situations without load and under CPU, memory and both; `measure/walk.sh examples/axon-walk.sh` takes a
  screenshot of every screen under full load.
- **Leaks**: `measure/leak_path.py` finds who holds a destroyed `HomeActivity` in a heap dump.

The test protocols name the scripts and numbers behind each result.

## Developer menu

Open **Settings → About Axon Launcher** and press the **Axon Launcher** version entry five times quickly. The
**Developer options** appear in About from then on (or unlock them with `--ez developer true`).

The whole menu, scrolled from top to bottom in the demo view:

| | |
|---|---|
| ![Status card](images/developer-1.webp) | ![Test data](images/developer-2.webp) |
| ![Overlays](images/developer-3.webp) | ![Performance, devkit and simulations](images/developer-4.webp) |
| ![Simulations and maintenance](images/developer-5.webp) | ![Maintenance](images/developer-6.webp) |
| ![End of the menu](images/developer-7.webp) | |

Every entry, in menu order:

| Group | Entry | Function |
|---|---|---|
| Status | Status card | Version, Android, device, Home button service, media listener, app and input count, update state, display mode (resolution, refresh rate, HDR), cores, ABI and memory, where the progress bar is drawn, network debugging, crashes (count, time and type of the last), notification access, TV frame, the TMDB key's kind (never the key) and the result of the last check, language and region |
| Test data | Demo view | Every profile shows as "Axon" without a picture, the clock shows 4:20 PM, the weather is a sunny 21 °C and popular apps come first (for screenshots) |
| | Test accounts | Alex, Sam, Maximilian-Alexander, Kim and Jo instead of the Google TV profiles |
| | Test media | Lorem Ipsum playing in the player; play/pause and the multi-press gestures only change the screen |
| | Test apps | Adds 20 placeholder apps to all apps and the home row |
| | Test inputs | Adds 3 HDMI inputs |
| | Test movies | The movie and show search answers with public domain films and drawn posters |
| | Low remote battery | The remote's battery at 12 % |
| | Network | Network icon: Wi-Fi, Ethernet, none or the real one (cycles) |
| | Fixed clock | The clock always shows 9:41 |
| Overlays | Alignment grid | 8 dp grid with stronger lines every 48 dp |
| | Frame rate | Frames per second in the top left corner |
| | Key log | The last six remote buttons that reach the launcher |
| | Right to left | Mirrored layout, as for Arabic |
| | Large text | Text 30 % larger |
| | Progress bar outline | Tints the progress bar's own surface, margin included |
| Performance | Progress bar | Where the player's progress bar is drawn: own thread (default, in software), own thread with GPU, or in the launcher (cycles) |
| | Network debugging | Control and inspect the launcher from a browser in the same network; shows the address and a PIN (see [Network debugging](#network-debugging)) |
| | Diagnostic log | Recompositions, touches, progress bar hand-over and player presses under `adb logcat -s AxonTrace` |
| Devkit | Touch | Taps, holds and swipes on touch screens on or off |
| | Player presses | Time between presses on the player that still count together: 250, 350, 500 or 700 ms (cycles) |
| Simulations | Simulate an update | Update window with the current release from GitHub (version and changelog) and a six-second fake download; nothing is downloaded or installed. Without GitHub it shows a made-up version 9.9.9 |
| | Simulate a failed update check | Settings → Check for updates shows "GitHub can't be reached" |
| | Search offline | The movie and show search fails as if offline |
| | Simulate loading | Shows the home row's loading indicator for 10 s while the main thread is kept busy (200 of every 250 ms); the indicator draws on its own surface and must keep moving |
| | Simulate low memory | Releases cached artwork, as on low memory |
| | Simulate a crash | The launcher crashes on purpose and restarts; the crash shows up in the crash log |
| Maintenance | Check for updates now | Asks GitHub for a new release right away |
| | Check TMDB key | One request to TMDB with the stored key; the status card shows "accepted" with the time it took, "rejected" or "unreachable", and the log gets a `TMDB: …` line |
| | Reconnect services | Reconnects the Home button service and the media listener |
| | Ask for permissions again | Runs the first-start prompts again |
| | Ask for media access | Shows the notification access prompt for the player |
| | Clear search history | Clears the search history |
| | Reset usage order | Forgets when apps were last opened |
| | Write state to the log | Writes the visible state to `adb logcat -s AxonLauncher` |
| | Write crash log to the log | Writes the last 10 crashes with stack traces to `adb logcat -s AxonLauncher` |
| | Clear crash log | Deletes the stored crashes |
| | Turn off all test values | Turns off every test value and the demo view |
| | Hide developer options | Turns off all test values and hides the menu until it's unlocked again |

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
| Network debugging | `netDebug` | `--ez netDebug true` |
| Simulate an update | `simulateUpdate` | `--ez simulateUpdate true` |
| Simulate a failed update check | `simulateUpdateFailure` | `--ez simulateUpdateFailure true` |
| Search offline | `offlineSearch` | `--ez offlineSearch true` |
| Simulate loading | `loading` | – |
| Simulate low memory | `trimMemory` | `--ez trimMemory true` |
| Simulate a crash | `crash` | – |
| Check for updates now | `checkUpdate` | `--ez checkUpdate true` |
| Check TMDB key | `checkTmdb` | `--es dev checkTmdb` |
| Reconnect services | `rebind` | `--ez rebind true` |
| Ask for permissions again | `permissions` | `--ez resetPermissions true` |
| Ask for media access | `mediaAccess` | – |
| Clear search history | `clearHistory` | `--ez clearHistory true` |
| Reset usage order | `clearUsage` | `--ez clearUsage true` |
| Write state to the log | `dumpState` | `--ez dumpState true` |
| Write crash log to the log | `dumpCrashes` | `--ez dumpCrashes true` |
| Clear crash log | `clearCrashes` | `--ez clearCrashes true` |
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
| `--es testTitles on` | The movie and show search answers every query with public domain films (Nosferatu, A Trip to the Moon and others) instead of asking TMDB, also without a key. Their posters are drawn on the TV from a colour gradient and the title, with no network request, and they have no streaming offers. Titles that contain the query come first. Off: `--es testTitles off`. |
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
| `--ez netDebug true` | Starts [network debugging](#network-debugging) (`false` stops it). The PIN is shown in the developer menu. |
| `--ez touch false` | Turns off taps, holds and swipes on touch screens. |
| `--ei playerPressGap 350` | Longest pause between presses on the player that still counts them together (100 to 1500 ms). |

### Simulations

| Extras | What it does |
|---|---|
| `--ez simulateUpdate true` | Opens the update window with the current release from GitHub, its version and changelog, even when it's the installed version. **Update** runs a six-second fake download with the progress bar; nothing is downloaded or installed. **Later** ends the simulation. If GitHub can't be reached, it shows a made-up version 9.9.9 with a Lorem ipsum changelog. |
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
| `--es tmdbKey <key>` | Stores the TMDB key for the movie and show search: the API Read Access Token or the API Key from themoviedb.org → Settings → API. `off` removes it. Kept only on the TV: never logged, shown or backed up. The same as **Settings → TMDB key** or the field in the search's banner. |

### Maintenance

| Extras | What it does |
|---|---|
| `--ez checkUpdate true` | Asks GitHub for a new release right now. |
| `--ez rebind true` | Reconnects the Home button service and the media listener. |
| `--ez resetPermissions true` | Runs the first-start permission prompts again. |
| `--ez clearHistory true` | Clears the search history. |
| `--ez clearUsage true` | Forgets when apps were last opened, so the automatic row starts with popular apps again. |
| `--ez dumpState true` | Writes the visible state (screen, apps, profile, player, network, update, services, test values) to the log. |
| `--ez dumpCrashes true` | Writes the last 10 crashes with stack traces to the log (`Crash: …` lines). |
| `--ez clearCrashes true` | Deletes the stored crashes. |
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

## Network debugging

Control and inspect the launcher from any computer in the same network, without ADB. For development only: off
by default, and only available while the developer menu is unlocked.

1. Developer menu → **Network debugging** (or `--ez netDebug true`).
2. The entry and the status card show the address and a PIN, e.g. `http://192.168.178.50:8765 · PIN 552635`.
3. Open the address in a browser and enter the PIN.

The page has a remote (also arrow keys, Enter and Esc on the keyboard), Hold OK, Back and Play/pause, buttons for
screens and every developer entry, a screenshot (optionally live, once a second), the status, frame times and the
log.

**Security:** every API request needs the PIN (`?pin=` or the header `X-Axon-Pin`). After six wrong PINs in a row
every request is refused for 30 seconds. The PIN is new on every start. The server runs on plain HTTP in the local
network; turn it off when you're done. Hiding the developer menu turns it off too. While it's on, it stays on
across restarts of the launcher (with a new PIN).

| Request | What it does |
|---|---|
| `GET /` | The control page |
| `GET /api/status` | JSON: version, screen, overlay, player, home app count, the developer status card and the developer values |
| `POST /api/key?code=DPAD_RIGHT` | A remote button, as if pressed (`DPAD_UP/DOWN/LEFT/RIGHT`, `DPAD_CENTER`, `BACK`, `MEDIA_PLAY_PAUSE`, any `KEYCODE_` name). `&hold=1` holds it for 0.7 s |
| `POST /api/dev?entry=fps` | Runs a developer menu entry (the `<entry>` names [above](#every-menu-entry-over-adb)) |
| `POST /api/open?screen=allApps` | Opens `home`, `search`, `allApps`, `settings`, `profiles`, `inputs`, `about`, `developer` or `update` |
| `GET /api/screenshot` | PNG of the launcher, progress bar included (only the launcher's window, not other apps) |
| `GET /api/frames` | JSON: frames in the last 10 s, median, 90th percentile and longest frame time, frames over 16.7 ms |
| `GET /api/log?lines=200` | The launcher's own log lines (1 to 2000) |
| `GET /api/crashes` | The last 10 crashes with time, version, device, process, thread and stack trace (text) |

```bash
TV=http://192.168.178.50:8765; PIN=552635
curl "$TV/api/status?pin=$PIN"
curl -X POST "$TV/api/key?code=DPAD_RIGHT&pin=$PIN"
curl -X POST "$TV/api/key?code=DPAD_CENTER&hold=1&pin=$PIN"
curl -o screen.png "$TV/api/screenshot?pin=$PIN"
curl "$TV/api/frames?pin=$PIN"
```

Keys go only to the launcher, not to other apps. Answers: 200 done, 400 unknown key or entry, 401 wrong PIN, 429
blocked after wrong PINs.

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
| `Network debugging on port 8765` / `… off` | The network debugging server started or stopped. |
| `State: …` | Output of `--ez dumpState true` or **Write state to the log**. |
| `Crash: …` | Output of `--ez dumpCrashes true` or **Write crash log to the log**. |

With the diagnostic log on (`--ez trace true`): `adb logcat -s AxonTrace`.

### Crash log

An uncaught exception in any of the launcher's processes (home screen, Home button service, voice search) is
written to the app's private storage before Android ends the process. The newest 10 are kept; nothing is sent
anywhere. Read them in the status card of the developer menu (count and last error), with **Write crash log to the
log**, `--ez dumpCrashes true`, or `GET /api/crashes` over network debugging. **Simulate a crash** tests the path.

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
4. Write `docs/releases/v<versionName>.md` with its type, New, Fix or New + Fix, as chips under the title.
5. Create a GitHub release with tag `v<versionName>`, attach the APK and link both files in the notes.

The launcher downloads the APK, checks that it is this app in a higher version, and hands it to Android's
package installer, which asks the user to confirm and refuses a different signing key.

### Release notes

The release description is shown in the update window on the TV. Everything above the first `---` line is
shown; put install hints and checksums below it:

```markdown
**Type:** New + Fix

## What's new
- `New` **Short title.** One or two sentences about the change.
- `Fix` **Short title.** What went wrong before, and what happens now.

[Documentation](…/docs/releases/v1.2.3.md) · [Test protocol](…/docs/releases/v1.2.3-tests.md)

---

**Update:** offered right on your TV, or via Settings → Check for updates.
**New install:** `adb install -r axon-launcher.apk`, then follow the setup in the README.

Requires Android TV 9 or newer · SHA-256: `…`
```

`## ` lines become headings and `- ` lines bullets on the TV; a `` `New` `` or `` `Fix` `` right after the dash
becomes a chip in the TV's language, and the `**Type:**` line is left out. Bold stays bold; other code and links are
shown as plain text.

## Graphics

The banner, the feature cards, the page headers and the architecture in these docs are generated, not drawn: dark
and light always match, and the text is the app's own font, Google Sans Flex, as outlines. Screenshots are real,
taken on the TV with test data.

```bash
python3 -m venv .venv && .venv/bin/pip install fonttools uharfbuzz
.venv/bin/python docs/design/graphics.py          # banner, features, headers, architecture, chips
.venv/bin/python docs/design/graphics.py --gif    # the same, plus the animated banners (needs rsvg-convert, ffmpeg)
```

## Project layout

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="images/architecture-dark.svg">
  <img alt="Architecture: HomeActivity in the centre; KeyRemapService, MediaNotificationService and ProgressSurface feed it; Updater, ContentSearch and Weather fetch data from outside" src="images/architecture-light.svg" width="100%">
</picture>

```
android/app/src/main/java/app/axon/launcher/
  AxonApp.kt               Application class: installs the crash log in every process
  HomeActivity.kt          The home screen activity: state, actions, permissions, ADB commands
  FocusDeferringLayout.kt  Holds the Compose view; focus handed back by Android waits one frame
  KeyRemapService.kt       Accessibility service: Home button, covering Google TV's home, remote buttons
  DeviceCatalog.kt         Apps and HDMI inputs from the system
  LauncherCatalog.kt       Rules for the app list, inputs, remote buttons (unit tested)
  AppOrder.kt              Home row order and popular apps (unit tested)
  ContentSearch.kt         Movie and show search via TMDB (key on the TV)
  SearchTyper.kt           Types a search term into another app's search
  MediaNotificationService.kt  Media sessions for the player
  Updater.kt               Update check, download and installation
  Weather.kt               Weather for the top bar (location from the IP address, Open-Meteo)
  Backup.kt                Settings backup as JSON (unit tested)
  DevTools.kt              Developer test values laid over the state (unit tested)
  CrashLog.kt              Local crash log, newest 10 (unit tested)
  DebugServer.kt           Network debugging server and control page
  ProgressSurface.kt       The player's progress bar on its own surface and thread
  ui/                      Jetpack Compose screens (home, all apps, search, settings, about, developer menu,
                           update window, developer overlays)
android/app/src/main/res/
  values*/strings.xml      Interface texts in 16 languages
  font/google_sans_flex.ttf  Google Sans Flex (SIL Open Font License 1.1)
android/app/src/main/baseline-prof.txt  Baseline Profile (generated, see Benchmarks and Baseline Profile)
android/benchmark/         Baseline Profile generator and Macrobenchmarks
.github/workflows/ci.yml   CI: unit tests, lint, debug build
docs/                      Guides, release documentation and test protocols, screenshots and graphics
docs/design/               Generator for the graphics in docs/images (see the design language)
```
