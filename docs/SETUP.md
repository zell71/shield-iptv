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
