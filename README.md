<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/anthias-logo-dark-mode.svg">
    <img src="docs/images/anthias-logo.svg" alt="Anthias" width="360">
  </picture>
</p>

# Anthias Android

A self-contained Android digital signage player. The app runs a full HTTP server on-device (port 8000) that serves a built-in React management UI and a REST API. Content is played fullscreen using the [Gapless](https://github.com/Screenly-Labs/gapless) library with seamless, black-frame-free transitions between video, image, and web assets.

> **Anthias API:** The app serves the same `/api/v2` and asset model as [Screenly/Anthias](https://github.com/Screenly/Anthias), so tools and scripts written for Anthias work against an Android screen too, and an Anthias [multi-screen controller](https://anthias.screenly.io/docs/multi-screen/) can manage it like any other screen. [API.md](API.md) lists the differences.

---

## Features

- **Gapless playback** — video (MP4, HLS, DASH, RTSP), images, and web pages transition without black frames, through [gapless](https://github.com/Screenly-Labs/gapless). Seamless video-to-video cuts need two hardware decoders at once; boxes that can't do that fall back to hard cuts, where the last frame holds while the next clip starts. Animated WebP needs Android 9 or newer (older versions show its first frame), and web pages are limited by the device's system WebView. See gapless's README for the details.
- **Smart scheduling** — per-asset date range, day-of-week, and time-of-day windows (including midnight-crossing)
- **Built-in management UI** — React frontend served directly from the app; accessible from any browser on the same network
- **Embedded HTTP server** — Ktor CIO on port 8000; no external server required
- **File upload** — upload media directly via the UI or API; codec support is validated against the device at upload time
- **Device settings** — screen rotation, shuffle, default durations, player name
- **Playback error tracking** — failed assets are automatically disabled and errors are stored for review
- **Real-time updates** — WebSocket pushes state changes to all connected clients instantly
- **Multi-screen management** — an Anthias controller can join, manage and remove the screen (see [below](#multi-screen-management-joining-an-anthias-controller))
- **Sign-in** — optional username and password for the web UI and API (see [Sign-in](#sign-in))
- **Touchscreens** — interactive web pages people can use, which hold the playlist while in use and start over when left, plus touch to start (see [Touchscreens](#touchscreens-and-interactive-pages))
- **Kiosk mode** — device owner, home app or "Display over other apps" keep the player on screen (see [Keeping the Player on Screen](#keeping-the-player-on-screen))
- **Crash reporting and usage statistics** — crashes and errors go to Sentry, and a daily usage ping is sent, unless usage statistics are turned off (see [Crash reporting](#crash-reporting))

---

## Requirements

| Requirement | Version |
|---|---|
| Android SDK (compile) | 37.2 (`android-37.2`) |
| Android SDK (minimum) | 26 (Android 8.0) |
| JDK | 17 |
| Bun | latest, at `~/.bun/bin/bun` |
| GitHub token with `read:packages` | for gapless, until it is on Maven Central (see [Gapless](#gapless)) |

---

## Keeping the Player on Screen

On a signage box, Anthias has to be what's on screen after a reboot and after someone presses Home. Android offers three ways to do that. Pick the strongest one the box allows:

| Setup | After reboot | On Home | How |
|---|---|---|---|
| **Device owner** (best) | Anthias | stays on Anthias (lock-task mode) | adb, on a box with no accounts, below |
| **Home app** | Anthias | Anthias | choose Anthias as the home app |
| **"Display over other apps"** | Anthias, about 10 s after its service starts | back to Anthias within 10 s | grant the permission |
| none of these | the box's own launcher | the box's launcher | — |

After a reboot, after an update, and when the screen is unlocked, Anthias starts the player itself under any of the three setups. Android lets the device owner, the home app and apps with "Display over other apps" start an activity from the background. The server starts after a reboot either way, so a controller shows the screen as Online even when the player isn't in front. `adb logcat -s BootReceiver` says which of the above applies.

### Device owner

As device owner, Anthias makes itself the persistent home app and runs in lock-task mode, so Home, Recents and other apps can't take over the screen. Android only allows this on a device with no accounts, typically right after a factory reset:

```bash
adb install anthias.apk
adb shell dpm set-device-owner io.screenly.labs.anthias/io.screenly.labs.anthias.receiver.AnthiasDeviceAdminReceiver
```

**Google TV:** the Google TV launcher (`com.google.android.tvlauncher`) stays the home app even for a device owner, and `cmd package set-home-activity` doesn't change that. The launcher comes up first after a reboot, and Anthias then starts the player in lock-task mode. When this happens, `adb logcat -s KioskMode` warns that Home still goes to the other launcher.

To give the box back to its own launcher, factory-reset it. (`adb shell dpm remove-active-admin` only works on builds marked `testOnly`.)

Device owner also lets the API reboot the box; see [Rebooting remotely](#rebooting-remotely-device-owner).

### Home app

Anthias declares itself a home app (`CATEGORY_HOME`). Press Home and pick Anthias with **Always**, or set it under *Settings → Apps → Default apps → Home app*. The wording varies by box, and some TV launchers hide the choice. Google TV's launcher can't be replaced this way. Use device owner there. Over adb:

```bash
adb shell cmd package set-home-activity io.screenly.labs.anthias/.MainActivity
```

### "Display over other apps"

When Anthias is neither device owner nor the home app, it opens the system's *Display over other apps* screen once, on first launch. With that permission granted, a background service brings the player back to the front within about 10 s whenever something else covers it. Some TV builds have no such screen, and on some boxes the grant is lost at reboot. Grant it over adb instead, and prefer one of the setups above:

```bash
adb shell appops set io.screenly.labs.anthias SYSTEM_ALERT_WINDOW allow
```

---

## Building

The frontend is built automatically as part of the Android build. Bun must be installed and available at `~/.bun/bin/bun`.

```bash
# Debug APK
./gradlew assembleDebug

# Release APK (unsigned unless signing is configured, see Signing below; no Sentry token needed)
./gradlew assembleRelease
```

The build pipeline:
1. Runs `bun install` and `bun run build` in `frontend/`
2. Copies `frontend/dist/` → `app/src/main/assets/www/`
3. Compiles and packages the Android app

### Gapless

The player uses [`io.screenly.labs:gapless`](https://github.com/Screenly-Labs/gapless). The build looks for it on Maven Central first, then on [GitHub Packages](https://github.com/Screenly-Labs/gapless/packages), which needs credentials even for public packages. **The current version is only on GitHub Packages, so a build needs these credentials.** CI uses the workflow's `GITHUB_TOKEN`. For a local build, put a GitHub username and a classic personal access token with the `read:packages` scope in `~/.gradle/gradle.properties`, never in the repo:

```properties
gpr.user=your-github-username
gpr.key=ghp_...
```

Without them, Gradle warns `No gpr.user/gpr.key ...` and leaves GitHub Packages out, and the build fails with `Could not find io.screenly.labs:gapless`.

To build against a version that isn't published anywhere yet, run `./gradlew :library:publishToMavenLocal` in a gapless checkout and pass an init script that adds `mavenLocal()`:

```kotlin
// ~/maven-local.gradle
settingsEvaluated { settings ->
    settings.dependencyResolutionManagement.repositories { mavenLocal { content { includeGroup("io.screenly.labs") } } }
}
```

```bash
./gradlew --init-script ~/maven-local.gradle assembleDebug
```

### Signing

For release builds, provide signing credentials via environment variables or `local.properties`:

| Env variable | `local.properties` key | Description |
|---|---|---|
| `SIGNING_STORE_FILE` | `signing.storeFile` | Path to the `.jks` keystore |
| `SIGNING_STORE_PASSWORD` | `signing.storePassword` | Keystore password |
| `SIGNING_KEY_ALIAS` | `signing.keyAlias` | Key alias |
| `SIGNING_KEY_PASSWORD` | `signing.keyPassword` | Key password |

If no signing config is provided, the release build is unsigned. The release workflow decodes the keystore from the `SIGNING_KEYSTORE_BASE64` secret and passes the other three as secrets.

### CI/CD

Every pull request and push to `master` runs the **CI** workflow, with four jobs:

- **Android tests, build and lint:** `./gradlew :app:testDebugUnitTest assembleDebug lint`
- **detekt** and **OpenGrep** (see [Static Analysis](#static-analysis))
- **Frontend lint, typecheck and build:** `bun install --frozen-lockfile`, `bun run lint`, `bun run typecheck`, `bun run build`

[Dependabot](.github/dependabot.yml) opens one grouped pull request per week for each of Gradle, bun (`frontend/`) and GitHub Actions. gapless is left out, because it is bumped with its own releases. AGP and Kotlin majors are left out too.

Releases are published from git tags:

1. Bump `versionName` and `versionCode` in `app/build.gradle.kts` in a PR.
2. Merge it.
3. Push a signed tag `v<versionName>` on `master` (e.g. `git tag -s v2026.11.0 -m v2026.11.0 && git push origin v2026.11.0`).
4. Let the **Release** workflow create the release; never create it by hand. It checks the tag against `versionName`, builds the signed APK and AAB, and creates the GitHub Release with generated notes and both files attached.

See [VERSIONING.md](VERSIONING.md#releasing) for details.

### Crash reporting

The app reports crashes, ANRs and errors to our self-hosted [Sentry](https://sentry.srly.io) (org `srly`, project `anthias-android`).

- **What is sent:** the stack trace and exception type, the app version and build type, the Android version and device model, and breadcrumbs of app lifecycle and connectivity changes. URLs, file paths, host names and IP addresses are removed from messages and breadcrumbs before an event leaves the device. No asset content, player name, request data or user details are sent. Each install has a random Sentry id, used to count affected devices.
- **Opting out:** turning off **Settings → Privacy → Send usage statistics and crash reports** (or `PATCH /api/v2/device_settings` with `{"analytics_opt_out": true}`) stops crash reporting and the daily usage ping straight away, and on every later start.
- **Readable release stack traces:** the [Sentry Gradle plugin](https://github.com/getsentry/sentry-android-gradle-plugin) uploads the R8 mapping and source context when `SENTRY_AUTH_TOKEN` is set. The release workflow reads it from the `SENTRY_AUTH_TOKEN` repository secret: an organization auth token from sentry.srly.io → Settings → Auth Tokens. Builds without the token, such as local builds and pull request CI, skip the upload, and a local `./gradlew assembleRelease` works without it.

---

## Versioning

This project uses [Calendar Versioning](https://calver.org): `YYYY.0M.SEQ`

- `SEQ` resets to `0` at the start of each month and increments per release
- `versionCode` is a separate monotonically increasing integer
- Current version: see the [latest release](https://github.com/Screenly-Labs/Anthias-Android/releases/latest)

See [VERSIONING.md](VERSIONING.md) for full details.

---

## Frontend Development

The frontend is a React + TypeScript + Tailwind CSS app. During development it proxies API calls to a running device.

```bash
cd frontend

# Install dependencies
bun install

# Set the device IP in .env.development
echo "VITE_API_HOST=<device-ip>:8000" > .env.development

# Start dev server (hot-reload)
bun run dev
```

The production build is bundled by Gradle automatically — you do not need to run `bun run build` manually.

**Frontend stack:**

| Library | Purpose |
|---|---|
| React 19 | UI framework |
| TypeScript 7 | Type safety (`tsc`); typescript-eslint uses the TypeScript 6 API, see below |
| Tailwind CSS 4 | Styling |
| TanStack Query 5 | Server state / caching |
| Zustand 5 | Client state |
| React Router 7 | Routing |
| dnd-kit | Drag-and-drop playlist reordering |
| Vite 8 | Build tool |

TypeScript 7 ships no compiler API yet, and typescript-eslint needs one. So `package.json` runs the two side by side, as the TypeScript 7.0 release notes describe: `@typescript/native` is TypeScript 7 and provides `tsc`, and `typescript` is an alias for `@typescript/typescript6`, which typescript-eslint loads. Once typescript-eslint supports TypeScript 7, the alias can go.

---

## Static Analysis

CI runs these on every pull request and fails on new findings. Each job keeps its reports as workflow artifacts and uploads its SARIF to GitHub code scanning. Code scanning has to be turned on for the repository (Settings → Code security); until it is, the upload step only warns.

| Check | Run locally | Existing findings |
|---|---|---|
| [OpenGrep](https://github.com/opengrep/opengrep) (community rules for Kotlin, Java, TypeScript/React, GitHub Actions, YAML, Dockerfile and secrets, plus [`.opengrep/rules`](.opengrep/rules)) | `scripts/opengrep.sh` | Only ERROR-severity findings fail the build. Suppress a false positive on its line, or the line before, with `nosemgrep: <rule-id> — <reason>` |
| [detekt](https://detekt.dev) with its ktlint formatting rules | `scripts/detekt.sh` (Java 17+; `--auto-correct` fixes formatting) | [`config/detekt/baseline.xml`](config/detekt/baseline.xml) |
| Android lint, warnings as errors | `./gradlew lint` | None: suppress in place with `@SuppressLint` / `tools:ignore` and a reason |
| ESLint and `tsc --noEmit` | `bun run lint`, `bun run typecheck` in `frontend/` | — |

Both scripts download pinned, checksummed releases into `~/.cache`.

---

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│                      Android App                            │
│                                                             │
│  ┌──────────────────┐      ┌───────────────────────────┐    │
│  │  PlayerScreen    │      │  Ktor HTTP Server :8000   │    │
│  │  (fullscreen)    │      │                           │    │
│  │                  │      │  /api/v2/*  ← REST API    │    │
│  │  GaplessPlayer   │◄─────│  /ws        ← WebSocket   │    │
│  │  (gapless lib)   │  DB  │  /*         ← React UI    │    │
│  └──────────────────┘      └───────────────────────────┘    │
│           │                            │                    │
│           └────────────────────────────┘                    │
│                     Room DB (SQLite)                        │
│              assets · settings · playback errors            │
└─────────────────────────────────────────────────────────────┘
```

- **Player** — gapless plays what it is told; the app owns the schedule. `PlaybackScheduler` picks each next asset with `Playlist` (Anthias's order, shuffle and day/time rules), stages it while the current one plays, and cuts when the slot runs out or a video ends. `PlaybackControl` lets the API skip. Assets that fail to play after the library's retries are disabled and logged; ones that fail to load are skipped.
- **Server** — runs as an Android foreground service (`ServerService`). If port 8000 is already in use, the UI shows a countdown and retries.
- **Frontend** — served from `app/src/main/assets/www/`. All routes fall through to `index.html` for SPA navigation.

---

## Touchscreens and interactive pages

The same touch support as Anthias: a web page asset can be marked **interactive**, and people can then use it on a touchscreen like a kiosk. Everything else ignores input.

- **Nobody touching it:** the page plays like any other and leaves when its duration is up.
- **Someone using it:** the playlist waits on the page for as long as they keep using it, even past its duration. Its auto-refresh waits too.
- **They walk away:** once nobody has touched it for its idle time (60 s by default), the web session is thrown away (cookies, cache and Web Storage) and the page loads afresh. If its duration is already up, the playlist moves on.
- **Touch to start:** with one interactive page marked **Start here on touch**, a touch on any other asset jumps to that page. The touch only wakes the screen; it doesn't press anything. Afterwards the playlist carries on after the asset that was interrupted. A touch home page that is disabled or outside its schedule never overrides the playlist.
- **Skips** from the API or a controller still move on at once, resetting a page that was in use.
- **Staying on the page:** an interactive page can only open its own site (same scheme, host and port; where its own address redirects to counts too) and its **Allowed sites**. There's no long-press menu, file picker, download or pinch-zoom.
- **Input:** touches and key presses only reach an interactive page. System keys (volume, Back, Home) work as before. As on Anthias, a mouse isn't passed on.

Set it in the asset's **Edit** dialog (web pages: **Interactive (touch)**, **Reset after idle**, **Allowed sites**, **Start here on touch**), or with the `interactive`, `idle_timeout_s`, `allowed_sites` and `touch_home` fields of `/api/v2/assets` (see [API.md](API.md)). A controller publishes them to a managed screen with the rest of the asset.

**Different from Anthias:** Android's WebView has a single cookie jar and Web Storage for the whole app, so an idle reset clears them for every web page on the screen, not only the interactive one. Pages that need a sign-in lose it at each reset.

**Usage statistics:** unless they are turned off, the daily ping adds whether a touchscreen is attached, how many interactive pages are enabled and whether a touch home page is set. On days with touch activity it also sends the number of visits, their total length and how many lasted under 10 s, 10–60 s, 1–5 min and longer, plus touch-to-start jumps and touches that were ignored. Only counts: no addresses, positions or anything typed. Nothing is counted while usage statistics are off.

**USB touch panels set up as a touchpad.** Many TV boxes run a USB touch panel as a touchpad (pointer mode): a tap only moves a hidden cursor, and no page gets a touch. `/api/v2/info` shows this. Under `android`, `touchscreen` is `false` and `touch_panels_in_pointer_mode` names the panel. `adb shell dumpsys input` shows `Touch Input Mapper (mode - POINTER)` for it.

The fix is a system input device configuration (IDC) file for the panel. The app can't write it, even as device owner: it needs root (an `userdebug` build) or the box's firmware. Name the file after the panel's USB vendor and product ids from `adb shell getevent -lp` or `dumpsys input` (for example `Vendor_222a_Product_0001.idc`), then reboot:

```bash
adb root
adb shell 'mkdir -p /data/system/devices/idc && printf "touch.deviceType = touchScreen\ntouch.orientationAware = 1\ndevice.internal = 0\n" > /data/system/devices/idc/Vendor_222a_Product_0001.idc'
adb reboot
```

Afterwards `dumpsys input` shows `mode - DIRECT` and `/api/v2/info` shows `"touchscreen": true`.

The player gets the touches natively, before the page does. So a drag the page pans (which a page sees as `pointercancel`, with no `pointerup`) still counts as use for the idle timer. Pages that need drags should set `touch-action: none` on the element.

`adb logcat -s TouchGate PlaybackScheduler` shows the gate, blocked links, holds and resets. To try it without a touchscreen, `adb shell input tap 960 540` and `adb shell input swipe 960 800 960 300` send touches.

---

## Multi-screen management (joining an Anthias controller)

An Android screen can join an Anthias controller and be managed from its **Screens** page like a Raspberry Pi: the controller publishes its playlist to it, shows its status and health, and can skip, reboot or remove it.

1. On the controller, copy the join information (`anthias-join:…`) from **Screens**.
2. On the screen, open the web UI → **Settings → Multi-screen management**, paste it and click **Join controller**. Under **Advanced** you can give the screen's address if the controller can't reach it at the address it connects from.
3. The screen shows a check code. Approve the screen on the controller once the codes match.

From then on the controller manages the screen on **port 8443**, which must be reachable from the controller. Google Cast holds 8443 on many TV boxes (`com.google.android.apps.mediashell`). Then the screen takes the next free port up to 8452 when it joins, tells the controller, and keeps that port. The *Multi-screen management* page shows the port in use, and `adb logcat -s M2MServer` logs `EADDRINUSE` for each port that was taken. The screen's own web UI is replaced by a "Managed by …" page with a **Leave management** button.

**Leave management** also withdraws a request that is still pending. If the join is still waiting on the controller, Leave, or the controller removing the screen, cancels that request and closes its connection at once. The screen renews its client certificate with the controller before it expires, over the status connection.

It is the same protocol as Anthias's own screens, built on Android's own security features:

- **Device identity**: an ECDSA P-256 key generated in the **Android Keystore** (hardware-backed where available), which never leaves the device, with a self-signed certificate. It serves port 8443, signs the request for the controller-issued client certificate, and authenticates the screen to the controller.
- **Port 8443**: the platform's TLS (`SSLServerSocket`). Before approval the controller's bearer token is the gate; after approval only a client certificate issued by the controller's CA, not on its revocation list and for the controller's pinned key, gets through.
- **Status connection**: a WebSocket to the controller with the screen's client certificate and the controller pinned by fingerprint, carrying heartbeats, health, certificate renewals and revocation lists.

Not supported on Android: display on/off (no HDMI-CEC for apps); under-voltage and SD-card health are reported as unsupported. Reboot needs device-owner setup (below).

Joining needs **sign-in** turned on (below), as on Anthias: otherwise anyone on the network could join the screen to a controller or make it leave.

---

## Sign-in

**Settings → Authentication → Require sign-in** protects the web UI and the API on port 8000 with a username and password, like Anthias's basic authentication. Browsers sign in once and get a session cookie (HttpOnly, SameSite=Strict, 14 days, cleared when the app restarts); API clients send HTTP Basic credentials, e.g. `curl -u operator:… http://<device>:8000/api/v2/assets`. Changing or turning off sign-in needs the current password. Five wrong passwords in a row lock sign-in for a minute.

The password is stored as a PBKDF2-SHA256 hash in Django's format (260,000 iterations), in the app's private storage. The same fields as Anthias's device settings drive it (`auth_backend`, `username`, `password`, `password_2`, `current_password`), so scripts that set up Anthias work here too.

Forgotten the password? Turn sign-in off over adb (only the adb shell may send this; it needs `android.permission.DUMP`):

```bash
adb shell am broadcast -a io.screenly.labs.anthias.RESET_AUTH -n io.screenly.labs.anthias/.receiver.ResetAuthReceiver
```

Port 8443 is not affected: there the controller's token and certificate are the credentials.

---

## Rebooting remotely (device owner)

`POST /api/v2/reboot` uses Android's `DevicePolicyManager`, which only the device owner may call. On a dedicated signage device with no accounts set up, make Anthias the device owner once over adb (this also keeps the player on screen; see [Device owner](#device-owner)):

```bash
adb shell dpm set-device-owner io.screenly.labs.anthias/io.screenly.labs.anthias.receiver.AnthiasDeviceAdminReceiver
```

Without it the endpoint answers `503` and everything else works as usual.

---

## Upgrading from 2026.05.x

The app ID changed from `io.screenly.anthias.android` to `io.screenly.labs.anthias`, so Android treats this as a different app: it installs next to the old one instead of upgrading it, and starts with empty storage. Uninstall the old app first (this deletes its assets and settings), then install the new one:

```bash
adb uninstall io.screenly.anthias.android
adb install anthias.apk
```

If you'd rather keep a 2026.05.x screen's assets, export them through its API before uninstalling and add them again afterwards.

The API changed too: the old `/api/v1` is gone, so use `/api/v2`, which follows Anthias's data model (durations in seconds, play days 1 (Mon) to 7 (Sun), and `image` / `video` / `webpage` types).

---

## API Reference

See [API.md](API.md) for the full REST and WebSocket API reference, including all request/response shapes and validation rules.

---

## Credits

Anthias Android was started by [514sid](https://github.com/514sid), who also wrote [gapless](https://github.com/Screenly-Labs/gapless), the playback library it is built on.

---

## License

See [LICENSE.md](LICENSE.md).
