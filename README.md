<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/banner-dark.svg">
  <img alt="Axon Launcher: a calm home screen for Android TV and Google TV" src="docs/images/banner-light.svg" width="100%">
</picture>

<p align="center">
  <img alt="Android TV 9+" src="https://img.shields.io/badge/Android%20TV-9%2B-5AD5F9?style=flat-square&labelColor=0F1416">
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-C4C3EA?style=flat-square&labelColor=0F1416">
  <img alt="Material 3 Expressive" src="https://img.shields.io/badge/Material%203-Expressive-B3CAD4?style=flat-square&labelColor=0F1416">
  <img alt="16 languages" src="https://img.shields.io/badge/Languages-16-B8EAFF?style=flat-square&labelColor=0F1416">
  <a href="https://github.com/axon05/axon-launcher/releases/latest"><img alt="Latest release, updates itself" src="https://img.shields.io/github/v/release/axon05/axon-launcher?style=flat-square&label=Updates%20itself&labelColor=0F1416&color=5AD5F9"></a>
  <img alt="MIT license" src="https://img.shields.io/badge/License-MIT-DEE3E6?style=flat-square&labelColor=0F1416">
</p>

**Axon Launcher** replaces the Google TV home screen with a calm, focused one. Its layout is inspired by the home
screen of a well-known game console: one row of large app tiles, round system buttons below, and whatever is playing
right at the top. It is built natively with Jetpack Compose in Material 3 Expressive, with motion and shapes that
feel right on a remote.

**Install it once, and it keeps itself up to date:** every new release is offered right on your TV and installs with
one press. No computer, no ADB, no new download.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/features-dark.svg">
  <img alt="Features: a home screen at a glance, one search for every service, speaks your language, now playing, Google TV stays close, calm and fast" src="docs/images/features-light.svg" width="100%">
</picture>

## A look around

<p align="center">
  <img alt="Home screen with a test track in the player at the top, a row of app tiles and the round system buttons" src="docs/images/home.webp" width="100%">
</p>

<table>
  <tr>
    <td width="50%"><img alt="Movie search showing public domain films with placeholder posters, and a row of apps to search in" src="docs/images/search.webp"></td>
    <td width="50%"><img alt="Settings as a side panel over the home screen" src="docs/images/settings.webp"></td>
  </tr>
  <tr>
    <td align="center"><b>Search</b><br><sub>Movies and shows from every service, with the app they stream on</sub></td>
    <td align="center"><b>Settings</b><br><sub>A side panel over the home screen</sub></td>
  </tr>
</table>

## What it does well

- **Updates itself.** Axon checks for new releases in the background and offers each one on the TV. One press
  downloads and installs it, and the launcher comes straight back afterwards. Android checks every update's signature,
  and nothing installs without your confirmation.
- **Instant Home.** The Home button lands on Axon without a flash of the old home screen, and the Google TV
  dashboard is still there when you need it.
- **One search for everything.** Type or speak, and movies and shows from every streaming service show up with
  posters, together with how to watch them on your TV: free, subscription, rent or buy. Recent searches stay one
  press away.
- **Now playing.** Music and video from any app appear at the top with cover art and live progress, one step away
  from the app that plays them.
- **Your home row, your way.** The row starts with popular apps and stays exactly as you arrange it: move, add or
  remove apps from their options. Prefer it automatic? Turn off **Custom layout** and apps sort themselves by use.
  All apps are one tile away, sorted by name or by last use.
- **Google TV stays close.** Profiles, accounts, TV settings, inputs and accessories are all reachable from the
  round buttons.
- **Your colours.** Pick an accent colour: cyan, violet, green, orange or rose, each a full Material 3 colour
  scheme in dark and light.
- **Made for the remote.** Every screen works with the D-pad alone, with clear focus and gentle sounds.
- **Speaks your language.** The interface comes in 16 languages, and search results come from your country's
  streaming catalogue.
- **Light on the TV.** Nothing redraws while the screen is idle, so the remote stays responsive.

## Install

