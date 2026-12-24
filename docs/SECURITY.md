# Security

What the app does to keep your logins and settings private, and what was checked in the phase 8 review (December 2026).

## Your logins and keys on the TV

- Playlist logins, the TMDB key and Google sign-in tokens are encrypted with keys held in the Android Keystore. They never go in this repository.
- M3U stream, catch-up and guide addresses often contain the provider's username and password, so they're encrypted in the app's database too, with a random key that's wrapped by the Keystore.
- Nothing is backed up to the cloud or copied to a new device (`allowBackup` off, and data extraction rules that exclude everything).
- Nothing is logged: the app has no log calls, the player's own logging is off outside debug builds, and release builds strip any `android.util.Log` calls.
- Errors on screen never show stream addresses or logins.

## Network

- Google, TMDB and TVmaze are reached over HTTPS only, and only the system's certificate authorities are trusted.
- Many IPTV providers only offer plain http, so it stays allowed for them, but the add-playlist forms warn when an address uses it.

## Sync

- Settings only ever go to each person's own cloud account (their Google Drive's hidden app folder). The app's maker runs no server, and nothing passes through one.
- Everything is encrypted on the TV before upload (AES-256-GCM, key from the sync passphrase via Argon2id), and the file is tied to the Google account.
- The app asks Google for `openid`, `email` and `drive.appdata` only. Signing out revokes the TV's access and deletes its key and tokens.

## The repository

- Every push runs a secret scan (gitleaks, with extra rules for Xtream logins and stream addresses) over every commit and branch. The build only runs once it passes.
- The full history was checked by hand too, on 23 Dec 2026: no keys, logins or tokens.
- The Google sign-in client and the release signing key come from `secrets.properties` (ignored by git) or GitHub secrets.
- Dependabot checks the libraries and GitHub Actions weekly.

## Release builds

- Shrunk and obfuscated with R8, not debuggable, and signed with a key kept off GitHub. Without the key, release builds are made unsigned.
- To sign, keep the keystore file off GitHub and set `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` in `secrets.properties`.
- Share only signed release builds. Debug builds can be inspected on the device.

## If the app is made public

- Each person signs in with their own Google account, brings their own playlists and their own free TMDB key, and keeps their settings in their own Drive.
- The Google sign-in client details are built into the app. Google treats a TV client's secret as not confidential, so that's expected, but the client should be in its own Google Cloud project used for nothing else.
- TMDB's free key is for non-commercial use, with TMDB credited in the app, which Settings already does.

## Updates

The app looks for updates in this repository's GitHub releases once a day, and when you press
Check for updates in Settings. It talks only to api.github.com and github.com and sends nothing
about you. A newer APK is downloaded only when you press Download. Before it's offered to Android,
the app checks that its SHA-256 matches the release's version.json, that it's this app with a
higher version number, and that it's signed with the same key as the installed app. Android's
own installer then asks you to confirm; the app can't install anything by itself.
