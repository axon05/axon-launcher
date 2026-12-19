<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/banner-dark.gif">
  <img alt="Axon Launcher: a calm home screen for Android TV and Google TV. The focus moves over the app tiles while music plays" src="docs/images/banner-light.gif" width="100%">
</picture>

<p align="center">
  <a href="https://github.com/axon05/axon-launcher/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/axon05/axon-launcher?style=flat-square&label=Release&labelColor=0F1416&color=5AD5F9"></a>
  <img alt="Android TV 9+" src="https://img.shields.io/badge/Android%20TV-9%2B-5AD5F9?style=flat-square&labelColor=0F1416">
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-C4C3EA?style=flat-square&labelColor=0F1416">
  <img alt="Material 3 Expressive" src="https://img.shields.io/badge/Material%203-Expressive-C4C3EA?style=flat-square&labelColor=0F1416">
  <img alt="16 languages" src="https://img.shields.io/badge/Languages-16-B8EAFF?style=flat-square&labelColor=0F1416">
  <img alt="MIT license" src="https://img.shields.io/badge/License-MIT-DEE3E6?style=flat-square&labelColor=0F1416">
</p>

**Axon Launcher** replaces the Google TV home screen with a calm, focused one: one row of large app tiles, round
system buttons below, and whatever is playing right at the top. It is built natively with Jetpack Compose in
Material 3 Expressive, with motion and shapes that feel right on a remote.

> [!TIP]
> **Install it once, and it keeps itself up to date.** Every new release is offered right on your TV and installs
> with one press. No computer, no ADB, no new download.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/features-dark.svg">
  <img alt="Features: updates itself, one search for every service, your row in your order, now playing, speaks your language, calm and fast" src="docs/images/features-light.svg" width="100%">
</picture>

## Contents

