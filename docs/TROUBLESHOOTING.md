<picture>
  <source media="(prefers-color-scheme: dark)" srcset="images/header-troubleshooting-dark.svg">
  <img alt="Troubleshooting: when something doesn't work as it should" src="images/header-troubleshooting-light.svg" width="100%">
</picture>

Most problems come from a permission or a setting that's off. **Settings → Permissions** on the TV asks again for
everything that's missing; try that first. The ADB commands below need a computer in the same network, see
[Install](../README.md#install).

## Contents

- [The Home button opens Google TV](#the-home-button-opens-google-tv)
- [The player stays empty](#the-player-stays-empty)
- [Movies and shows don't show up in the search](#movies-and-shows-dont-show-up-in-the-search)
- [Updates](#updates)
- [Weather](#weather)
- [Remote battery](#remote-battery)
- [Language](#language)
- [The launcher crashed](#the-launcher-crashed)
- [Still stuck](#still-stuck)

## The Home button opens Google TV

The Home button reaches Axon only through its accessibility service.

1. Open **Settings** in Axon. If **Take over Home button** says *Turn on the service in Accessibility*, press it and
   turn on **Axon Launcher** under **System → Accessibility**.
2. If the service is on, check that **Take over Home button** is switched on as well.
3. Android sometimes turns the service off after a system update. Turning it on again is enough. Over ADB (this
   replaces the list of enabled accessibility services, so add others you use, separated by `:`):

   ```bash
   adb shell settings put secure enabled_accessibility_services app.axon.launcher/app.axon.launcher.KeyRemapService
   ```

## The player stays empty

The player at the top shows what other apps play only with notification access:

```bash
adb shell cmd notification allow_listener app.axon.launcher/app.axon.launcher.MediaNotificationService
```

Some apps don't announce what they play; then the player stays empty for them.

## Movies and shows don't show up in the search

Movies and shows come from [TMDB](https://www.themoviedb.org) and need your own TMDB key. It's free for private,
non-commercial use.

| What you see | What to do |
|---|---|
| A banner *Movies and shows need a TMDB key* | Create an account at themoviedb.org and request a key under **Settings → API**. Enter the **API Read Access Token** or the **API Key** right in the banner, or in **Settings → TMDB key** |
| *TMDB didn't accept the key* | The key has a typo or was revoked on themoviedb.org. Enter it again in **Settings → TMDB key** |
| *The search service can't be reached right now* | The TV has no internet connection, or TMDB is down. The search tries again with the next letter you type |
| Titles, but no apps to watch them in | The streaming apps that have the title aren't installed on the TV; *Also on* names the services. Offers are those of your TV's region (**TV settings → System → Language and region**) |

Typing the long access token with the remote is tedious. Two easier ways:

- Type it on your phone with the **Google TV** app's keyboard (remote → keyboard).
- Set it from a computer over ADB:

  ```bash
  adb shell am broadcast -a app.axon.launcher.action.CONFIG --es tmdbKey <key>   # set
  adb shell am broadcast -a app.axon.launcher.action.CONFIG --es tmdbKey off     # remove
  ```

The key is stored only on the TV. It isn't part of a settings backup and never shown again.

## Updates

| What you see | What to do |
|---|---|
| *GitHub can't be reached right now* | No internet connection, or GitHub is down. **Settings → Check for updates** tries again |
| Android doesn't show its install screen | Allow Axon to install apps: **TV settings → Apps → Security & restrictions → Unknown sources → Axon Launcher**. Android also asks this the first time you press **Update** |
| *The download is not newer* or *is a different app* | The download is broken or not the right file. Try again later, or install the APK from the [latest release](https://github.com/axon05/axon-launcher/releases/latest) with `adb install -r` |
| *The update could not be installed* | Install the APK from the latest release with `adb install -r axon-launcher.apk`. Your settings stay |

## Weather

The weather needs no location permission: the location comes from the internet connection's IP address. If it's
missing, check that **Settings → Weather** is on. With a VPN, the weather is that of the VPN's location.

## Remote battery

The remote's battery level appears after you allow the Bluetooth request on first start. If you said no,
**Settings → Permissions** asks again. Not every remote reports its battery level.

## Language

Axon follows the TV's language. To set its own language, use one of the commands in
[Languages](../README.md#languages), for example:

```bash
adb shell cmd locale set-app-locales app.axon.launcher --locales en-US
```

## The launcher crashed

Axon restarts itself after a crash and keeps a log of the last crashes on the TV, nothing is sent anywhere. To read
it, unlock the **Developer options** (press the version in **Settings → About Axon Launcher** five times) and choose
**Write crash log to the log**, then:

```bash
adb logcat -d -s AxonLauncher
```

## Still stuck

[Open an issue](https://github.com/axon05/axon-launcher/issues) with the Axon version (**Settings → About Axon
Launcher**), the TV model and what happened. The crash log helps if there is one. To go back to Google TV's own home
screen in the meantime, see [Back to Google TV](../README.md#back-to-google-tv).
