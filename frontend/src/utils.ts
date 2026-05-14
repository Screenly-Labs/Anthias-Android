import { config } from './config'

export const DAY_LABELS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun']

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

  if (asset.start_date || asset.end_date) {
    const from = asset.start_date ? formatDate(asset.start_date) : '∞'
    const to = asset.end_date ? formatDate(asset.end_date) : '∞'
    parts.push(`${from} – ${to}`)
  }

  if (asset.play_days && asset.play_days.length > 0 && asset.play_days.length < 7) {
    parts.push(asset.play_days.map(d => DAY_LABELS[d]).join(', '))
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

export function mimeCategory(mimetype: string | null | undefined): 'image' | 'video' | 'webpage' {
  if (!mimetype) return 'webpage'
  if (mimetype.startsWith('image/')) return 'image'
  if (mimetype.startsWith('video/')) return 'video'

  if (
    mimetype.includes('mpegURL') ||
    mimetype.includes('rtsp') ||
    mimetype.includes('dash') ||
    mimetype.includes('ms-sstr')
  ) {
    return 'video'
  }

  return 'webpage'
}

export function isWebUri(uri: string | null | undefined): boolean {
  return !!(uri && (uri.startsWith('http://') || uri.startsWith('https://') || uri.startsWith('rtsp://')))
}

export function getAssetUrl(asset: { asset_id: string, uri: string | null }): string {
  if (isWebUri(asset.uri)) return asset.uri!
  return `${config.apiBase}/assets/${asset.asset_id}/content`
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
