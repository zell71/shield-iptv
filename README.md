# Shield IPTV

An IPTV player for Android TV, built for the NVIDIA Shield and also running on Google TV boxes and Fire TV. You add your own Xtream or M3U playlists; the app includes no channels or content.

![Home screen](https://raw.githubusercontent.com/zell71/shield-iptv/screenshots/main/1-home.png)

## Features

- **Home:** a Live now panel from your favourite channels, plus Continue watching, Recently watched and Most watched rows you can reorder.
- **TV guide:** show details and a live preview at the top, and tabs for country, favourites, categories and your own groups.
- **Tidy categories:** the HD, RAW, HEVC and 4K copies of a channel merged into one, with a list to switch between them.
- **Catch-up:** go back in the guide and replay shows on channels your provider keeps, as far back as it keeps them.
- **Movies and series:** Continue watching, Recently added, and Top 10, Popular and Coming soon rows from TMDB, matched to your playlist.
- **Search** across channels, movies and series, and **reminders** for shows that haven't started.
- **Sign-in and sync (optional):** sign in with Google using a code on the TV, and your settings follow you to other TVs, encrypted before they leave the device.
- **Free:** no paid features and no ads, and the playlist and guide refresh in the background.

| Guide | Movies | Series |
| --- | --- | --- |
| ![Guide](https://raw.githubusercontent.com/zell71/shield-iptv/screenshots/main/2-guide.png) | ![Movies](https://raw.githubusercontent.com/zell71/shield-iptv/screenshots/main/16-movies-top-10.png) | ![Series](https://raw.githubusercontent.com/zell71/shield-iptv/screenshots/main/12-series-detail.png) |

Screenshots use made-up sample data.

## Install

There's no app store listing yet. Test builds are on the [Releases](https://github.com/zell71/shield-iptv/releases) page, and the steps to sideload them on a Shield or a Fire TV Stick are in [docs/SETUP.md](docs/SETUP.md).

Pictures for movies and series come from your provider first, then from TMDB with your own free API key (Settings > Pictures), then TVmaze.

## Build

Every push builds the app on GitHub Actions. To build it yourself, open the project in Android Studio, or run:

```
./gradlew assembleDebug
```

Google sign-in is optional and needs your own Google Cloud client. The steps are in [docs/SETUP.md](docs/SETUP.md).

## Built with

Kotlin, Jetpack Compose for TV, Media3 ExoPlayer, Room, OkHttp, WorkManager and Coil. The design notes are in [docs/PLAN.md](docs/PLAN.md).

## Privacy and security

Logins and keys are encrypted on the TV with the Android Keystore. Your login goes only to your own provider. If the provider's address uses plain http, it travels there unencrypted, and the app warns you when you add it. Sync stays off unless you sign in, and it only uses your own Google Drive, encrypted before it leaves the TV. The details are in [docs/SECURITY.md](docs/SECURITY.md). Provider logins, API keys and signing keys never go in this repository.

This product uses the TMDB API but is not endorsed or certified by TMDB. TV show data from TVmaze, licensed CC BY-SA.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## Licence

MIT. See [LICENSE](LICENSE).
