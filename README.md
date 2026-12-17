# ClipSticker

**English** · [Italiano](README.it.md)

Android app that records just one area of the screen and exports it as an MP4 video or as an animated WhatsApp sticker.

## Download

[**Download the latest version (APK)**](https://github.com/BedinManfredi/ClipSticker/releases/latest/download/ClipSticker.apk)

Android will ask you to allow installs from your browser. The "Display over other apps" permission is blocked for apps installed outside the Play Store: go to Settings → Apps → ClipSticker → top-right menu → **Allow restricted settings**, then turn it on.

## How to use

1. Grant "Display over other apps" and add the **ClipSticker** tile to Quick Settings.
2. Tap **ClipSticker** in Quick Settings, accept the screen capture prompt and move the frame over what you want to capture.
3. Tap the dot to record and the square to stop (also from the notification or the tile).
4. In the preview: **Save video** (Movies/ClipSticker) or **Create sticker**, picking a section of up to 10 s.
5. Once you have 3 stickers, the pack can be added to WhatsApp.

Requires Android 10 or later. The interface is currently in Italian; English is planned.

## Development

Every push to `main` builds the APK with GitHub Actions and publishes a Release.
Locally: open the folder in Android Studio or run `./gradlew assembleDebug`.

Project rules and documentation (in Italian): [`AGENTS.md`](AGENTS.md) and [`docs/`](docs/).
