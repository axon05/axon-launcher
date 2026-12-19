# Third-party notices

| What | Terms |
|---|---|
| From [CleanFrame TV](https://github.com/mdrzn/cleanframe-tv): the app and HDMI input list with saved input names, app launching and opening the previous launcher (`DeviceCatalog.kt`), the remote button service (`KeyRemapService.kt`) and the ADB `config` format with `inputNames` and `buttons` | MIT License, Copyright (c) 2026 Nathan Clark, text in `android/app/src/main/assets/licenses/cleanframe-tv-MIT.txt` (included in the app) |
| Jetpack Compose, Material 3, AndroidX libraries and Material Symbols icons | Apache License 2.0, text in `android/app/src/main/assets/licenses/apache-2.0.txt` (included in the app) |
| Gradle wrapper (`android/gradlew`, `android/gradle/wrapper/`) | Apache License 2.0, same text |
| Google Sans Flex font (`android/app/src/main/res/font/google_sans_flex.ttf`, unmodified) | SIL Open Font License 1.1, text in `android/app/src/main/assets/licenses/google-sans-flex-OFL.txt`; "Google Sans" is a trademark of Google LLC |
| Graphics in `docs/images` (banner, features, headers, architecture, chips) | Drawn by `docs/design/graphics.py`; contain Google Sans Flex letters as outlines (SIL Open Font License 1.1, embedding allowed) and Material Symbols icons from `docs/design/icons` (Apache License 2.0) |
| Movie and show data, posters | [TMDB](https://www.themoviedb.org) API with the user's own key ([terms of use](https://www.themoviedb.org/api-terms-of-use)), requested at search time and shown only on that TV, not distributed. This product uses the TMDB API but is not endorsed or certified by TMDB |
| Where to watch (streaming offers) | Data by [JustWatch](https://www.justwatch.com), received through TMDB's watch providers and credited as TMDB requires; Axon doesn't contact JustWatch |
| Weather data | [Open-Meteo.com](https://open-meteo.com), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/); requested on the TV and shown there as a weather icon and a temperature rounded to whole degrees (°F in some regions), not distributed |
| Approximate location for the weather | [ipwho.is](https://ipwho.is), from the TV's IP address, requested on the TV, not distributed |
| App icons and banners of installed apps | Read from the TV at runtime and shown only there, not distributed |

Google TV, YouTube, Netflix, Disney+, Prime Video, Apple TV and other names and logos belong to their owners. Axon
Launcher is not affiliated with any of them.
