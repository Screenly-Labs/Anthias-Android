# API Reference

Anthias Android serves **Anthias's `/api/v2`**, the API of [Screenly/Anthias](https://github.com/Screenly/Anthias), so the Anthias web UI's API clients, scripts written against Anthias, and (once pairing lands) an Anthias multi-screen controller can manage an Android screen the same way as a Raspberry Pi.

Base URL: `http://<device-ip>:8000/api/v2`

Bodies are JSON. Errors use Anthias's shapes:

```json
{ "name": ["This field is required."] }          // a field (400), one entry per field
{ "error": "Duration must be zero for video assets." }   // asset creation (400)
{ "detail": "No Asset matches the given query." } // not found and the like
```

`scripts/v2_contract_test.py` replays the calls an Anthias controller makes when it publishes, plus the edge cases below, against a running device.

---

## Differences from Anthias

| | |
|---|---|
| `POST /display/{on,off}` | `503` (no HDMI-CEC), as on Anthias without a CEC adapter. |
| `POST /reboot` | Works when the app is the device owner (see README), `503` otherwise. |
| `youtube_asset` | Refused. A remote video URL is played directly rather than downloaded. |
| Asset reachability check | `skip_asset_check` is stored, but URLs aren't checked on create; `is_reachable` is always `true`. |
| `custom_headers` | Sent with the request for a web page (and each refresh), as Anthias does; not with its scripts and images. |
| Device settings | Only `player_name`, `default_duration`, `default_streaming_duration`, `shuffle_playlist` and `screen_rotation` have an effect. The rest report fixed values and are ignored on PATCH. `stay_on_top_interval`, `analytics_opt_out` and the player settings are Android's own. |
| `GET /info` | `under_voltage` and `storage` report `supported: false`; `loadavg` is `null` where Android hides it. The Android details are under `android`. |
| Authentication | Optional, as on Anthias: with sign-in on, port 8000 needs a session cookie (`/api/v2/auth/login`) or HTTP Basic. Port 8443 (management) needs the controller's token, and its client certificate once approved. API tokens aren't available. |
| Not available | `backup`, `recover`, `shutdown`, `integrations/*`, `network/*`, `system/logs`, `viewer/*`, `assets/{id}/recheck`. |

Android extras, not in Anthias: `GET /assets/errors`, `GET /assets/{id}/thumbnail`, `GET /assets/{id}/media`, `/app/*`.

---

## Assets

### The asset object

```json
{
  "asset_id": "793406aa1fd34b85aa82614004c0e63a",
  "name": "Lobby loop",
  "uri": "/storage/emulated/0/Android/data/io.screenly.labs.anthias/files/assets/793406aa1fd34b85aa82614004c0e63a.mp4",
  "start_date": "2026-01-01T00:00:00Z",
  "end_date": "9999-12-31T23:59:59Z",
  "duration": 30,
  "mimetype": "video",
  "is_enabled": true,
  "nocache": false,
  "play_order": 0,
  "skip_asset_check": false,
  "skip_ssl_verify": false,
  "is_active": true,
  "is_processing": false,
  "play_days": [1, 2, 3, 4, 5, 6, 7],
  "play_time_from": null,
  "play_time_to": null,
  "is_reachable": true,
  "last_reachability_check": null,
  "metadata": { "width": 1920, "height": 1080 },
  "refresh_interval_s": 0,
  "custom_headers": {},
  "interactive": false,
  "idle_timeout_s": 60,
  "allowed_sites": [],
  "touch_home": false
}
```

