# Shield IPTV

A personal Android TV app for the NVIDIA Shield that plays IPTV from Xtream Codes and M3U sources.

It pairs a Plex-style home screen (Live now banner, Continue watching, favourite and most-watched channels, trending movies and series) with a readable TV guide grid and tidy channel categories. No paywalled features: the playlist and guide refresh every time the app opens.

## Status

Phase 1: a basic Android TV app with tabs and placeholder home rows. The full plan is in [docs/PLAN.md](docs/PLAN.md), and build and install steps are in [docs/SETUP.md](docs/SETUP.md).

## Planned stack

- Kotlin, Jetpack Compose with Compose for TV
- Media3 ExoPlayer for playback
- Room (SQLite) for channels, guide, history and search
- OkHttp, Retrofit and kotlinx.serialization for the Xtream API
- WorkManager and coroutines for refresh
- TMDB (and later Trakt) for Trending and Popular rows

## Build phases

1. Set up the project and sideload to the Shield
2. Sources, live playback and category cleanup
3. Guide grid, refresh on launch and home rows
4. On-demand movies and series
5. TMDB and Trakt discovery rows
6. Polish: catch-up, multiple sources, custom groups, reminders

## Secrets

Provider logins and API keys are entered on the device and stored encrypted with Android Keystore. They never go in this repository. `local.properties` and any `secrets.properties` file are ignored by git.
