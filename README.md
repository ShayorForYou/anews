# Anews: anime news, episode calendar and watchlist for Android

<p align="center">
  <img src="docs/site/feature.png" width="820" alt="Anews: know when the next episode airs" />
</p>

Anews tells you when the next episode airs, keeps your place in every anime and manga you follow, and brings together news from 14 outlets. No account, no ads, and your list stays on your phone.

**[Download the latest APK](../../releases/latest)** · **[Website](https://shayorforyou.github.io/anews/)** · Guides: [episode calendar](https://shayorforyou.github.io/anews/anime-episode-calendar/) · [episode alerts](https://shayorforyou.github.io/anews/anime-episode-alerts/) · [import from AniList or MyAnimeList](https://shayorforyou.github.io/anews/import-anilist-myanimelist/)

<p align="center">
  <img src="docs/site/home-dark.webp" width="200" alt="Home with a featured show and the shows to continue" />
  <img src="docs/site/calendar-light.webp" width="200" alt="Calendar with the episodes of the week" />
  <img src="docs/site/list-dark.webp" width="200" alt="My List with progress on every title" />
  <img src="docs/site/details-dark.webp" width="200" alt="Details of a show with its schedule" />
</p>

## Features

**Calendar**
- Every episode of the coming week, in your own time zone, or any other days you pick.
- Switch between everything and only the shows on your list.

**My List**
- Anime and manga under Watching, Planned, Finished and Paused, each with your progress.
- A countdown to your next episode, search, and sorting by recent, next episode, most to catch up, name or score.
- Save a copy of your list to a file and put it back on any phone.
- Seasons for long shows such as One Piece, and your progress never runs past what has aired.

**Alerts**
- New episodes as they air in Japan, or 30 minutes, 1 hour or 3 hours later if your service is behind.
- New chapters in English, news about your titles, and sequels once they are announced.
- Quiet hours, a daily summary, and a "Mark as watched" button on the notification.

**Widget**
- A card for each title on your list, with its cover, a live countdown to the next episode and a line that shows how far you are. Arrows turn the cards.
- Episodes to watch and chapters to read have cards too. Small, wide or tall, in the colours of your theme.

**News**
- 14 outlets to choose from, including Anime News Network, Crunchyroll News, MyAnimeList and Anime Corner.
- The same story from several outlets is shown once, and articles open in a clean reader with links and pictures you can enlarge.
- Search the stories of the last three weeks.

**Explore**
- Trending anime and manga, genres, and search by English or Japanese name.

**Your colours**
- Six themes, light, dark or automatic, or your own theme from three colours.

## Install

1. Download `anews-<version>.apk` from [Releases](../../releases/latest).
2. Open it on your phone. Android asks you to allow the install the first time.

Requires Android 8.0 or newer. The download is about 3 MB. Each release has a `SHA256SUMS.txt` to check it against.

## Privacy

There is no account, no advertising and no analytics. The list, settings and history are kept on the phone. If Android's own backup is switched on, it includes them.

The app talks to these services to do its work: [AniList](https://anilist.co) for titles and schedules, [MangaDex](https://mangadex.org) for chapter dates, [Wikipedia](https://en.wikipedia.org) and [TVmaze](https://www.tvmaze.com) for the seasons of long shows, YouTube for trailer pictures, the outlets you read, and this project’s own website and release page on GitHub to see once a day whether there is a new version. More on the [privacy page](https://shayorforyou.github.io/anews/privacy/).

## Building

Kotlin and Jetpack Compose. Open the project in Android Studio, or run:

```sh
./gradlew assembleDebug        # a debug build
./gradlew testDebugUnitTest lintDebug
./gradlew assembleRelease      # optimised; signed with the debug key when no release key is given
```

## Releasing

Everything happens on `main`. Every push to it is tested, linted and built by [GitHub Actions](.github/workflows/ci.yml). A tag publishes a release.

1. Raise `versionName` and `versionCode` in `app/build.gradle.kts`, and `version` in `docs/version.json`, from which installed apps learn of the release. They wait until it is really out. Leave that file alone for a trial version such as `1.1.0-beta1`.
2. Write `.github/release-notes/<version>.md`.
3. Push `main`, then the tag:

```sh
git tag 1.0.1 && git push origin main 1.0.1
```

The tag must equal `versionName`. The workflow tests again, signs the APK, and publishes it with its checksum and the notes. The signing key lives only in the repository secrets listed at the top of the workflow.

The website is plain HTML in [`docs`](docs), served by GitHub Pages.

## Credits and rights

Copyright 2026 ShayorForYou. All rights reserved: the code can be read here, but no licence is given to reuse it.

The fonts are under the SIL Open Font License, with their texts in [`licenses`](licenses). Covers, titles and articles belong to their owners. Anews is not affiliated with AniList, MyAnimeList, Crunchyroll or any other service or outlet named here.
