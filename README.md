# Badgeek

**English** · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md)

*Badge + geek. Read it in Chinese and it sounds like 吧唧客, a badge fan.*

Put your own photos, GIFs and short videos on an **E-Badge** Bluetooth display badge.
Badgeek works offline, needs no account, and has nothing to do with the badge maker's cloud.

<p>
  <img src="docs/images/home.png" width="240" alt="Home screen with a connected badge">
  <img src="docs/images/editor.png" width="240" alt="Editor with a round screen guide">
  <img src="docs/images/dark-zh-tw.png" width="240" alt="Dark theme in Traditional Chinese">
</p>

## Features

- **Photos, camera, GIFs and videos.** Drag and pinch to frame the picture on the 360 × 360 screen. Animations preview exactly as the badge will play them.
- **Trim and speed for GIFs and videos.** A filmstrip with a selection frame, as in Google Photos: drag the ends to trim, the middle to move, and the strip to scroll through long videos. Play the part at 0.5× to 2×, within the badge's 9-second limit.
- **Several photos at once.** Pick up to 20, adjust and reorder them, and send them one after another, or as a **slideshow** (2 to 9 photos, 1 to 5 s each).
- **Scrolling text.** Type a message and pick the style (left, up, blink or still), font (five built in, or add your own .ttf / .otf), any colours, size and speed (1 to 10 s per pass).
- **Filters and stickers.** Seven colour filters and emoji stickers you can move, pinch to resize and twist to rotate.
- **Rotate** pictures in quarter turns.
- **In control while sending.** See the size and time before you send; stop a send at any time, and the badge keeps what it showed.
- **Recent.** Everything you send stays there to send again, select several to share or remove, and export or import them as a backup file.
- **Several badges.** Badgeek remembers each badge you connect and lets you name it; the names stay in the app, since the badges themselves have none to show.
- **Made to feel at home.** Light and dark themes, nine theme colours, any colour by hex code, or your wallpaper colours, four app icons. English, Traditional Chinese and Simplified Chinese.
- **Phones, tablets and foldables.** The layout adapts to the screen and to large text.
- **Demo mode.** Try everything without hardware.
- **Diagnostics.** A readable English log you can share when something goes wrong.

## Install

1. On your Android phone (Android 13 or later), open the [latest release](https://github.com/SeanChangX/Badgeek/releases/latest).
2. Download `badgeek_<version>_android_universal.apk` and open it. If Android asks, allow installing apps from your browser.
3. Open Badgeek, turn on your badge, and tap **Connect badge**.

The release also has `SHA256SUMS` to check the download against (`sha256sum -c SHA256SUMS`).

## Build from source

Requirements: JDK 21 and the Android SDK (platform 37.2).

```bash
./gradlew :protocol:test :app:testDebugUnitTest   # tests
./gradlew :app:assembleRelease                    # app/build/outputs/apk/release/
```

**Release builds** read signing details from a git-ignored `keystore.properties` in the repo
root, or from `BADGEEK_KEYSTORE`, `BADGEEK_KEYSTORE_PASSWORD`, `BADGEEK_KEY_ALIAS` and
`BADGEEK_KEY_PASSWORD`. Without them, a release build is signed with the debug key.

```properties
storeFile=../signing/badgeek-release.jks
storePassword=…
keyAlias=badgeek
keyPassword=…
```

Pushing a `v*` tag runs the release workflow, which needs the same values as repository secrets
(the keystore as `BADGEEK_KEYSTORE_BASE64`).

### Project layout

| Path | What it is |
|---|---|
| `protocol/` | Pure Kotlin: packet framing, messages, `.bin` containers and a simulated badge. No Android dependency, ready for Kotlin Multiplatform. |
| `app/` | Android app: Jetpack Compose UI, Bluetooth LE link, media pipeline. |
| `docs/protocol.md` | The badge protocol, with evidence and open questions. |

## Status

The protocol comes from analysing the vendor app, corrected with the hardware-verified
[community spec by stu43005](https://github.com/stu43005/e-badge-web-uploader). Badgeek has been
tested with a real badge on a Samsung Galaxy S25+ (Android 17): photos, animations, slideshows,
scrolling text, cancelling a send and several badges. If something fails, open
**Settings → Diagnostics**, share the log, and [open an issue](https://github.com/SeanChangX/Badgeek/issues).

## Disclaimer

Badgeek is an independent project. It is not affiliated with or endorsed by the badge maker.
Product names belong to their owners.

## License

[MIT](LICENSE)
