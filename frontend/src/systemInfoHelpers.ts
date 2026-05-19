import type { DeviceInfo } from './types'

export function humanizeUptime(s: number): string {
  if (s < 60) return `${s}s`
  const m = Math.floor(s / 60)
  if (m < 60) return `${m}m ${s % 60}s`
  const h = Math.floor(m / 60)
  const remainderMins = m % 60
  if (h < 24) return `${h}h ${remainderMins}m`
  const d = Math.floor(h / 24)
  return `${d}d ${h % 24}h ${remainderMins}m`
}

export function fmtBytes(bytes: number): string {
  const gb = bytes / 1_073_741_824
  if (gb >= 1) return `${gb.toFixed(1)} GB`
  return `${(bytes / 1_048_576).toFixed(0)} MB`
}

export function pct(used: number, total: number): number {
  return total > 0 ? Math.round((used / total) * 100) : 0
}

export function barColor(p: number): string {
  if (p >= 90) return 'var(--color-danger)'
  if (p >= 70) return '#f59e0b'
  return 'var(--color-accent)'
}

export function chipsetLabel(info: DeviceInfo): string {
  if (info.soc_manufacturer && info.soc_model) return `${info.soc_manufacturer} ${info.soc_model}`
  return info.hardware || info.board || 'Unknown'
}
