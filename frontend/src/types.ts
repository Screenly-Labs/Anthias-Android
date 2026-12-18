/** Anthias `/api/v2` asset. `duration` is in seconds; `play_days` are 1 (Mon) to 7 (Sun). */
export interface Asset {
  asset_id: string
  name: string
  uri: string
  start_date: string
  end_date: string
  duration: number
  mimetype: string
  is_enabled: boolean
  nocache: boolean
  play_order: number
  skip_asset_check: boolean
  skip_ssl_verify: boolean
  is_active: boolean
  is_processing: boolean
  play_days: number[]
  play_time_from: string | null
  play_time_to: string | null
  is_reachable: boolean
  last_reachability_check: string | null
  metadata: Record<string, unknown>
  refresh_interval_s: number
  custom_headers: Record<string, string>
  /** Touch: the page accepts input; see docs "Touchscreens and Interactive Pages". */
  interactive: boolean
  /** Seconds without a touch before an interactive page starts over (5 to 3600). */
  idle_timeout_s: number
  /** Extra sites an interactive page may open, besides its own. */
  allowed_sites: string[]
  /** Touch to start: a touch on any other asset jumps here. One asset at most. */
  touch_home: boolean
}

/** Fields both create (POST) and update (PUT) take. */
export interface AssetUpdate {
  name: string
  start_date: string
  end_date: string
  duration: number
  is_enabled: boolean
  nocache?: boolean
  play_order?: number
  play_days?: number[]
  play_time_from?: string | null
  play_time_to?: string | null
  refresh_interval_s?: number
  custom_headers?: Record<string, string>
  interactive?: boolean
  idle_timeout_s?: number
  allowed_sites?: string[]
  touch_home?: boolean
}

export interface AssetCreate extends AssetUpdate {
  uri: string
  mimetype: string
  ext?: string
}

export interface PlaybackError {
  id: number
  assetId: string
  assetName: string | null
  errorMessage: string
  timestamp: string
}

export type MixedContentMode = 'never_allow' | 'compatibility' | 'always_allow'

/** gapless's settings, as the device settings API names them. Defaults are gapless's own. */
export interface PlayerSettings {
  video_surface_view: boolean
  video_surface_control_layers: boolean
  video_reuse_decoder: boolean
  video_play_beyond_decoder_capabilities: boolean
  video_decoder_fallback: boolean
  video_stall_timeout_ms: number
  video_target_buffer_bytes: number
  video_min_buffer_ms: number
  video_max_buffer_ms: number
  video_buffer_for_playback_ms: number
  video_buffer_for_playback_after_rebuffer_ms: number
  /** null: no limit */
  max_video_decoders: number | null
  /** null: no limit */
  max_large_video_decoders: number | null
  /** empty: the WebView's own */
  web_user_agent: string
  web_allow_third_party_cookies: boolean
  web_mixed_content_mode: MixedContentMode
  web_kill_hung_renderer: boolean
  web_chrome_debugging: boolean
  ready_timeout_ms: number
}

export interface DeviceSettings extends PlayerSettings {
  auth_backend: string
  username: string
  player_name: string
  default_duration: number
  default_streaming_duration: number
  shuffle_playlist: boolean
  screen_rotation: number
  stay_on_top_interval: number
  analytics_opt_out: boolean
}

export interface DeviceSettingsPatch extends Partial<PlayerSettings> {
  player_name?: string
  default_duration?: number
  default_streaming_duration?: number
  shuffle_playlist?: boolean
  screen_rotation?: number
  stay_on_top_interval?: number
  analytics_opt_out?: boolean
}

export interface DeviceInfo {
  // Uptime
  device_uptime_s: number
  app_uptime_s: number
  // Device
  device_manufacturer: string
  device_model: string
  android_version: string
  android_sdk: number
  // Chipset
  hardware: string
  board: string
  soc_manufacturer: string | null
  soc_model: string | null
  gpu_vendor: string
  gpu_renderer: string | null
  // Memory / storage (bytes)
  ram_usage: number
  ram_total: number
  storage_free: number
  storage_total: number
  // Display
  can_draw_overlays: boolean
  screen_width: number
  screen_height: number
  physical_width: number
  physical_height: number
  density_dpi: number
  // App Status
  is_foreground: boolean
  is_main_activity_on_top: boolean
}

export interface FileAssetResponse {
  uri: string
  ext: string
  upload_id: string
}

/** Anthias `/api/v2/info`; the Android details are under `android`. */
export interface Info {
  free_space: string
  anthias_version: string
  device_model: string
  android: DeviceInfo
}

export interface UpdateInfo {
  current_version: string
  latest_version: string | null
  last_checked_ms: number | null
  update_available: boolean
}

export type ToastKind = 'success' | 'error' | 'info'

export interface Toast {
  id: string
  message: string
  kind: ToastKind
}

/** Multi-screen management (`/api/v2/management`). */
export interface Management {
  state: 'none' | 'pending' | 'approved'
  managed: boolean
  controller_name: string | null
  controller_url: string | null
  check_code: string | null
  screen_fingerprint: string | null
  port: number
}

/** Sign-in (`/api/v2/auth/status`). `authenticated` is true when sign-in is off. */
export interface AuthStatus {
  enabled: boolean
  authenticated: boolean
  username: string
}

export interface AuthSettingsPatch {
  auth_backend: '' | 'auth_basic'
  username?: string
  password?: string
  password_2?: string
  current_password?: string
}
