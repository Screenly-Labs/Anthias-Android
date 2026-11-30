# Anthias Android

A self-contained Android digital signage player. The app runs a full HTTP server on-device (port 8000) that serves a built-in React management UI and a REST API. Content is played fullscreen using the [Gapless](https://github.com/Screenly-Labs/gapless) library with seamless, black-frame-free transitions between video, image, and web assets.

> **Anthias API:** The app serves the same `/api/v2` and asset model as [Screenly/Anthias](https://github.com/Screenly/Anthias), so tools and scripts written for Anthias work against an Android screen too. [API.md](API.md) lists the differences. Being managed by an Anthias multi-screen controller (pairing over port 8443) is the next step and not in this build yet.

---

## Features

- **Gapless playback** — video (MP4, HLS, DASH, RTSP), images, and web pages transition without black frames
- **Smart scheduling** — per-asset date range, day-of-week, and time-of-day windows (including midnight-crossing)
- **Built-in management UI** — React frontend served directly from the app; accessible from any browser on the same network
- **Embedded HTTP server** — Ktor CIO on port 8000; no external server required
- **File upload** — upload media directly via the UI or API; codec support is validated against the device at upload time
- **Device settings** — screen rotation, shuffle, default durations, player name
- **Playback error tracking** — failed assets are automatically disabled and errors are stored for review
- **Real-time updates** — WebSocket pushes state changes to all connected clients instantly

---

## Requirements

| Requirement | Version |
|---|---|
| Android SDK (compile) | 37 |
| Android SDK (minimum) | 26 (Android 8.0) |
| JDK | 17 |
| Bun | latest |

---

## Building

The frontend is built automatically as part of the Android build. Bun must be installed and available at `~/.bun/bin/bun`.

```bash
# Debug APK
./gradlew assembleDebug

# Release APK (requires signing config — see Signing below)
./gradlew assembleRelease
```

The build pipeline:
1. Runs `bun install` and `bun run build` in `frontend/`
2. Copies `frontend/dist/` → `app/src/main/assets/www/`
3. Compiles and packages the Android app

### Gapless

The player uses [`io.screenly.labs:gapless`](https://github.com/Screenly-Labs/gapless). The build looks for it on Maven Central first, then on [GitHub Packages](https://github.com/Screenly-Labs/gapless/packages), which needs credentials even for public packages. CI uses the workflow's `GITHUB_TOKEN`. For a local build, put a GitHub username and a classic personal access token with the `read:packages` scope in `~/.gradle/gradle.properties`, never in the repo:

```properties
gpr.user=your-github-username
gpr.key=ghp_...
```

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

If no signing config is provided, the release build is unsigned.

### CI/CD

Pushing a tag matching `v[0-9]*` (e.g., `v2026.05.1`) triggers the GitHub Actions release workflow, which builds a signed APK and AAB and attaches them to the GitHub release.

---

## Versioning

This project uses [Calendar Versioning](https://calver.org): `YYYY.0M.SEQ`

- `SEQ` resets to `0` at the start of each month and increments per release
- `versionCode` is a separate monotonically increasing integer
- Current version: `2026.05.1`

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
| TypeScript 6 | Type safety |
| Tailwind CSS 4 | Styling |
| TanStack Query 5 | Server state / caching |
| Zustand 5 | Client state |
| React Router 7 | Routing |
| dnd-kit | Drag-and-drop playlist reordering |
| Vite 8 | Build tool |

---

## Static Analysis

CI runs these on every pull request, uploads their SARIF to GitHub code scanning, and fails on new findings:

| Check | Run locally | Existing findings |
|---|---|---|
| [OpenGrep](https://github.com/opengrep/opengrep) (community rules for Kotlin, Java, TypeScript/React, GitHub Actions, YAML, Dockerfile and secrets, plus [`.opengrep/rules`](.opengrep/rules)) | `scripts/opengrep.sh` | Only ERROR-severity findings fail the build. Suppress a false positive on its line, or the line before, with `nosemgrep: <rule-id> — <reason>` |
| [detekt](https://detekt.dev) with its ktlint formatting rules | `scripts/detekt.sh` (Java 17+; `--auto-correct` fixes formatting) | [`config/detekt/baseline.xml`](config/detekt/baseline.xml) |
| Android lint, warnings as errors | `./gradlew lint` | [`app/lint-baseline.xml`](app/lint-baseline.xml) |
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

## Rebooting remotely (device owner)

`POST /api/v2/reboot` uses Android's `DevicePolicyManager`, which only the device owner may call. On a dedicated signage device with no accounts set up, make Anthias the device owner once over adb:

```bash
adb shell dpm set-device-owner io.screenly.anthias.android/io.screenly.anthias.android.receiver.AnthiasDeviceAdminReceiver
```

Without it the endpoint answers `503` and everything else works as usual.

---

## Upgrading from 2026.05.x

The first start after upgrading moves the asset database to the Anthias v2 model (database version 2): durations become seconds, play days become 1 (Mon) to 7 (Sun), MIME types become Anthias's `image` / `video` / `webpage` (stream types are kept), and assets without dates get 1970-01-01 to 9999-12-31. The old `/api/v1` is gone; use `/api/v2`.

---

## API Reference

See [API.md](API.md) for the full REST and WebSocket API reference, including all request/response shapes and validation rules.

---

## License

See [LICENSE.md](LICENSE.md).
