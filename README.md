# CallShed

A call recorder for Android 8 and newer. No root, no ads. Recordings stay on the phone.

- Records phone calls, and calls in WhatsApp, Messenger, Instagram, Telegram, Signal, imo and Viber (Android 10 and newer)
- Search, favourites, notes, sharing and automatic clean-up
- Volume boost and speed control for playback
- App lock and a list of numbers that are never recorded
- Recordings survive a crash or an empty battery
- English and Bangla, light and dark

## Install

1. Download `CallShed.apk` from [Releases](../../releases) and open it.
2. Open CallShed and follow the three setup steps.
3. If the service switch is grey, open the app's info screen, tap ⋮ and choose **Allow restricted settings**.

## Sound quality

Android does not let apps read call audio directly, so CallShed records through the microphone. **Turn on the speaker** to hear both people clearly. With earphones the other person is almost missing.

For clear sound without the speaker, install [Shizuku](https://shizuku.rikka.app) (Android 12 and newer) and turn it on in CallShed's settings. It is optional, and CallShed goes back to the microphone when Shizuku is not running.

Phones differ. **Settings → Test my phone** finds the best audio source during a call.

## Please tell people

Tell the other person that you are recording. In many places the law requires it.

## Code

| Folder | Purpose |
| --- | --- |
| `call` | Notices calls and works out which app they belong to |
| `record` | Reads audio, picks the source and writes AAC files |
| `capture` | Reads the call audio as the shell user (for Clear sound) |
| `adb` | Clear sound: in-app pairing and connection to the phone's own Wireless debugging |
| `data` | Recordings, settings and contacts |
| `account` | Sign-in, and the signed license that allows recording |
| `ui` | Screens |

Build with `./gradlew assembleRelease`. Every push is built by GitHub Actions, and a tag such as `v1.0.0` publishes a release.

## Privacy

Recordings never leave the phone. The app uses the internet for three things: the account that unlocks recording, a check for app updates, and the optional Clear sound mode, which connects to the phone's **own** Wireless debugging. The full policy is at [callshed.pages.dev/privacy](https://callshed.pages.dev/privacy).

## Server

The website in `site` and the account server in `functions` and `server` are published by Cloudflare Pages. It needs a D1 database bound as `DB`, and the variables `ADMIN_EMAIL`, `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET`. The admin panel is at `/admin`. Run the tests with `npm test`.

## Thanks

[libadb-android](https://github.com/MuntashirAkon/libadb-android) for the in-app ADB client, and [Myna](https://github.com/joroizin/myna-call-recorder) and [scrcpy](https://github.com/Genymobile/scrcpy) for showing how Android's call audio can be captured.
