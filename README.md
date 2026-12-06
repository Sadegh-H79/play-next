# Play Next (formerly Shelf) — a Sequel-style media tracker for Android

A personal Android app that recreates what the Sequel iOS app does: one place to track the
movies, series, games and books you want to get to. Built from Sequel's public feature set
(not from its code), in Kotlin + Jetpack Compose.

## What it does

| Sequel feature | Play Next |
|---|---|
| One library for all media, with statuses | Library tab: To watch / Watching / Watched (wording adapts per type), filter by type |
| Smart search across all media types | Search tab queries TMDB, IGDB and Open Library at once |
| Synopsis, ratings, trailers | Details screen with overview, average rating + count, YouTube trailer |
| Cast & crew filmographies | Tap any person → their filmography |
| More books by an author | Book details → "More by …", author page |
| Time to beat (games) | From IGDB's time-to-beat data |
| Popular & upcoming titles | Discover tab: trending, upcoming/popular movies, popular/airing series, anticipated & new games, trending books |
| Collections | Collections tab, add from any details screen |
| Rate what you finish | 1–5 stars once an item is marked done |
| Long-press to change status | Long-press any poster in the library |
| Release reminders | Daily background check; notifies on release day and new-episode days |
| Up Next / countdown widgets | "Up next" row in the library + home-screen widget |
| Open in trusted sources | Chip linking to TMDB / IGDB / Open Library |
| Share to app (Magic Lookup) | Share a title or link to Play Next to search for it (simple text match, no AI) |

Not included: audiobooks, where-to-watch providers, Trakt sync, iCloud sync (data is stored on the phone).

## Data sources and keys

Like Sequel, the app ships with its API keys built in, so there's no setup screen. You need your own free keys:

1. **TMDB** (movies & series): create an account, then get a key at https://www.themoviedb.org/settings/api. Either the API key or the read-access token works.
2. **IGDB** (games): create an application at https://dev.twitch.tv/console/apps
   (redirect URL `http://localhost`, category *Application Integration*, client type *Confidential*).
   Copy the Client ID and generate a Client Secret.
3. **Open Library** (books): no key needed.

The app still runs without a key; that media type just shows a "not set up" message.

## Build it

### Option A: Android Studio
1. Open the `Shelf` folder in Android Studio (Ladybug or newer) and let it sync.
2. Copy `local.properties.example` into `local.properties` (keep the `sdk.dir` line Android Studio added) and fill in the keys.
3. Plug in your phone with USB debugging on and press **Run**, or use *Build → Build APK(s)*.

### Option B: GitHub builds the APK for you
1. Push this folder to a **private** GitHub repository.
2. In the repo: *Settings → Secrets and variables → Actions*, add `TMDB_API_KEY`, `IGDB_CLIENT_ID`, `IGDB_CLIENT_SECRET`.
3. Open the *Actions* tab → *Build APK* → *Run workflow*. Download `shelf-apk` from the finished run and install it on your phone (allow "install unknown apps").

Each CI run signs with a fresh debug key, so uninstall the old version before installing a new CI build (this wipes the library). For stable updates, build from Android Studio on one machine.

Keep keys out of public repos: `local.properties` is git-ignored. Because the keys are compiled in, don't share the APK publicly.

## Project layout

```
app/src/main/java/com/personal/shelf/
├── data/
│   ├── remote/        TMDB, IGDB (+ Twitch auth), Open Library clients
│   ├── local/         Room database: items, collections
│   ├── MediaRepository.kt    maps all sources to one model
│   └── LibraryRepository.kt  your saved items, statuses, ratings, collections
├── model/             shared models, upcoming/countdown logic
├── reminders/         daily WorkManager check + notifications
├── widget/            Glance "Up next" home-screen widget
└── ui/                Compose screens: library, discover, search, details, person, collections
```

Requirements: minSdk 26 (Android 8.0), targetSdk 35.
