<p align="center">
  <img src="docs/logo.svg" width="160" alt="ReelGuard logo">
</p>

<h1 align="center">REELGUARD</h1>
<p align="center"><b>Take your time back.</b><br>
An Android app that blocks the infinite-scroll feeds on Instagram and YouTube, and tells you the truth every time you try.</p>

---

## What it does

| | Instagram | YouTube |
|---|---|---|
| Home feed | **Blocked** → sends you to your chats | open |
| Reels tab / Shorts | **Blocked** → sends you to your chats | **Blocked** → sends you Home |
| Chats, search, profiles | open | open |
| Explore | open (switch to block it) | n/a |
| Reel opened from a chat | plays, **swiping to the next is blocked** | n/a |

Every block shows a full-screen **time-check popup**: a quote about time and productivity, one blunt truth, and your block count for the day. It stays until you tap it (taps are ignored for the first 2 seconds so you actually read it).

- **Progress chart:** blocks per day with a 7-day average and a week-over-week trend, so you can see whether you reach for the feed less over time.
- **Friction to turn it off:** disabling a switch takes a 15-second wait plus typing a random phrase.
- **Self-healing:** a watchdog re-enables the accessibility service where Android allows it, and notifies you if the service is switched off.
- **In-app updates:** *Check for updates* pulls the latest signed APK from this repo's Releases.

## Install

1. Download the latest `ReelGuard-x.y.z.apk` from [Releases](../../releases/latest) and open it on your phone (allow "install from this source" when asked).
2. Open ReelGuard → **Open accessibility settings** → *Installed apps* → **ReelGuard** → turn it on.
3. Tap **Keep it alive (battery)** and set it to *Unrestricted*, so Android doesn't kill it.

Optional, so it can never be switched off by Android: connect the phone by USB once and run
`adb shell pm grant com.reelguard.app android.permission.WRITE_SECURE_SETTINGS`.

## Privacy

ReelGuard has **no accounts, no analytics, no ads and no server**. It only reads screen structure from Instagram and YouTube *on your device* to know which screen is open, and stores your block counts locally. The one network request it makes is to GitHub, to check for a newer release when you tap *Check for updates*. See [PRIVACY.md](PRIVACY.md).

> Not affiliated with, endorsed by or sponsored by Instagram, Meta, YouTube or Google.

## How it works

ReelGuard is an Android [AccessibilityService](https://developer.android.com/guide/topics/ui/accessibility/service) limited to `com.instagram.android` and `com.google.android.youtube`. It inspects the visible UI tree (selected bottom tab, full-screen reel/Shorts player views, scroll events) and acts with global Back or by tapping the Messages / Home tab.

Because it relies on the apps' current layouts (not an official API), a layout change in Instagram or YouTube can break detection. If it misbehaves: *Advanced → Dump screen on next change*, open the misbehaving screen, then attach the dump to an issue. That is enough to fix it.

## Build

Requires JDK 17+ and the Android SDK (Android Studio brings both).

```
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
```

Forks build and run with the default Android debug key. Maintainers can place a fixed key at `signing/reelguard.keystore` (git-ignored) so every release updates the previous install; `release.ps1 -Version x.y.z -Notes "..."` builds, tags and publishes a GitHub Release.

## Credits

Typeface: [Chakra Petch](https://github.com/m4rc1e/Chakra-Petch) (SIL Open Font License 1.1, see `licenses/`). Quotes are attributed to their authors; the rest is original.

## License

[MIT](LICENSE)