Download `axon-launcher.apk` from the [latest release](https://github.com/axon05/axon-launcher/releases/latest)
and install it with ADB:

```bash
adb connect <tv-ip-address>
adb install -r axon-launcher.apk
```

Or build it yourself (see below).

Then set it up once:

1. **Home button:** In the TV's settings under **System → Accessibility**, turn on the **Axon Launcher** service.
   From then on, the Home button opens the launcher, while Google TV keeps running in the background.
2. **Now playing:** Allow notification access so the player can show what is playing:
   ```bash
   adb shell cmd notification allow_listener app.axon.launcher/app.axon.launcher.MediaNotificationService
   ```
3. **Remote battery:** Confirm the Bluetooth request on first start.

If anything is missing later, **Settings → Permissions** asks again.

### Updates

This is the only time you need ADB. From now on, Axon updates itself:

1. When a new release is out, Axon shows **Update available** on the TV. You can also check any time with
   **Settings → Check for updates**.
2. Press **Update**. The first time, Android asks once whether Axon may install apps; allow it.
3. Confirm Android's install screen. A few seconds later Axon is back, on the new version.

### Languages

English, German, French, Spanish, Italian, Portuguese, Dutch, Polish, Turkish, Russian, Japanese, Korean,
Chinese (Simplified and Traditional), Arabic and Hindi. The launcher follows the TV's language; it can also be set
on its own:

```bash
adb shell cmd locale set-app-locales app.axon.launcher --locales en-US
```

## Privacy

Axon Launcher has no server of its own and collects nothing. It talks to these services directly from the TV;
each of them sees the TV's public IP address. Requests name the launcher (`AxonLauncher/<version>`).

- **Search:** Search terms, with the TV's region and language, go to the catalogue of
  [JustWatch](https://www.justwatch.com), and posters come from its image server. JustWatch allows
  non-commercial use of its API; its statement and the evidence are in [docs/JUSTWATCH.md](docs/JUSTWATCH.md).
- **Weather** (turn it off in **Settings → Weather**): to find the approximate location, the TV's IP address goes
  to [ipwho.is](https://ipwho.is) every six hours and after the network changes. That location, rounded to about
  100 m, goes to [Open-Meteo](https://open-meteo.com) for the current weather about every 30 minutes. No GPS and
  no location permission. Weather data by [Open-Meteo.com](https://open-meteo.com), licensed under
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- **Updates:** The launcher asks GitHub for the latest release when it starts, whenever you return to it and every
  five minutes while it's on screen. A new version is downloaded from GitHub only when you choose **Update**, and
  nothing is installed without your confirmation.
- Nothing else leaves the TV.
- **Accessibility service:** It sees which app is in front and passes every button through unchanged, except
  Home and buttons you assign yourself. It reads screen content only briefly, in the app you pick from Axon's
  search. It stores and sends nothing.
- **History and settings** stay on the TV, separately for each Google TV profile.

## Back to Google TV

Turn off **Settings → Take over Home button**, turn off the service under **Accessibility**, or remove the app:

```bash
adb uninstall app.axon.launcher
```

## Build

Requirements: the Android SDK (`android/local.properties` with `sdk.dir=…`) and JDK 17 or newer.

```bash
cd android
./gradlew assembleDebug testDebugUnitTest
```

The APK ends up in `android/app/build/outputs/apk/debug/app-debug.apk`. It runs on Android 9 and newer.

## For developers

Axon Launcher comes with a full set of developer tools. Press the version in **Settings → About Axon Launcher**
five times to unlock the **Developer options** on the TV: test accounts, test media, test apps and inputs, an
alignment grid, a frame rate counter, a key log, right-to-left and large-text checks, simulated updates and
offline search, and maintenance tools. Everything is also available over ADB.

The [developer guide](docs/DEVELOPERS.md) documents every tool and command, along with building, signing,
releases and the release notes format.

The tools used to test it on the TV are in their own repo, [android-tv-devtools](https://github.com/axon05/android-tv-devtools):
a phone as a real Bluetooth remote controlled over adb, CPU and memory load, frame measurements, Perfetto trace
analysis, a stress test, a walkthrough with screenshots and a heap leak finder. They work for any Android TV app.

## License

Copyright (c) 2026 Felix Beckmann. Axon Launcher is released under the [MIT license](LICENSE). The app and input list, the remote button service and
the ADB `config` format come from [CleanFrame TV](https://github.com/mdrzn/cleanframe-tv) by Nathan Clark (MIT). All
third-party parts are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). It is not affiliated with Google or
any console maker; all app names and logos belong to their owners.
