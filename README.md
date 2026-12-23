# Shield IPTV

A personal Android TV app for the NVIDIA Shield that plays IPTV from Xtream Codes and M3U sources.

It pairs a Plex-style home screen (Live now banner, Continue watching, favourite and most-watched channels, trending movies and series) with a readable TV guide grid and tidy channel categories. No paywalled features: the playlist and guide refresh every time the app opens.

## Status

Phases 1 to 6 are built: live TV with a guide, movies and series, search, catch-up and reminders. Phase 7 adds optional Google sign-in with encrypted settings sync, and phase 8 is the security review. The full plan is in [docs/PLAN.md](docs/PLAN.md), and build and install steps are in [docs/SETUP.md](docs/SETUP.md).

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
7. Google sign-in and encrypted settings sync between TVs
8. Security review

## Secrets

Provider logins and API keys are entered on the device and stored encrypted with Android Keystore. They never go in this repository. `local.properties` and any `secrets.properties` file are ignored by git. The Google sign-in client details come from `secrets.properties` or GitHub secrets, never from the code. See [docs/SECURITY.md](docs/SECURITY.md) for the full list of protections.
