<picture>
  <source media="(prefers-color-scheme: dark)" srcset="images/header-justwatch-dark.svg">
  <img alt="JustWatch's terms: what JustWatch says about using its API" src="images/header-justwatch-light.svg" width="100%">
</picture>

Axon Launcher's movie and show search asks JustWatch's catalogue (`apis.justwatch.com/graphql`) and loads posters
from `images.justwatch.com`. JustWatch offers no public, documented API; its official Data API is for partners
under contract. This page collects what JustWatch has said about using the API, word for word, and where
the statement comes from. Permission for Axon was also asked by email to
data-partner@justwatch.com on 2026-12-03; no answer yet.

## The statement

The most-used open source library for the API, [dawoudt/JustWatchAPI](https://github.com/dawoudt/JustWatchAPI),
carries this disclaimer in its README, written in JustWatch's own voice. Quoted unchanged as of 2026-12-17:

> **This is not the official JustWatch API.**
>
> The work of many developers went and is still going into the development and maintenance of the data and the API. The main business of JustWatch is to operate a streaming guide with apps for iOS, Android and TV that offers the data for business intelligence and marketing. Therefore it is prohibited to use the API for commercial purposes, meaning all purposes intended for, or directed towards, commercial advantage or monetization by an individual or organization (consumer service, data science, business intelligence etc.). The API may be used for non-commercial purposes such as private projects, but please be respectful with your API calls to prevent an overload on the API.
>
> JustWatch does not warrant that the API is free of inaccuracies, errors, bugs, malicious code or interruptions or that it is reliable, flawless, complete or otherwise valid. JustWatch does not warrant that the API will meet your requirements, will be available without interruption, or that the results from its use will be accurate or reliable, the quality of the products, services, information or other materials received through the API meets your expectations, and errors regarding the API are corrected. Use of the API is at your sole discretion and risk. You are solely responsible for any damages resulting from your use of the API, including damage to its system or loss of data. JustWatch can disable and change the API at any time without notice and without giving any reason. JustWatch excludes any liability to the extent permitted for direct, indirect or incidental damages, consequential damages, lost profits, quantifiable pecuniary losses arising out of or in connection with the use of the API.
> Incorrect or prohibited use of the API, for example for commercial use, may result in a claim for damages by JustWatch.
>
> If you would like to work with JustWatch and use the official Data API take a look at JustWatch Media and contact us at data-partner@justwatch.com. Currently, JustWatch can only work with bigger partners and clients. JustWatch is also hiring: https://www.justwatch.com/us/talent and has some interesting open source projects on GitHub.

The first version, from 2019, said:

> The work of many developers went and is still going into the development and maintenance of the data and the API. JustWatch's main business is to operate a [streaming guide](https://www.justwatch.com/) with apps for iOS and Android. They offer the data for business intelligence and marketing. Therefore it is prohibited to use the API for commercial use (consumer service, data science, business intelligence, etc.). It is ok to use the API for private projects, but please be respectful with your API calls to not put too much load on the API. The API is not supported in any way and will change frequently without warning.

## Who wrote it

Both versions were added by Philipp Defner (GitHub [`dewey`](https://github.com/dewey)), who works at JustWatch:

| What | Date | Link |
|---|---|---|
| Commit "Add disclaimer to README", the first version | 2019-07-16 16:26 UTC | [aaf9b0d](https://github.com/dawoudt/JustWatchAPI/commit/aaf9b0d9a44d38d42949ab8ae825a390e2d479f6) |
| Commit "Add disclaimer", the current version | 2023-07-12 14:37 UTC | [d29fdee](https://github.com/dawoudt/JustWatchAPI/commit/d29fdee4178585d4d5ab3ffab7c9efc91433daec) |
| The README today, with the current version | – | [README.md](https://github.com/dawoudt/JustWatchAPI/blob/master/README.md) |
| His profile names `@justwatchcom` as his company | – | [github.com/dewey](https://github.com/dewey) |
| He is a public member of JustWatch's GitHub organization | – | [justwatchcom/people](https://github.com/orgs/justwatchcom/people?query=dewey) |
| He maintains JustWatch's repositories, e.g. merging pull requests in `justwatchcom/sql_exporter` | 2025-09-22 | [2d6a271](https://github.com/justwatchcom/sql_exporter/commit/2d6a2715e21e073b5e03a9a7bdc0ff698e763737) |

Other libraries copy the same text unchanged, for example
[lufinkey/node-justwatch-api](https://github.com/lufinkey/node-justwatch-api) and
[Colaski/global-streaming-search](https://github.com/Colaski/global-streaming-search).

## Screenshots

Taken on 2026-12-17 between 00:24 and 00:25 CET (UTC+01:00); the time and the page's link are stamped on each.
The commit pages load their dates only in a browser with JavaScript, so the dates above come from GitHub's API.

| | |
|---|---|
| ![The 2023 commit by dewey with the current disclaimer](images/justwatch/1-disclaimer-2023.webp) | ![The 2019 commit by dewey with the first disclaimer](images/justwatch/2-disclaimer-2019.webp) |
| ![The README today](images/justwatch/3-readme-today.webp) | ![dewey's profile, company @justwatchcom](images/justwatch/4-author-profile.webp) |
| ![dewey as a member of the JustWatch organization](images/justwatch/5-justwatch-member.webp) | ![dewey merging a pull request in a JustWatch repository](images/justwatch/6-justwatch-repo-commit.webp) |

## How Axon keeps to it

- **Non-commercial:** Axon Launcher is free and open source, with no ads, no accounts and no income.
- **No overload:** the search runs only after typing pauses, repeats come from a cache, and each search asks for
  at most 16 titles. Posters are loaded in a small size (332 px wide) and cached.
- **Open about who asks:** every request names the launcher (`AxonLauncher/<version> (+https://github.com/axon05/axon-launcher)`).
- **Nothing passed on:** catalogue data and posters are only shown on the TV that asked for them.

This is no formal license: JustWatch can change or disable the API at any time, and the statement is in a
third-party README, not on justwatch.com. If JustWatch objects, the search moves to another catalogue.
