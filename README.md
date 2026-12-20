<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="Play Next icon">

# Play Next

An Android app for keeping track of the movies, series and games you want to get to. Built with Kotlin and Jetpack Compose, and inspired by the iOS app [Sequel](https://getsequel.app).

This is a personal project that I use on my own phone. There is no download; to try it, build it with your own free API keys.

<p>
  <img src="docs/discover.jpg" width="24%" alt="Discover tab with trending titles and upcoming movies">
  <img src="docs/movie.jpg" width="24%" alt="Details page for a movie">
  <img src="docs/series.jpg" width="24%" alt="Details page for a series">
  <img src="docs/game.jpg" width="24%" alt="Details page for a game, with time to beat and platforms">
</p>

## Features

- **Library:** to watch or play, in progress and done, with a 1–10 priority and 1–5 star ratings
- **Discover:** search, trending and upcoming titles, and a "For you" row based on your ratings
- **Details:** synopsis, trailer, cast and crew, time to beat for games, and IMDb, Rotten Tomatoes and Metacritic scores
- **Themed pages:** each details page takes its colours from the poster and shows the title's own logo when there is one
- **Series progress:** track the last episode you watched, season by season
- **Collections:** group titles, with sections inside each collection
- **Reminders:** a notification on release day and for new episodes
- **Widgets:** two home-screen widgets for what's up next
- **Backup:** export and import the library as a JSON file

## Tech

Kotlin, Jetpack Compose (Material 3), Room, Retrofit, kotlinx.serialization, WorkManager, Glance and Coil. Pages show cached data first, then refresh.

Data comes from [TMDB](https://www.themoviedb.org), [IGDB](https://www.igdb.com) and [OMDb](https://www.omdbapi.com). This product uses the TMDB API but is not endorsed or certified by TMDB.

## Build it

You need JDK 17 or 21 and the Android SDK. The app runs on Android 8.0 and later.

1. Copy `local.properties.example` to `local.properties`, set `sdk.dir` to your Android SDK folder, and add your keys. Anything without a key shows a "not set up" message. `OMDB_API_KEY` is optional.
2. Run `./gradlew assembleDebug`, or open the project in Android Studio.

The keys are compiled into the app, so don't share an APK you build.

The app used to be called Shelf, so the code and package names still use that name.
