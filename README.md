# Universe Island

A Dynamic Island–style live-activity bar for Samsung Galaxy phones (S23 / S24 / S25 / S26 and other Android 11+ devices with a punch-hole camera). Kotlin + Jetpack Compose, real Android APIs only.

## Install

1. Open the latest release on GitHub (**Releases → UniverseIsland-v1.0.x.apk**) on your phone and download the APK.
2. Open it. If asked, allow your browser / My Files to **Install unknown apps**.
3. Open **Universe Island** and tap **Open setup**:
   - **Notification access** → turn on *Universe Island*. (Required.)
   - **Accessibility host (recommended)** → Settings → Accessibility → Installed apps → *Universe Island overlay* → on.
     This is what lets the island sit *above* the status bar so it can be tapped.
   - *or* **Display over other apps** if you don't want the accessibility host.
   - If a switch is greyed out: *App info → ⋮ → Allow restricted settings* (Android 13+ rule for APKs), then try again.
4. **Battery optimisation** screen → set the app to *Unrestricted* and add it to *Never auto sleeping apps*.

Updates: install a newer APK over the old one, or tap Update in the app; settings are kept. Coming from a build before 13 December 2026? Install the new APK, then uninstall the old copy (the app offers to).

## What it shows

| Activity | Source (public API) |
|---|---|
| Music: art, title, artist, progress, seek, play/pause/next/prev, visualizer | `MediaSessionManager` + `MediaController` (Spotify, Samsung Music, YouTube Music, any media app) |
| Notifications (WhatsApp, Instagram, Messenger, Telegram…) with actions | `NotificationListenerService`, MessagingStyle, respects DND, importance and private/secret visibility |
| Calls: caller, avatar, live duration, answer/decline/hang-up | `CallStyle` / `CATEGORY_CALL` notifications and their own actions |
| Timer & stopwatch (built in) + running clock-app timers | Own `TimerController` + `AlarmManager`; chronometer notifications |
| Charging animation, %, temperature, time to full, fully charged, low battery | `ACTION_BATTERY_CHANGED`, `BatteryManager.computeChargeTimeRemaining()` |
| Google Maps / Waze navigation | Ongoing navigation notifications |
| Screen recording, downloads, app installs | Ongoing / progress notifications |
| Scroll Pilot (optional): hands-free scrolling in Reels/TikTok/Shorts by voice, flick or wave; auto-scroll with voice speed control and a time limit | Accessibility gestures, `SpeechRecognizer`, motion sensors |
| Headphones & Bluetooth audio, Wi-Fi, volume | `AudioDeviceCallback`, `ConnectivityManager.NetworkCallback`, volume broadcast |

Gestures: tap = open app · long-press / swipe down = expand · swipe left/right = switch activity · swipe up = dismiss · tap outside = collapse.

## Android limits (and the alternative used)

- **Clipboard feedback** — background apps can't read the clipboard since Android 10. Not implemented; Android 13+ shows its own copy toast.
- **Mute / speaker in calls** — only the default dialer can do this. The island shows the call app's own notification actions.
- **Inline reply** — needs a focusable keyboard window over other apps; "Reply" opens the conversation instead.
- **Always On Display** — third-party apps can't draw on AOD.
- **Backdrop blur** — overlays can't blur other apps; shadows/glow are used instead.

## Build

CI builds a signed release on every push to `main` (`.github/workflows/build.yml`) and publishes it as a GitHub release.
Locally: open the folder in Android Studio (Ladybug or newer) and press Run, or with JDK 17 + Android SDK 35 run `./gradlew :app:assembleRelease`; the APK lands in `app/build/outputs/apk/release/`.

### Signing

Release builds are signed with a private key that is **not** in this repository.

- **CI:** add two repository secrets (Settings → Secrets and variables → Actions): `SIGNING_KEYSTORE_BASE64` (the `.jks` file, base64-encoded) and `SIGNING_PASSWORD`. Without them, CI still compiles the app but doesn't publish a release.
- **Locally:** create `keystore.properties` in the project root (it's git-ignored) with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it, release builds use your debug key, which can't update a copy installed from GitHub Releases.

Builds before 13 December 2026 used a key that was published in this repo. Releases since 1.0.38 are signed with the new key plus a v3 key-rotation proof from the old key, so they update existing installs, and Android refuses later updates signed only with the old key. (1.0.37 was published under a separate app ID, `com.universeisland`; newer builds offer to uninstall it.) Because of the rotation, releases are signed offline with `apksigner --lineage`; CI pushes the unsigned APK to the `unsigned-build` branch, and pushing the signed APK to `signed-release` publishes it.

## Universe Student

The Student mode as its own app (`student/` module, app ID `com.universestudent`). It doesn't need notification access, accessibility or overlay permissions.

- **Today**: the lesson now or next, today's timetable, homework and tests, learning streak.
- **Calendar**: homework and tests by day, tests ringed in red, quick add for any day.
- **Learn**: summaries, lessons, notes, flip-card quizzes and study plans from photos or notes (Gemini Nano on the phone when available, offline fallback otherwise).
- **Focus**: a study timer that keeps running with the app closed (countdown notification, alarm at the end) and a 7-day chart.
- **Marks**: weighted averages, goals per subject and the mark you need next time.
- Timetable and homework read from photos or screenshots, lesson and homework reminders, backup/restore to a file, 19 languages.

Moving from Universe Island: on the School screen tap **Save school data**, then in Universe Student open **Settings → Restore a backup**.

Build: `./gradlew :student:assembleRelease`. CI (`.github/workflows/student.yml`) builds it on pushes that touch `student/`, attaches a debug APK to the run, and publishes `student-v1.0.N` releases the same way as Universe Island (signed with the secrets if present, otherwise via the `student-unsigned-build` → `student-signed-release` branches). Student releases are never marked *latest*, so Universe Island's update link keeps working.

## Privacy

See [the privacy policy](https://sun-martin.github.io/galaxy-island/privacy.html) (`docs/privacy.html`).
