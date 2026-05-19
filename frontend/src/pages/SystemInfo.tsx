import { useEffect } from 'react'
import { api } from '../api'
import { useSocketStore } from '../store/socketStore'
import { useModalStore } from '../store/modalStore'
import { useSystemInfoStore } from '../store/systemInfoStore'
import { barColor, chipsetLabel, fmtBytes, humanizeUptime, pct } from '../systemInfoHelpers'
import { usePageTitle } from '../hooks/usePageTitle'

const REFRESH_INTERVAL_MS = 30_000

interface StatCardProps {
  label: string
  value: string
  meta?: React.ReactNode
  span?: boolean
}

function StatCard({ label, value, meta, span }: StatCardProps) {
  return (
    <div className={`stat-card${span ? ' stat-card--span-2' : ''}`}>
      <p className="stat-card__label">{label}</p>
      <div className="stat-card__value pb-1">{value}</div>
      {meta && <div className="stat-card__meta">{meta}</div>}
    </div>
  )
}

interface ResourceCardProps {
  label: string
  used: number
  total: number
  freeLabel?: string
  extraMeta?: string
}

function ResourceCard({ label, used, total, freeLabel, extraMeta }: ResourceCardProps) {
  const p = pct(used, total)
  return (
    <div className="stat-card stat-card--span-2">
      <p className="stat-card__label">{label}</p>
      <div className="stat-card__value">{fmtBytes(used)} / {fmtBytes(total)}</div>
      <div className="stat-resource-bar" style={{ marginTop: '0.5rem' }}>
        <div className="stat-resource-bar__fill" style={{ width: `${p}%`, background: barColor(p) }} />
      </div>
      <div className="stat-card__meta" style={{ marginTop: '0.25rem' }}>
        {p}% used{freeLabel ? ` · ${freeLabel} free` : ` · ${fmtBytes(total - used)} free`}{extraMeta && ` · ${extraMeta}`}
      </div>
    </div>
  )
}

export default function SystemInfo() {
  usePageTitle('System Info')
  const { status } = useSocketStore()
  const { info, loading, error, lastUpdated, loadInfo } = useSystemInfoStore()
  const { setShowHelp, setShowRestartConfirm } = useModalStore()

  useEffect(() => {
    if (status !== 'connected') return
    let inflight = false

    async function poll() {
      if (inflight) return
      inflight = true
      await loadInfo()
      inflight = false
    }

    poll()
    const timer = setInterval(poll, REFRESH_INTERVAL_MS)
    return () => clearInterval(timer)
  }, [status, loadInfo])

  if (loading && status === 'connected') return <div className="empty-state"><p style={{ color: 'var(--color-text-muted)' }}>Loading…</p></div>
  if ((error || !info) && status === 'connected') return <div className="empty-state"><p style={{ color: 'var(--color-danger)' }}>Failed to load system info</p></div>
  if (!info) return null

  const storUsed = info.storage_total - info.storage_free

  return (
    <div>
      <div className="flex items-center justify-between mb-6">
        <div>
          <h1 className="text-2xl font-bold" style={{ color: 'var(--color-text-on-dark)' }}>System Info</h1>
          <p className="text-sm" style={{ color: 'var(--color-text-on-dark-muted)', marginTop: 2 }}>
            Live diagnostics · auto-refreshes every 30s
          </p>
        </div>
        {lastUpdated && (
          <span className="text-xs" style={{ color: 'var(--color-text-on-dark-faint)' }}>
            Updated {lastUpdated.toLocaleTimeString()}
          </span>
        )}
      </div>

      <section className="info-section">
        <header className="info-section__header">
          <h2>Live diagnostics</h2>
          <p className="info-section__lede">Memory and storage sampled each refresh.</p>
        </header>
        <div className="stat-grid">
          <StatCard label="Device uptime" value={humanizeUptime(info.device_uptime_s)} />
          <StatCard
            label="App uptime"
            value={humanizeUptime(info.app_uptime_s)}
            meta={
              <button
                type="button"
                className="text-xs opacity-70 hover:opacity-100 mt-1 cursor-pointer"
                onClick={() => setShowRestartConfirm(true)}
              >
                Restart application
              </button>
            }
          />
          <ResourceCard label="Memory" used={info.ram_usage} total={info.ram_total} />
          <ResourceCard label="Storage (data)" used={storUsed} total={info.storage_total} />
        </div>
      </section>

      <section className="info-section">
        <header className="info-section__header">
          <h2>App status</h2>
          <p className="info-section__lede">Current state of the Anthias player.</p>
        </header>
        <div className="stat-grid">
          <StatCard label="In foreground" value={info.is_foreground ? 'Yes' : 'No'} />
          <StatCard
            label="Main activity on top"
            value={info.is_main_activity_on_top ? 'Yes' : 'No'}
            meta={!info.is_main_activity_on_top && info.can_draw_overlays && (
              <button
                type="button"
                className="text-xs opacity-70 hover:opacity-100 mt-1 cursor-pointer"
                onClick={() => api.app.bringToFront()}
              >
                Bring to front
              </button>
            )}
          />
        </div>
      </section>

      <section className="info-section">
        <header className="info-section__header">
          <h2>Hardware</h2>
          <p className="info-section__lede">What this player is running on.</p>
        </header>
        <div className="stat-grid">
          <StatCard label="Device" value={`${info.device_manufacturer} ${info.device_model}`} span />
          <StatCard label="Android" value={info.android_version} meta={`API level ${info.android_sdk}`} />
          <StatCard
            label="Chipset"
            value={chipsetLabel(info)}
            meta={info.board !== info.hardware ? `Board: ${info.board}` : undefined}
          />
          <StatCard
            label="GPU"
            value={info.gpu_renderer ?? info.gpu_vendor}
            meta={info.gpu_renderer ? `Driver: ${info.gpu_vendor}` : undefined}
          />
        </div>
      </section>

      <section className="info-section">
        <header className="info-section__header">
          <h2>Display</h2>
          <p className="info-section__lede">Screen dimensions reported by the display subsystem.</p>
        </header>
        <div className="stat-grid">
          <StatCard label="Physical resolution" value={`${info.physical_width} × ${info.physical_height}`} />
          <StatCard
            label="Logical resolution"
            value={`${info.screen_width} × ${info.screen_height}`}
            meta={info.physical_width !== info.screen_width ? 'Override active' : undefined}
          />
          <StatCard label="Density" value={`${info.density_dpi} dpi`} />
          <StatCard
            label="Display over other apps"
            value={info.can_draw_overlays ? 'Granted' : 'Not granted'}
            meta={
              <div className="flex items-center gap-2">
                <span>{info.can_draw_overlays ? 'Stay on Top active' : 'Required for Stay on Top'}</span>
                <button
                  type="button"
                  className="text-xs underline opacity-70 hover:opacity-100"
                  onClick={() => setShowHelp(true)}
                >
                  Learn more
                </button>
              </div>
            }
          />
        </div>
      </section>
    </div>
  )
}
