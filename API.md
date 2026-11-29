# API Reference

Base URL: `http://<device-ip>:8000/api/v1`

All request and response bodies are JSON (`Content-Type: application/json`). Errors use the shape:

```json
{ "error": "Human-readable message", "detail": "Optional extra context" }
```

---

## Validation rules

Rules that apply across multiple endpoints are described here once and referenced below.

### Asset ID (`{assetId}`)

- Pattern: `^[a-zA-Z0-9_-]{1,64}$`
- Any endpoint with `{assetId}` in the path returns `400` if this is not satisfied.

### URI scheme

Allowed schemes depend on the `mimetype` of the asset:

| Mimetype | Allowed URI schemes |
|---|---|
| `video/*`, `image/*`, web (fallback) | `http`, `https`, `file://`, bare `/` path |
| `application/x-mpegURL`, `application/vnd.apple.mpegurl`, `application/dash+xml`, `application/vnd.ms-sstr+xml` | `http`, `https` |
| `application/x-rtsp` | `http`, `https`, `rtsp`, `rtsps` |

A `null` or blank URI always passes. Any URI scheme not listed above for the given `mimetype` returns `400`.

### Date ordering

If both `start_date` and `end_date` are present, `start_date` must not be after `end_date`. Violation returns `400`.

### Local file existence

When `uri` is a local path (starts with `/` or `file://`), the file must exist on the device at the time of the request. Missing files return `400`. This applies to `POST /assets` and `PUT /assets/{assetId}`.

### File name (`X-File-Name` header)

- Pattern: `^[^\\/\x00]{1,256}$`  (no path separators, no null bytes, max 256 chars)
- Returns `400` if present but invalid.

---

## Assets

### `GET /assets`

Returns all assets ordered by `play_order`.

**Response** `200` — `Asset[]`

---

### `POST /assets`

Creates a new asset appended to the end of the playlist.

**Request body**

