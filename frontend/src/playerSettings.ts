import type { MixedContentMode, PlayerSettings } from './types'

/**
 * The player settings as the form edits them: times in seconds and memory in MB, as text, so a
 * field can be cleared while typing. An empty decoder limit is no limit.
 */
export interface PlayerForm {
  surfaceView: boolean
  surfaceControlLayers: boolean
  reuseDecoder: boolean
  playBeyondDecoderCapabilities: boolean
  decoderFallback: boolean
  stallTimeoutS: string
  targetBufferMb: string
  minBufferS: string
  maxBufferS: string
  bufferForPlaybackS: string
  bufferForPlaybackAfterRebufferS: string
  maxVideoDecoders: string
  maxLargeVideoDecoders: string
  userAgent: string
  allowThirdPartyCookies: boolean
  mixedContentMode: MixedContentMode
  killHungRenderer: boolean
  chromeDebugging: boolean
  readyTimeoutS: string
}

const MB = 1024 * 1024
// The device's limits; see PlayerSettings.kt.
const MAX_TIMEOUT_S = 600
const MAX_BUFFER_S = 600
const MAX_TARGET_BUFFER_MB = 512
const MAX_DECODERS = 16
const MAX_USER_AGENT = 512

const seconds = (ms: number) => String(ms / 1000)

export function toPlayerForm(s: PlayerSettings): PlayerForm {
  return {
    surfaceView: s.video_surface_view,
    surfaceControlLayers: s.video_surface_control_layers,
    reuseDecoder: s.video_reuse_decoder,
    playBeyondDecoderCapabilities: s.video_play_beyond_decoder_capabilities,
    decoderFallback: s.video_decoder_fallback,
    stallTimeoutS: seconds(s.video_stall_timeout_ms),
    targetBufferMb: String(s.video_target_buffer_bytes / MB),
    minBufferS: seconds(s.video_min_buffer_ms),
    maxBufferS: seconds(s.video_max_buffer_ms),
    bufferForPlaybackS: seconds(s.video_buffer_for_playback_ms),
    bufferForPlaybackAfterRebufferS: seconds(s.video_buffer_for_playback_after_rebuffer_ms),
    maxVideoDecoders: s.max_video_decoders == null ? '' : String(s.max_video_decoders),
    maxLargeVideoDecoders: s.max_large_video_decoders == null ? '' : String(s.max_large_video_decoders),
    userAgent: s.web_user_agent,
    allowThirdPartyCookies: s.web_allow_third_party_cookies,
    mixedContentMode: s.web_mixed_content_mode,
    killHungRenderer: s.web_kill_hung_renderer,
    chromeDebugging: s.web_chrome_debugging,
    readyTimeoutS: seconds(s.ready_timeout_ms),
  }
}

export function samePlayerForm(a: PlayerForm, b: PlayerForm): boolean {
  return (Object.keys(a) as (keyof PlayerForm)[]).every(k => a[k] === b[k])
}

class FormError extends Error {}

function number(text: string, label: string, min: number, max: number): number {
  const n = Number(text.trim())
  if (text.trim() === '' || !Number.isFinite(n)) throw new FormError(`${label}: enter a number.`)
  if (n < min || n > max) throw new FormError(`${label}: must be ${min} to ${max}.`)
  return n
}

const ms = (s: number) => Math.round(s * 1000)

/** The API's values for [f], or the first problem with them, checked as the device checks them on save. */
export function fromPlayerForm(f: PlayerForm): { settings: PlayerSettings } | { error: string } {
  try {
    const stall = number(f.stallTimeoutS, 'Stall timeout', 0, MAX_TIMEOUT_S)
    if (stall > 0 && stall < 1) throw new FormError('Stall timeout: 0 turns the check off; otherwise at least 1 second.')
    const memory = number(f.targetBufferMb, 'Video memory per player', 0, MAX_TARGET_BUFFER_MB)
    if (memory > 0 && memory < 1) throw new FormError("Video memory per player: 0 uses Media3's limit; otherwise at least 1 MB.")
    const minBuffer = ms(number(f.minBufferS, 'Minimum buffer', 0, MAX_BUFFER_S))
    const maxBuffer = ms(number(f.maxBufferS, 'Maximum buffer', 0, MAX_BUFFER_S))
    const toStart = ms(number(f.bufferForPlaybackS, 'Buffer to start', 0, MAX_BUFFER_S))
    const toResume = ms(number(f.bufferForPlaybackAfterRebufferS, 'Buffer to resume after a rebuffer', 0, MAX_BUFFER_S))
    if (minBuffer < toStart || minBuffer < toResume) throw new FormError('Minimum buffer: must be at least both "buffer to start" values.')
    if (maxBuffer < minBuffer) throw new FormError('Maximum buffer: must be at least the minimum buffer.')
    const limit = (text: string, label: string) =>
      text.trim() === '' ? null : Math.trunc(number(text, label, 1, MAX_DECODERS))
    const userAgent = f.userAgent.trim()
    if (userAgent.length > MAX_USER_AGENT || !/^[\x20-\x7e]*$/.test(userAgent)) {
      throw new FormError(`Web user agent: printable ASCII only, at most ${MAX_USER_AGENT} characters.`)
    }
    const ready = number(f.readyTimeoutS, 'Asset ready timeout', 0, MAX_TIMEOUT_S)
    if (ready <= 0) throw new FormError('Asset ready timeout: must be above 0.')
    return {
      settings: {
        video_surface_view: f.surfaceView,
        video_surface_control_layers: f.surfaceControlLayers,
        video_reuse_decoder: f.reuseDecoder,
        video_play_beyond_decoder_capabilities: f.playBeyondDecoderCapabilities,
        video_decoder_fallback: f.decoderFallback,
        video_stall_timeout_ms: ms(stall),
        video_target_buffer_bytes: Math.round(memory * MB),
        video_min_buffer_ms: minBuffer,
        video_max_buffer_ms: maxBuffer,
        video_buffer_for_playback_ms: toStart,
        video_buffer_for_playback_after_rebuffer_ms: toResume,
        max_video_decoders: limit(f.maxVideoDecoders, 'Video decoders at once'),
        max_large_video_decoders: limit(f.maxLargeVideoDecoders, '4K decoders at once'),
        web_user_agent: userAgent,
        web_allow_third_party_cookies: f.allowThirdPartyCookies,
        web_mixed_content_mode: f.mixedContentMode,
        web_kill_hung_renderer: f.killHungRenderer,
        web_chrome_debugging: f.chromeDebugging,
        ready_timeout_ms: ms(ready),
      },
    }
  } catch (e) {
    if (e instanceof FormError) return { error: e.message }
    throw e
  }
}
