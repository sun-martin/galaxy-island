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

Updates: install a newer APK over the old one; settings are kept (all builds are signed with the same key).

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

`app/galaxyisland.jks` is a sideload-only signing key (password `galaxyisland`) so every build installs as an update. Don't reuse it for Play Store publishing.
