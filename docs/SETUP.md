# Setup

## Build

Every push builds a debug APK on GitHub Actions (see the Build workflow). The APK is attached to each run as `shield-iptv-debug`.

Locally: open the project in Android Studio and press Run, or run `./gradlew assembleDebug`.

## Install a test build on the Shield

1. On the Shield, open Settings > Device Preferences > About and select Build seven times to turn on Developer options.
2. In Settings > Device Preferences > Developer options, turn on Network debugging and note the IP address it shows.
3. On your computer, run `adb connect <shield-ip>:5555` and accept the prompt on the TV.
4. Run `adb install -r shield-iptv-debug.apk`, or press Run in Android Studio with the Shield selected.

The app appears on the Android TV home screen as Shield IPTV.

## Without the Shield

Android Studio's emulator can run an Android TV device: Device Manager > Create device > TV > 1080p, then press Run.

## Google sign-in and sync (phase 7)

Sign-in is optional. Without these steps the app builds and works fully, and Settings > Account says sign-in isn't set up. All of this is free.

1. Go to https://console.cloud.google.com and create a project, for example "Shield IPTV".
2. In APIs & Services > Library, find **Google Drive API** and turn it on.
3. Open **Google Auth Platform** (the OAuth consent screen) and press Get started. Give the app a name and your email, pick **External**, and finish.
4. Under **Data access**, add these three scopes: `openid`, `.../auth/userinfo.email` and `.../auth/drive.appdata`. All three are non-sensitive, so Google doesn't need to review the app.
5. Under **Audience**, press **Publish app**. While an app is in Testing, Google ends its sign-ins after seven days.
6. Under **Clients**, create a client of type **TVs and Limited Input devices**. Copy its client ID and client secret.
7. Add both to GitHub, never to the code: in the repository, Settings > Secrets and variables > Actions > New repository secret, named `GOOGLE_OAUTH_CLIENT_ID` and `GOOGLE_OAUTH_CLIENT_SECRET`. The next build picks them up.
8. To build on your own computer, put the same two lines in a `secrets.properties` file next to `settings.gradle.kts`. Git ignores that file.

```
GOOGLE_OAUTH_CLIENT_ID=your-client-id.apps.googleusercontent.com
GOOGLE_OAUTH_CLIENT_SECRET=your-client-secret
```

### How it works

- The TV shows a code and a QR code. You approve it at google.com/device on your phone, and the TV signs itself in.
- The app asks Google for your email address and its own hidden folder in your Drive, and nothing else.
- Your settings are encrypted on the TV with AES-256-GCM before upload. The key comes from your sync passphrase, stretched with Argon2id (64 MiB, three passes), and is kept in the Android Keystore. The passphrase isn't stored anywhere.
- The file in Drive is tied to your Google account, so it can't be opened under another account.
- The last five saved copies are kept, and Settings > Account can restore an older one.
- When two TVs change the same setting, the newer change wins. Watch history is combined.
- Signing out revokes the TV's access with Google and deletes its key and tokens. You can also remove your playlists from that TV.
- Your brother signs in with his own Google account and has his own passphrase and settings. Nobody else's sign-in is used.

## Test on a Fire TV Stick

The app runs on Fire TV devices with Fire OS 7 or 8 (Android 9 or 11). It doesn't use Google Play Services, so everything works there, including Google sign-in once it's set up.

1. On the Fire TV Stick, open Settings > My Fire TV > About and select the device name seven times to turn on Developer options.
2. In Settings > My Fire TV > Developer options, turn on Install unknown apps for Downloader (install the free Downloader app from the Amazon Appstore first).
3. Get the APK from the repository's Releases page (test builds are pre-releases named test-...). The repository is private, so either sign in to GitHub in Downloader's browser and open the release, or download the APK on your phone and send it to the Fire TV Stick with an app such as Send Files to TV.
4. Open the APK and press Install. The app appears under Your Apps as Shield IPTV.

To make a new test build, create a pre-release whose tag starts with `test-` on the Releases page (or push such a tag). The build attaches the debug APK to it.
