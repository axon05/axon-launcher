<picture>
  <source media="(prefers-color-scheme: dark)" srcset="images/header-justwatch-dark.svg">
  <img alt="From JustWatch to TMDB: why the movie search changed its catalogue" src="images/header-justwatch-light.svg" width="100%">
</picture>

Up to version 1.1.10, Axon Launcher's movie and show search asked JustWatch's catalogue directly
(`apis.justwatch.com/graphql`) and loaded posters from `images.justwatch.com`. JustWatch has no public API for
apps; the use relied on a note in a third-party library that allowed non-commercial use.

## What JustWatch said

On 2026-12-03 Axon asked JustWatch's data partner team whether this use is fine for a free, open source app. On
2026-12-18 JustWatch answered: these endpoints power justwatch.com and are not meant for third-party apps, and any
use of JustWatch data needs a paid API licence. The only free option is JustWatch's widget for websites, which
doesn't fit a TV app.

## What changed

Version 1.1.11 removed every request to JustWatch. The search now uses [TMDB](https://www.themoviedb.org), whose
API is free for private, non-commercial use with your own key: see [Movies and shows](../README.md#movies-and-shows).
Where to watch a title comes from TMDB's watch providers. TMDB gets that data from JustWatch under its own
agreement and asks apps to name JustWatch as the source, which Axon does in **About** and in the
[third-party notices](../THIRD_PARTY_NOTICES.md). Axon itself doesn't contact JustWatch.