| Field | Notes |
|---|---|
| `duration` | Seconds, 0 to one year. For a video, measured by the device and read-only. |
| `mimetype` | `image`, `video`, `webpage` or `streaming`. An explicit stream type is also accepted: `application/x-mpegURL`, `application/dash+xml`, `application/vnd.ms-sstr+xml`, `application/x-rtsp`. For `streaming` (and remote `video`) the protocol comes from the URL: `rtsp://`, `.m3u8`, `.mpd`, `/Manifest`. |
| `start_date`, `end_date` | Required. The asset plays strictly between them. The web UI uses 1970-01-01 and 9999-12-31 for "no start" / "no end". |
| `play_days` | ISO weekdays, 1 (Mon) to 7 (Sun); at least one. |
| `play_time_from`, `play_time_to` | Local `HH:MM:SS`, both or neither. When `from` is later than `to` the window runs overnight and belongs to the day it starts. |
| `is_active` | Enabled, inside the dates, and inside the day/time window, now. |
| `metadata` | Read-only. `width`/`height` measured on upload, plus `refresh_interval_s` and `headers`. |
| `refresh_interval_s` | Reload a web page every N seconds (0 = never), at most 86400. |
| `custom_headers` | Up to 20 request headers for a web page. |
| `interactive` | A web page people can use on a touchscreen (stored in `metadata`). See [Touchscreens](README.md#touchscreens-and-interactive-pages). |
| `idle_timeout_s` | Seconds without a touch before an interactive page starts over: 5 to 3600, default 60. |
| `allowed_sites` | Other sites an interactive page may open: hosts (`booking.example.com`), `*.example.com`, or origins (`https://pay.example.com:8443`). Up to 50; an invalid entry is a **400**. |
| `touch_home` | Touch to start: a touch on any other asset jumps here. Only an interactive web page can have it (otherwise **400**); setting it on one asset takes it off the one that had it, and an asset that stops being interactive loses it. |

### `GET /assets`

All assets, in `play_order`.

### `POST /assets`

Required: `name`, `uri`, `start_date`, `end_date`, `duration`, `mimetype`, `is_enabled`. Optional: `ext`, `nocache`, `play_order` (default: last), `skip_asset_check`, `skip_ssl_verify`, `is_processing`, `play_days`, `play_time_from`, `play_time_to`, `refresh_interval_s`, `custom_headers`, `interactive`, `idle_timeout_s`, `allowed_sites`, `touch_home`.

- `uri` is an `http`, `https`, `rtsp` or `rtsps` URL, or the `uri` from `POST /file_asset` (then pass its `ext` too; the file is renamed to `<asset_id><ext>`).
- A video needs `duration: 0`; the device measures it, or answers `400 {"error": "Could not determine duration of video ..."}`.
- `&amp;` in `name` and `uri` is turned into `&`; a name already in use gets a suffix (`Lobby-1`).

**Response** `201` with the asset.

### `GET /assets/{asset_id}`

**Response** `200` with the asset, or `404`.

### `PUT /assets/{asset_id}` and `PATCH /assets/{asset_id}`

Fields: `name`, `start_date`, `end_date`, `duration`, `is_enabled`, `nocache`, `play_order`, `skip_asset_check`, `skip_ssl_verify`, `is_processing`, `play_days`, `play_time_from`, `play_time_to`, `refresh_interval_s`, `custom_headers`, `interactive`, `idle_timeout_s`, `allowed_sites`, `touch_home`. PUT requires `name`, `start_date`, `end_date`, `duration` and `is_enabled`; PATCH takes any of them. `uri` and `mimetype` can't change: add a new asset instead. A video's `duration` is ignored. `custom_headers: {}` clears the headers.

**Response** `200` with the asset.

### `DELETE /assets/{asset_id}`

Deletes the asset and its uploaded file. **Response** `204`, or `404`.

### `POST /assets/order`

```json
{ "ids": "793406aa1fd34b85aa82614004c0e63a,1c5cfa719d1f4a9abae16c983a18903b" }
```

One comma-separated string. Assets left out keep their `play_order`. **Response** `204`.

### `GET /assets/control/{command}`

`next`, `previous`, or `asset&{asset_id}` to show that asset now. **Response** `200 "Asset switched"`; `404` for an asset that isn't in the playlist or isn't active now, `400` for another command, `503` when the player isn't running.

### `POST /file_asset`

Multipart, the file in the `file_upload` field. Its extension must be an image or video type.

Large files can go in pieces: send `Content-Range: bytes <start>-<end>/<total>` with each piece and, from the second piece on, `X-Upload-Id` with the `upload_id` of the first reply. When the last piece is in, the device checks it can decode the file (the video codec against its decoders, the image with its image decoder) and refuses it otherwise.

**Response** `200`

```json
{ "uri": "/storage/.../assets/9f1c....tmp", "ext": ".mp4", "upload_id": "9f1c..." }
```

`400` for a wrong type, a bad range or an undecodable file; `507` when the device is out of space. Pass `uri` and `ext` to `POST /assets`.

### `GET /assets/{asset_id}/content`

`{"type": "url", "url": "..."}` for a URL asset; `{"type": "file", "filename", "mimetype", "content"}` with the file base64-encoded in `content` for an uploaded one.

### `GET /assets/{asset_id}/media` (Android)

The uploaded file itself, with `Range` support, for previews; a URL asset redirects to its URL.

### `GET /assets/{asset_id}/thumbnail` (Android)

A 320 px JPEG thumbnail of an image or video asset, made on first request.

### `GET /assets/errors` (Android)

Assets that failed to play and were disabled.

```json
[{ "id": 1, "assetId": "...", "assetName": "Cam", "errorMessage": "Source error", "timestamp": "2026-11-29T10:34:05Z" }]
```

---

## Device

### `GET /device_settings`

Anthias's settings object, plus Android's own `stay_on_top_interval`, `analytics_opt_out` (`true` stops the daily usage-statistics ping and crash reporting) and the player settings below:

```json
{
  "player_name": "Lobby",
  "audio_output": "hdmi",
  "default_duration": 10,
  "default_streaming_duration": 300,
  "date_format": "mm/dd/yyyy",
  "timezone": "",
  "auth_backend": "",
  "show_splash": false,
  "default_assets": false,
  "shuffle_playlist": false,
  "skip_deactivated_asset": true,
  "use_24_hour_clock": false,
  "debug_logging": false,
  "prefer_dark_mode": false,
  "verify_ssl": true,
  "screen_rotation": 0,
  "username": "",
  "display_power_schedule_enabled": false,
  "display_power_on_time": "08:00",
  "display_power_off_time": "22:00",
  "display_power_days": "0,1,2,3,4,5,6",
  "stay_on_top_interval": 10,
  "analytics_opt_out": false,
  "video_surface_view": false,
  "video_surface_control_layers": false,
  "video_reuse_decoder": false,
  "video_play_beyond_decoder_capabilities": false,
  "video_decoder_fallback": false,
  "video_stall_timeout_ms": 15000,
  "video_target_buffer_bytes": 33554432,
  "video_min_buffer_ms": 1000,
  "video_max_buffer_ms": 3000,
  "video_buffer_for_playback_ms": 500,
  "video_buffer_for_playback_after_rebuffer_ms": 1000,
  "max_video_decoders": null,
  "max_large_video_decoders": 1,
  "web_user_agent": "",
  "web_allow_third_party_cookies": false,
  "web_mixed_content_mode": "never_allow",
  "web_kill_hung_renderer": true,
  "web_chrome_debugging": false,
  "ready_timeout_ms": 10000
}
```

The player settings are [gapless](https://github.com/Screenly-Labs/gapless)'s, which the right value of depends on the device; the defaults are gapless's own. `video_*` are `GaplessVideoConfig`'s, `max_video_decoders` and `max_large_video_decoders` `GaplessDecoders`'s (`null` is no limit), `web_*` `GaplessWebConfig`'s (an empty `web_user_agent` keeps the WebView's own; `web_mixed_content_mode` is `never_allow`, `compatibility` or `always_allow`), and `ready_timeout_ms` `GaplessController`'s. The decoder limits, `video_stall_timeout_ms`, `video_reuse_decoder` and `video_play_beyond_decoder_capabilities` apply from the next clip; any other change restarts what is on screen.

### `PATCH /device_settings`

Any of the fields above. `screen_rotation` is 0, 90, 180 or 270; `stay_on_top_interval` 1 to 3600 seconds. Player settings are refused (`400`, naming the field) where gapless would refuse them: `video_stall_timeout_ms` 0 or 1000 to 600000; `video_target_buffer_bytes` 0 or 1 MB to 512 MB; buffer durations 0 to 600000, with `video_min_buffer_ms` at least both `video_buffer_for_playback*_ms` and `video_max_buffer_ms` at least `video_min_buffer_ms`; decoder limits 1 to 16 or `null`; `web_user_agent` printable ASCII, at most 512 characters; `ready_timeout_ms` 1 to 600000. **Response** `200 {"message": "Settings were successfully saved."}`.

### `GET /info`

Anthias's system information, from Android's system services, with the Android details under `android`:

```json
{
  "viewlog": "Not yet implemented",
  "loadavg": null,
  "free_space": "5.3\u00a0GB",
  "display_power": "on",
  "anthias_version": "2026.05.7@android",
  "device_model": "Amazon AFTKA",
  "uptime": { "days": 0, "hours": 5.42 },
  "memory": { "total": 1890, "used": 1100, "free": 790, "shared": 0, "buff": 0, "cache": 0, "available": 790, "low_ram": false },
  "under_voltage": { "supported": false, "active": false, "seen_since_boot": false, "first_seen": null, "last_seen": null, "count": 0 },
  "storage": { "supported": false, "status": "unknown" },
  "up_to_date": true,
  "ip_addresses": ["http://192.168.1.20:8000"],
  "mac_address": null,
  "host_user": null,
  "time": { "iso": "2026-11-29T14:37:21+04:00", "timezone": "Asia/Dubai", "offset": "UTC+04:00" },
  "management_port": 8443,
  "android": {
    "device_uptime_s": 19512, "app_uptime_s": 84,
    "device_manufacturer": "Amazon", "device_model": "AFTKA",
    "android_version": "11", "android_sdk": 30,
    "hardware": "mt8696", "board": "mt8696", "soc_manufacturer": null, "soc_model": null,
    "gpu_vendor": "mali", "gpu_renderer": "Mali-G52 MC1",
    "ram_usage": 1153433600, "ram_total": 1981808640,
    "storage_free": 5690000000, "storage_total": 6200000000,
    "can_draw_overlays": true,
    "touchscreen": true, "touch_panels_in_pointer_mode": [],
    "screen_width": 1920, "screen_height": 1080, "physical_width": 3840, "physical_height": 2160, "density_dpi": 320,
    "is_foreground": true, "is_main_activity_on_top": true
  }
}
```

`free_space` uses Django's `filesizeformat` (no-break space), as Anthias does. `management_port` (Android only) is the multi-screen management port; see below. Under `android`, `touchscreen` says whether a touchscreen is attached in direct mode, so taps reach interactive pages, and `touch_panels_in_pointer_mode` names touch panels Android runs as a touchpad, where taps do nothing (see [Touchscreens](README.md#touchscreens-and-interactive-pages)).

### `POST /reboot`

Reboots the device through `DevicePolicyManager`. Needs the app to be the device owner; **response** `200`, or `503 {"message": ...}` otherwise.

### `POST /display/{state}`

`on` or `off`. **Response** `503 {"message": "No HDMI-CEC control available on this device."}`.

---

## Sign-in

Turned on and off with `PATCH /device_settings`, using Anthias's fields:

```json
{ "auth_backend": "auth_basic", "username": "operator", "password": "…", "password_2": "…" }
```

Changing the username or password, or turning sign-in off (`"auth_backend": ""`), also needs `"current_password"`. A password must be at least 8 characters, not only digits and not the username. `GET /device_settings` reports `auth_backend` and `username`.

With sign-in on, everything under `/api/` (except `/api/v2/auth/...`) and the `/ws` live updates answer **401** without credentials: either the session cookie or `Authorization: Basic …`. The UI's own files stay public; the UI shows its sign-in form.

| Call | |
|---|---|
| `GET /api/v2/auth/status` | `{enabled, authenticated, username}` (Android) |
| `POST /api/v2/auth/login` | `{username, password}` → sets the `anthias_session` cookie. **401** wrong credentials, **429** after 5 failures in a row (for a minute). (Android) |
| `POST /api/v2/auth/logout` | Ends the session. (Android) |

---

## Multi-screen management

### Port 8443 (the controller)

While the screen is joining, waiting for approval or managed, it listens on **port 8443** with its identity certificate, as Anthias does. If another app holds 8443 when the screen joins, it takes the next free port up to 8452 and names it in the join request (`screen_port`). Google Cast holds 8443 on many TV boxes. The screen keeps that port from then on, including after it leaves and joins again. `port` in `GET /api/v2/management` and `management_port` in `/api/v2/info` give the port in use. Before the screen joins, they give the port a join would take now, so a box where Cast holds 8443 already shows 8444. On a box with Google Cast installed, a first join skips 8443 even while it's still free: Cast takes it a minute or two after boot. Controllers that predate this only accept 8443, so on those the join is refused until 8443 is free. A controller calls the same `/api/v2` endpoints there with `Authorization: Bearer <token>` (the token the screen gave it when joining); once approved, the TLS handshake also requires the controller's client certificate. Endpoints only served there:

| Call | Purpose |
|---|---|
| `POST /api/v2/pairing/certificate` | The approval: `{certificate, ca_certificate, crl, controller_name, controller_certificate}`. Later also certificate renewals. **204**. |
| `DELETE /api/v2/pairing` | The controller removes this screen, or rejects its request. **204**; the screen leaves management. |
| `GET /api/v2/pairing` | `{managed, controller_name}` |

While managed, port 8000's `/api/...` answers **403** except `/api/v2/management`.

### `GET /api/v2/management` (Android)

```json
{ "state": "pending", "managed": false, "controller_name": "Lobby controller",
  "controller_url": "https://192.168.1.10/screens/", "check_code": "K7QX-4MRA-2ZTD",
  "screen_fingerprint": "66475c87…", "port": 8443 }
```

`state` is `none`, `pending` (waiting for approval; compare `check_code` with the one on the controller) or `approved`.

### `POST /api/v2/management/join` (Android)

`{"join_info": "anthias-join:…", "screen_host": "192.168.1.20"}` (`screen_host` optional). Needs sign-in to be on, as on Anthias. Asks the controller to add this screen; the controller calls back on the management port before it answers. **400** too when no port from 8443 to 8452 is free. **200** with the state, or **400** with the reason (wrong or expired join information, certificate mismatch, controller unreachable).

### `POST /api/v2/management/leave` (Android)

Withdraws a request or leaves management: cancels a join request still waiting on the controller, forgets the controller's token and certificates and closes the management port. **200** with the state.

---

## App Control

### `POST /api/v2/app/restart`

Restarts the app process. The server will be temporarily unavailable while restarting.

**Response** `202`

---

### `POST /api/v2/app/bring-to-front`

Re-asserts the player `Activity` to the top of the window stack immediately, without waiting for the `stay_on_top_interval`.

**Response** `204`

---

### `GET /api/v2/app/update-check`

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

### `GET /api/v2/openapi.json`

The OpenAPI 3.0 spec of everything above. Paste the URL into Swagger UI, Postman, Insomnia or Scalar for an interactive client.

---

## WebSocket

<!-- nosemgrep: javascript.lang.security.detect-insecure-websocket — the device serves plain HTTP on the LAN, so plain (unencrypted) WebSocket is the only scheme it offers -->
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
| `settings_update` | `"*"` | Device settings changed. |
| `now_playing` | asset ID | Player started playing this asset. |
| `preloading` | asset ID | Player began buffering this asset (~5 s before the current one ends). |
| `asset_error` | asset ID | A playback error occurred; the asset has been automatically disabled. Retrieve details from `GET /api/v2/assets/errors`. |

---