| Field | Type | Default | Description |
|---|---|---|---|
| `name` | `string \| null` | `null` | Display name |
| `uri` | `string \| null` | `null` | Media URL or local path — see [URI scheme](#uri-scheme) |
| `mimetype` | `string \| null` | `null` | MIME type; determines the renderer — see [MIME types](#mime-types) |
| `start_date` | `string \| null` | `null` | ISO 8601. Asset will not play before this time |
| `end_date` | `string \| null` | `null` | ISO 8601. Asset will not play after this time |
| `duration` | `number \| null` | `null` | Display duration in **ms** (user override). `null` = use `default_duration` |
| `default_duration` | `number` | `10000` | Auto-detected duration in **ms** (set from video length on upload) |
| `is_enabled` | `boolean` | `true` | Whether the asset participates in playback |
| `play_order` | `number` | `0` | Playlist position (overridden to max+1 on create) |
| `nocache` | `boolean` | `false` | Hint to the renderer to bypass caching |
| `play_days` | `number[] \| null` | `null` | Days of week: `0`=Mon … `6`=Sun. `null` / absent = every day |
| `play_time_from` | `string \| null` | `null` | Daily window start: `"HH:mm"` or `"HH:mm:ss"` |
| `play_time_to` | `string \| null` | `null` | Daily window end. Supports midnight-crossing (e.g., `"22:00"` → `"06:00"`) |
| `refresh_interval_s` | `number \| null` | `null` | Web assets only — reload interval in **seconds** |
| `width` | `number \| null` | `null` | Intrinsic width in px (used for aspect ratio before first video frame) |
| `height` | `number \| null` | `null` | Intrinsic height in px |

**Validation**
- [URI scheme](#uri-scheme) — `uri` must use an allowed scheme for the given `mimetype`
- [Local file existence](#local-file-existence) — if `uri` is a local path, the file must exist on device
- [Date ordering](#date-ordering) — `start_date` must not be after `end_date`

**Response** `201` — `Asset`

**Errors** — `400` with `error` description

---

### `GET /assets/{assetId}`

**Validation** — [Asset ID](#asset-id-assetid)

**Response** `200` — `Asset` | `404`

---

### `PUT /assets/{assetId}`

Full replacement. Accepts the same body as `POST /assets`.

**Validation**
- [Asset ID](#asset-id-assetid)
- [URI scheme](#uri-scheme)
- [Local file existence](#local-file-existence) — if `uri` is a local path, the file must exist on device
- [Date ordering](#date-ordering)

**Response** `200` — `Asset` | `404`

**Errors** — `400` with `error` description

---

### `PATCH /assets/{assetId}`

Partial update. Omitted fields retain their current value. The URI scheme is validated against the **merged** MIME type (`req.mimetype ?? existing.mimetype`).

**Request body** — any subset of the `POST /assets` fields

**Validation**
- [Asset ID](#asset-id-assetid)
- [URI scheme](#uri-scheme) — only checked when `uri` is present in the request body; uses `req.mimetype ?? existing.mimetype` as the effective MIME type
- [Date ordering](#date-ordering) — evaluated against merged start/end values

**Response** `200` — `Asset` | `404`

**Errors** — `400` with `error` description

---

### `DELETE /assets/{assetId}`

Deletes the asset, its cached thumbnail, and all associated playback errors.

**Validation** — [Asset ID](#asset-id-assetid)

**Response** `204` | `404`

---

### `GET /assets/{assetId}/content`

Serves the raw file for local assets. Redirects for remote URIs.

**Validation** — [Asset ID](#asset-id-assetid)

**Response**
- `200` — file content (with correct `Content-Type`)
- `302` — redirect to the remote URI
- `403` — local path escapes the app's files directory (path traversal guard)
- `404` — asset not found or file missing on disk
- `400` — asset has no URI

---

### `GET /assets/{assetId}/thumbnail`

Returns a JPEG thumbnail. Generated synchronously on demand if not already cached.

**Validation** — [Asset ID](#asset-id-assetid)

**Response** `200` image/jpeg | `404` asset not found | `500` thumbnail generation failed

---

### `POST /assets/order`

Reorders the entire playlist in one operation.

**Request body**

```json
{ "ids": ["<assetId>", "<assetId>", "..."] }
```

Each asset in the list is assigned `play_order = index`.

**Validation** — none beyond JSON parsing (unknown IDs are silently skipped)

**Response** `204`

---

### `GET /assets/errors`

Returns all logged playback errors across all assets.

**Response** `200` — `PlaybackError[]`

```json
[
  {
    "id": 1,
    "assetId": "abc123def456",
    "assetName": "My Video",
    "errorMessage": "Decoder init failed",
    "timestamp": "2026-05-15T12:00:00Z"
  }
]
```

---

### `POST /assets/file`

Uploads a raw media file. Returns metadata to be passed into `POST /assets` when creating the asset record.

**Request headers**

| Header | Required | Description |
|---|---|---|
| `Content-Type` | Yes | The file's MIME type (e.g., `video/mp4`, `image/jpeg`) |
| `X-File-Name` | No | Original filename — used to derive extension and final stored name |

**Request body** — raw file bytes

**Validation**
- [File name](#file-name-x-file-name-header) — `X-File-Name` if present
- Video codec is probed via `MediaExtractor` and checked against `MediaCodecList`. Unsupported codec → `400`.
- If neither video metadata nor image dimensions can be extracted → `400`.

**Response** `201` — `FileUploadResponse`

```json
{
  "uri": "/data/user/0/io.screenly.anthias.android/files/assets/550e8400.mp4",
  "ext": "mp4",
  "mimetype": "video/mp4",
  "width": 1920,
  "height": 1080,
  "duration": 30000,
  "default_duration": 30000
}
```

| Field | Description |
|---|---|
| `uri` | Absolute path to the stored file. Pass this as `uri` when calling `POST /assets`. |
| `ext` | Derived file extension |
| `mimetype` | Detected MIME type (from extension, or actual video codec MIME for videos) |
| `width` / `height` | Pixel dimensions (`null` for formats without intrinsic size) |
| `duration` | Intrinsic video duration in **ms** (`null` for images) |
| `default_duration` | Effective playback default: video duration, or `device.default_duration × 1000` for images |

**Errors**
- `400` — invalid `X-File-Name`
- `400` — video codec not supported by this device (`detail` lists supported codecs)
- `400` — file is not a recognised video or image (`detail` lists supported codecs)
- `500` — disk write failed

---

## Device Settings

### `GET /device/settings`

**Response** `200`

```json
{
  "player_name": "Anthias",
  "default_duration": 10,
  "default_streaming_duration": 300,
  "shuffle_playlist": false,
  "screen_rotation": 0,
  "stay_on_top_interval": 10
}
```

| Field | Type | Description |
|---|---|---|
| `player_name` | `string` | Display name for this device |
| `default_duration` | `int` | Default display time in **seconds** for assets without a `duration` override |
| `default_streaming_duration` | `int` | Default display time in **seconds** for streaming assets |
| `shuffle_playlist` | `boolean` | Randomise playlist order each cycle |
| `screen_rotation` | `int` | Content rotation applied to the player: `0`, `90`, `180`, or `270` |
| `stay_on_top_interval` | `int` | How often (seconds) the app re-asserts itself to the foreground |

---

### `PATCH /device/settings`

Partial update. Omitted fields retain their current value.

**Request body** — any subset of the settings fields above

**Validation**
- `screen_rotation` must be one of `0`, `90`, `180`, `270` if present

**Response** `200` — updated settings | `400`

---

## Device Info

### `GET /device/info`

Returns hardware and runtime diagnostics. Read-only.

**Response** `200`

```json
{
  "device_uptime_s": 3600,
  "app_uptime_s": 120,
  "device_manufacturer": "Google",
  "device_model": "Pixel 6",
  "android_version": "14",
  "android_sdk": 34,
  "hardware": "slider",
  "board": "slider",
  "soc_manufacturer": "Google",
  "soc_model": "Tensor G2",
  "gpu_vendor": "Imagination Technologies",
  "gpu_renderer": "PowerVR Rogue GE8300",
  "ram_usage": 1234567890,
  "ram_total": 8589934592,
  "storage_free": 10737418240,
  "storage_total": 128849018880,
  "can_draw_overlays": true,
  "screen_width": 1080,
  "screen_height": 2340,
  "physical_width": 1080,
  "physical_height": 2340,
  "density_dpi": 420,
  "is_foreground": true,
  "is_main_activity_on_top": true
}
```

`gpu_vendor` is read from the `ro.hardware.egl` system property (driver family name, e.g. `"mali"`, `"adreno"`). `gpu_renderer` is the `GL_RENDERER` string queried via a headless EGL context (e.g. `"Mali-G76 MC4"`, `"Adreno (TM) 650"`); `null` if the query fails. All memory and storage values are in bytes. `can_draw_overlays` reflects the Android `SYSTEM_ALERT_WINDOW` permission, required for the stay-on-top service.

---

## App Control

### `POST /app/restart`

Restarts the app process. The server will be temporarily unavailable while restarting.

**Response** `202`

---

### `POST /app/bring-to-front`

Re-asserts the player `Activity` to the top of the window stack immediately, without waiting for the `stay_on_top_interval`.

**Response** `204`

---

### `GET /app/update-check`

Returns the result of the last GitHub release check.

**Response** `200`

```json
{
  "current_version": "2026.05.6",
  "latest_version": "2026.05.7",
  "last_checked_ms": 1747296000000,
  "update_available": true
}
```

| Field | Type | Description |
|---|---|---|
| `current_version` | `string` | The version currently installed on the device |
| `latest_version` | `string \| null` | Most recent GitHub release tag (stripped of `v` prefix); `null` if no successful check has occurred yet |
| `last_checked_ms` | `number \| null` | Unix epoch ms of the last successful check; `null` if never checked |
| `update_available` | `boolean` | `true` when `latest_version` is set and differs from `current_version` |

The app polls GitHub Releases once every 24 hours. On failure it retries up to 5 times with exponential backoff (starting at 1 min, doubling each attempt, capped at 1 hour), then waits another 24 hours. `latest_version` and `last_checked_ms` are only updated on a successful response from GitHub.

---

## Schema

### `GET /openapi.json`

Returns the full OpenAPI 3.0 spec for all `/api/v1` endpoints as JSON.

```
GET http://<device-ip>:8000/api/v1/openapi.json
```

The spec includes all paths, operations, parameters, request bodies, and response schemas. You can paste the URL directly into any OpenAPI-compatible tool (Swagger UI, Postman, Insomnia, Scalar, etc.) to get an interactive client.

---

## WebSocket

<!-- nosemgrep: javascript.lang.security.detect-insecure-websocket — the device serves plain HTTP on the LAN, so ws:// is its only WebSocket scheme -->
`ws://<device-ip>:8000/ws`

Connect to receive real-time push notifications when playlist or playback state changes. Multiple simultaneous connections are supported.

**Keepalive:** Send the text frame `"ping"` — the server replies with `"pong"`. The server also sends its own ping every 30 s; clients that do not respond within 60 s are dropped.

### Server → client frames

All frames are JSON text:

```json
{ "type": "<event>", "asset_id": "<id>" }
```

| `type` | `asset_id` | Trigger |
|---|---|---|
| `asset_update` | asset ID or `"*"` | Asset created, updated (PUT/PATCH), or deleted. `"*"` for bulk operations (reorder, multi-delete). |
| `asset_disabled` | asset ID | Asset `is_enabled` set to `false` via PUT or PATCH. |
| `now_playing` | asset ID | Player started playing this asset. |
| `preloading` | asset ID | Player began buffering this asset (~5 s before the current one ends). |
| `asset_error` | asset ID | A playback error occurred; the asset has been automatically disabled. Retrieve details from `GET /assets/errors`. |

---

## MIME Types

The `mimetype` field on an asset determines which renderer is used and which URI schemes are accepted.

| MIME type | Renderer | Notes |
|---|---|---|
| `video/mp4`, `video/webm`, `video/quicktime`, `video/x-matroska`, etc. | ExoPlayer | Device codec support is validated at file upload time |
| `image/jpeg`, `image/png`, `image/webp`, `image/gif`, `image/heic`, `image/avif` | Coil 3 | `FilterQuality.High`, crossfade enabled |
| `application/x-mpegURL`, `application/vnd.apple.mpegurl` | ExoPlayer HLS | HTTP/HTTPS only |
| `application/dash+xml`, `application/vnd.ms-sstr+xml` | ExoPlayer DASH / SmoothStreaming | HTTP/HTTPS only |
| `application/x-rtsp` | ExoPlayer RTSP | Allows `rtsp://` and `rtsps://` in addition to HTTP/HTTPS |
| Any other type | Android WebView | JS and DOM storage enabled, autoplay allowed |

---

## Asset object

Full shape returned by all asset endpoints:

```json
{
  "asset_id": "abc123def456abc1",
  "name": "Promo Video",
  "uri": "https://example.com/promo.mp4",
  "mimetype": "video/mp4",
  "start_date": "2026-06-01T00:00:00Z",
  "end_date": "2026-12-31T23:59:59Z",
  "duration": 30000,
  "default_duration": 30000,
  "is_enabled": true,
  "is_active": true,
  "play_order": 0,
  "nocache": false,
  "play_days": [0, 1, 2, 3, 4],
  "play_time_from": "09:00",
  "play_time_to": "17:00",
  "refresh_interval_s": null,
  "width": 1920,
  "height": 1080
}
```

| Field | Type | Description |
|---|---|---|
| `asset_id` | `string` | Hex UUID (no dashes), assigned on creation |
| `is_enabled` | `boolean` | `false` after a playback error or manual disable |
| `is_active` | `boolean` | Currently an alias for `is_enabled` |
| `duration` | `number \| null` | User-set override in ms; `null` = use `default_duration` |
| `default_duration` | `number` | Auto-detected value in ms (video length, or settings default for images) |
| `play_days` | `number[] \| null` | `0`=Monday … `6`=Sunday; `null` = every day |
| `play_time_from` / `play_time_to` | `string \| null` | `"HH:mm"` or `"HH:mm:ss"`; `null` = no restriction; midnight-crossing supported |
| `refresh_interval_s` | `number \| null` | Web assets only — auto-reload in seconds; `null` = no reload |
| `start_date` / `end_date` | `string \| null` | ISO 8601; `null` = no date restriction |
