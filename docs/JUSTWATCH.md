<picture>
  <source media="(prefers-color-scheme: dark)" srcset="images/header-justwatch-dark.svg">
  <img alt="From JustWatch to TMDB: why the movie search changed its catalogue" src="images/header-justwatch-light.svg" width="100%">
</picture>

Up to version 1.1.10, Axon Launcher's movie and show search asked JustWatch's catalogue directly
(`apis.justwatch.com/graphql`) and loaded posters from `images.justwatch.com`. JustWatch has no public API for
apps; the use relied on a note in a third-party library that allowed non-commercial use.

## What JustWatch said

On 2026-12-03 Axon asked JustWatch's data partner team by email whether this use is fine. The request word for
word, without the greeting and the signature:

> I maintain Axon Launcher, a free, open-source home screen for Android TV and Google TV (MIT license, no ads, no
> paid features, no tracking):
> https://github.com/axon05/axon-launcher
>
> Its search lets people find a movie or show and see which of their installed streaming apps has it. For that,
> each TV queries apis.justwatch.com/graphql directly (the same requests justwatch.com makes) and loads posters from
> images.justwatch.com. A few details:
>
> - Requests openly identify the app: https://github.com/axon05/axon-launcher
> - The search only runs after typing pauses, results are cached on the TV, and at most 16 titles are requested per
>   query.
> - No data is stored on a server or redistributed; everything is shown only on the user's TV.
> - JustWatch is credited in the app's About screen, in the README and in the third-party notices.
>
> Since there is no public API, I'd like to ask whether this use is okay for you. If not, or if you'd prefer a
> different setup (fewer requests, an attribution format or logo, a link back to JustWatch for each title), please
> let me know and I'll change the app accordingly, or remove the integration.

<img alt="The request in the mail client: subject, date, the recipient data-partner@justwatch.com and the text above; the sender's address is blacked out" src="images/justwatch/request.webp" width="100%">

A Junior Partnerships Manager at JustWatch GmbH answered on 2026-12-18, with the data partner team in copy. The
answer word for word, without the greeting and the signature:

> Thank you for your email.
>
> The endpoints apis.justwatch.com/graphql and images.justwatch.com power justwatch.com and are not intended for
> use by third-party applications. Any use of JustWatch data requires an API licence.
>
> Our API licence fees typically start at approximately €900 per month, depending on the countries, providers and
> refresh frequency.
>
> Alternatively we offer the Widget option: A free, non-customisable option that displays streaming information for
> selected services and markets on a website. Here is the Widget documentation.

<img alt="The answer in the mail client: date, data-partner@justwatch.com in copy, the text above and the signature with the JustWatch logo, Junior Partnerships Manager, JustWatch GmbH, London, UK; the name and the personal addresses are blacked out" src="images/justwatch/answer.webp" width="100%">

The pictures come from the mail thread; names and personal addresses are blacked out.

The widget is meant for websites and can't be changed, so it doesn't fit a TV app.

## What changed

Version 1.1.11 removed every request to JustWatch. The search now uses [TMDB](https://www.themoviedb.org), whose
API is free for private, non-commercial use with your own key: see [Movies and shows](../README.md#movies-and-shows).
Where to watch a title comes from TMDB's watch providers. TMDB gets that data from JustWatch under its own
agreement and asks apps to name JustWatch as the source, which Axon does in **About** and in the
[third-party notices](../THIRD_PARTY_NOTICES.md). Axon itself doesn't contact JustWatch.