- [A look around](#a-look-around)
- [What it does](#what-it-does)
- [Install](#install) · [Movies and shows](#movies-and-shows) · [Updates](#updates) · [Languages](#languages)
- [Privacy](#privacy)
- [Troubleshooting](docs/TROUBLESHOOTING.md) · [Back to Google TV](#back-to-google-tv)
- [Build](#build) · [For developers](#for-developers)
- [License](#license)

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

## What it does

### Every day

- **Instant Home.** The Home button lands on Axon without a flash of the old home screen, and the Google TV
  dashboard is still there when you need it.
- **One search for everything.** Type or speak, and movies and shows from every streaming service show up with
  posters and how to watch them: free, subscription, rent or buy (with a free [TMDB key](#movies-and-shows)).
  Your apps and the search inside an app work without one. Recent searches stay one press away.
- **Now playing.** Music and video from any app appear at the top with cover art and live progress. Press once to
  pause, twice for the next track, three times for the previous one; hold to open the app.
- **Updates itself.** New releases are offered on the TV with what changed, each entry marked New or Fix. One press
  downloads and installs it; Android checks the signature, and nothing installs without your confirmation.

### Your way

- **Your home row.** The row starts with popular apps and stays exactly as you arrange it. Move an app with the
  remote: arrows on the lifted tile show where it can still go. Prefer it automatic? Turn off **Custom layout** and
  apps sort themselves by use. All apps are one tile away, sorted by name or by last use, and apps you hide wait at
  the end.
- **Your colours.** Cyan, violet, green, orange or rose, each a full Material 3 colour scheme in dark and light.

- **Your language.** 16 languages, right to left included, and search results from your country's streaming
  catalogue.
- **Google TV stays close.** Profiles, accounts, TV settings, inputs and accessories are all reachable from the
  round buttons.

### Under the hood

- **Made for the remote.** Every screen works with the D-pad alone, with clear focus and gentle sounds. TalkBack
  names every tile and button.
- **Light on the TV.** Nothing redraws while the screen is idle, and the player's progress bar runs on its own
  thread, so the remote always answers.
- **Weather** next to the clock, without a location permission (see [Privacy](#privacy)).

## Install

Download `axon-launcher.apk` from the [latest release](https://github.com/axon05/axon-launcher/releases/latest)
and install it with ADB, or [build it yourself](#build):

```bash
adb connect <tv-ip-address>
adb install -r axon-launcher.apk
```

Then set it up once:

1. **Home button:** In the TV's settings under **System → Accessibility**, turn on the **Axon Launcher** service.
   From then on, the Home button opens the launcher, while Google TV keeps running in the background.
2. **Now playing:** Allow notification access so the player can show what is playing:
   ```bash
   adb shell cmd notification allow_listener app.axon.launcher/app.axon.launcher.MediaNotificationService
   ```
3. **Remote battery:** Confirm the Bluetooth request on first start.

If anything is missing later, **Settings → Permissions** asks again. More help: [Troubleshooting](docs/TROUBLESHOOTING.md).

### Movies and shows

Movies, shows and where to watch them come from [TMDB](https://www.themoviedb.org), with your own key. It's free
for private, non-commercial use:

1. Create an account at [themoviedb.org](https://www.themoviedb.org/signup) and request a key under
   [Settings → API](https://www.themoviedb.org/settings/api).
2. Enter the **API Read Access Token** or the **API Key** on the TV: right in the banner that the search shows
   without a key, or in **Settings → TMDB key**. The **Google TV** app on your phone has a keyboard for the long
   token. Or from a computer:
   ```bash
   adb shell am broadcast -a app.axon.launcher.action.CONFIG --es tmdbKey <key>
   ```

The key stays on the TV: it isn't part of a settings backup and is never shown again. **Settings → TMDB key**
replaces or removes it (`--es tmdbKey off` over ADB).

### Updates

This is the only time you need ADB. From now on, Axon updates itself:

1. When a new release is out, Axon shows **Update available** on the TV, with what changed. You can also check any
   time with **Settings → Check for updates**.
2. Press **Update**. The first time, Android asks once whether Axon may install apps; allow it.
3. Confirm Android's install screen. A few seconds later Axon is back, on the new version.

What changed in each version: [releases on GitHub](https://github.com/axon05/axon-launcher/releases), each linking its documentation and test protocol.

### Languages

The interface comes in 16 languages. The launcher follows the TV's language; it can also be set on its own:

```bash
adb shell cmd locale set-app-locales app.axon.launcher --locales en-US   # English
adb shell cmd locale set-app-locales app.axon.launcher --locales de-DE   # German
adb shell cmd locale set-app-locales app.axon.launcher --locales fr-FR   # French
adb shell cmd locale set-app-locales app.axon.launcher --locales es-ES   # Spanish
adb shell cmd locale set-app-locales app.axon.launcher --locales it-IT   # Italian
adb shell cmd locale set-app-locales app.axon.launcher --locales pt-BR   # Portuguese
adb shell cmd locale set-app-locales app.axon.launcher --locales nl-NL   # Dutch
adb shell cmd locale set-app-locales app.axon.launcher --locales pl-PL   # Polish
adb shell cmd locale set-app-locales app.axon.launcher --locales tr-TR   # Turkish
adb shell cmd locale set-app-locales app.axon.launcher --locales ru-RU   # Russian
adb shell cmd locale set-app-locales app.axon.launcher --locales ja-JP   # Japanese
adb shell cmd locale set-app-locales app.axon.launcher --locales ko-KR   # Korean
adb shell cmd locale set-app-locales app.axon.launcher --locales zh-CN   # Chinese (Simplified)
adb shell cmd locale set-app-locales app.axon.launcher --locales zh-TW   # Chinese (Traditional)
adb shell cmd locale set-app-locales app.axon.launcher --locales ar      # Arabic (right to left)
adb shell cmd locale set-app-locales app.axon.launcher --locales hi-IN   # Hindi
adb shell cmd locale set-app-locales app.axon.launcher --locales ""      # follow the TV again
```

## Privacy

Axon Launcher has no server of its own and collects nothing. It talks to these services directly from the TV; each
of them sees the TV's public IP address. Requests name the launcher (`AxonLauncher/<version>`).

| Service | What it gets | When |
|---|---|---|
| [TMDB](https://www.themoviedb.org) | Search terms, the TV's region and language and your TMDB key; posters come from its image server | When you search, only with your key. Where to watch: data by JustWatch, through TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB. Until 1.1.10 the search used JustWatch directly: [why it changed](docs/JUSTWATCH.md) |
| [ipwho.is](https://ipwho.is) | The TV's IP address, for the approximate location | Every six hours and after the network changes; off with **Settings → Weather** |
| [Open-Meteo](https://open-meteo.com) | That location, rounded to about 100 m | About every 30 minutes; off with **Settings → Weather**. No GPS and no location permission. Weather data by Open-Meteo.com, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| GitHub | A request for the latest release | When the launcher starts, when you return to it and every five minutes while it's on screen. A new version is downloaded only when you choose **Update** |

Nothing else leaves the TV.

- **Accessibility service:** It sees which app is in front and passes every button through unchanged, except Home
  and buttons you assign yourself. It reads screen content only briefly, in the app you pick from Axon's search. It
  stores and sends nothing.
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

| Guide | What's in it |
|---|---|
| [Troubleshooting](docs/TROUBLESHOOTING.md) | Home button, player, movie search and TMDB key, updates, weather, crashes |
| [Developer guide](docs/DEVELOPERS.md) | Building, the developer menu on the TV, every ADB command, network debugging, logs, releases |
| [Releases](https://github.com/axon05/axon-launcher/releases) | Every version, each with its documentation (`docs/releases/v<version>.md`) and test protocol |
| [android-tv-devtools](https://github.com/axon05/android-tv-devtools) | The tools used to test it on the TV: a phone as a Bluetooth remote, load, frame measurements, Perfetto analysis, a stress test, a heap leak finder. They work for any Android TV app |

Press the version in **Settings → About Axon Launcher** five times to unlock the **Developer options** on the TV:
test data, overlays for checking the design, simulations and maintenance tools. Everything is also available over
ADB.

## License

Copyright (c) 2026 Felix Beckmann. Axon Launcher is released under the [MIT license](LICENSE). The app and input
list, the remote button service and the ADB `config` format come from
[CleanFrame TV](https://github.com/mdrzn/cleanframe-tv) by Nathan Clark (MIT). All third-party parts are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Axon Launcher is not affiliated with Google or any console maker;
all app names and logos belong to their owners.
