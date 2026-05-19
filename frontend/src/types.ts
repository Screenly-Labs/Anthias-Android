export interface Asset {
  asset_id: string
  name: string | null
  uri: string | null
  mimetype: string | null
  start_date: string | null
  end_date: string | null
  duration: number | null        // user override, ms
  default_duration: number        // auto-detected, ms
  is_enabled: boolean
  is_active: boolean
  play_order: number
  nocache: boolean
  play_days: number[] | null
  play_time_from: string | null
  play_time_to: string | null
  refresh_interval_s: number | null
  width: number | null
  height: number | null
}

export interface AssetRequest {
  name: string
  uri: string
  mimetype: string
  start_date?: string | null
  end_date?: string | null
  duration: number | null        // user override, ms; null = use default
  default_duration: number        // auto-detected, ms
  is_enabled: boolean
  play_order?: number
  nocache?: boolean
  play_days?: number[] | null
  play_time_from?: string | null
  play_time_to?: string | null
  refresh_interval_s?: number | null
  width?: number | null
  height?: number | null
}

export interface PlaybackError {
  id: number
  assetId: string
  assetName: string | null
  errorMessage: string
  timestamp: string
}

export interface DeviceSettings {
  player_name: string
  default_duration: number
  default_streaming_duration: number
  shuffle_playlist: boolean
  screen_rotation: number
  stay_on_top_interval: number
}

export interface DeviceSettingsPatch {
  player_name?: string
  default_duration?: number
  default_streaming_duration?: number
  shuffle_playlist?: boolean
  screen_rotation?: number
  stay_on_top_interval?: number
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

export interface FileUploadResponse {
  uri: string
  ext: string
  mimetype: string
  width: number | null
  height: number | null
  duration: number | null          // intrinsic media duration, ms (null for images)
  default_duration: number | null  // effective default: video duration or settings default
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
