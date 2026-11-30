import { config } from './config'

/** Index 0 is ISO weekday 1 (Monday), as in Anthias's `play_days`. */
export const DAY_LABELS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun']
export const ALL_DAYS = [1, 2, 3, 4, 5, 6, 7]

/** What the UI sends for "no start" / "no end": Anthias needs both dates. */
export const NO_START = '1970-01-01T00:00:00Z'
export const NO_END = '9999-12-31T23:59:59Z'

export function isUnboundedStart(iso: string | null | undefined): boolean {
  return !iso || new Date(iso).getUTCFullYear() <= 1970
}

export function isUnboundedEnd(iso: string | null | undefined): boolean {
  return !iso || new Date(iso).getUTCFullYear() >= 9999
}

export function formatDuration(seconds: number | null | undefined): string {
  if (!seconds) return '—'
  if (seconds < 60) return `${seconds}s`
  const m = Math.floor(seconds / 60)
  const s = seconds % 60
  return s > 0 ? `${m}m ${s}s` : `${m}m`
}

export function formatTime(hhmm: string | null | undefined): string {
  if (!hhmm) return ''
  const [h, m] = hhmm.split(':').map(Number)
  const d = new Date()
  d.setHours(h, m, 0, 0)
  return d.toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return ''
  return new Date(iso).toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' })
}

export function buildScheduleSummary(asset: {
  start_date?: string | null
  end_date?: string | null
  play_days?: number[] | null
  play_time_from?: string | null
  play_time_to?: string | null
}): string {
  const parts: string[] = []

  const openStart = isUnboundedStart(asset.start_date)
  const openEnd = isUnboundedEnd(asset.end_date)
  if (!openStart || !openEnd) {
    const from = openStart ? '∞' : formatDate(asset.start_date)
    const to = openEnd ? '∞' : formatDate(asset.end_date)
    parts.push(`${from} – ${to}`)
  }

  if (asset.play_days && asset.play_days.length > 0 && asset.play_days.length < 7) {
    parts.push(asset.play_days.map(d => DAY_LABELS[d - 1]).join(', '))
  }

  if (asset.play_time_from || asset.play_time_to) {
    if (asset.play_time_from && asset.play_time_to) {
      parts.push(`${formatTime(asset.play_time_from)} – ${formatTime(asset.play_time_to)}`)
    } else if (asset.play_time_from) {
      parts.push(`from ${formatTime(asset.play_time_from)}`)
    } else {
      parts.push(`until ${formatTime(asset.play_time_to)}`)
    }
  }

  return parts.join(' · ') || 'Always'
}

/** Anthias's coarse types (`image`, `video`, `webpage`, `streaming`) plus explicit stream MIME types. */
export function mimeCategory(mimetype: string | null | undefined): 'image' | 'video' | 'webpage' {
  if (!mimetype) return 'webpage'
  if (mimetype === 'image' || mimetype.startsWith('image/')) return 'image'
  if (mimetype.includes('video') || mimetype === 'streaming' || isStreamMime(mimetype)) return 'video'
  return 'webpage'
}

export function isStreamMime(mimetype: string | null | undefined): boolean {
  if (!mimetype) return false
  return mimetype === 'streaming' || /mpegurl|rtsp|dash|ms-sstr/i.test(mimetype)
}

export function isWebUri(uri: string | null | undefined): boolean {
  return !!(uri && (uri.startsWith('http://') || uri.startsWith('https://') || uri.startsWith('rtsp://')))
}

export function getAssetUrl(asset: { asset_id: string, uri: string | null }): string {
  if (isWebUri(asset.uri)) return asset.uri!
  return `${config.apiBase}/assets/${asset.asset_id}/media`
}

export function getThumbnailUrl(asset: { asset_id: string, uri: string | null, mimetype: string | null }): string | null {
  if (isWebUri(asset.uri)) return null
  const cat = mimeCategory(asset.mimetype)
  if (cat === 'webpage') return null
  return `${config.apiBase}/assets/${asset.asset_id}/thumbnail`
}

import { v4 as uuidv4 } from 'uuid'

export function uid(): string {
  return uuidv4()
}
