interface Props {
  refreshInterval: string
  onRefreshIntervalChange: (v: string) => void
  nocache: boolean
  onNocacheChange: (v: boolean) => void
  interactive: boolean
  onInteractiveChange: (v: boolean) => void
  idleTimeout: string
  onIdleTimeoutChange: (v: string) => void
  allowedSites: string
  onAllowedSitesChange: (v: string) => void
  touchHome: boolean
  onTouchHomeChange: (v: boolean) => void
  disabled: boolean
}

function Switch({ label, checked, onChange, disabled }: { label: string; checked: boolean; onChange: (v: boolean) => void; disabled: boolean }) {
  return (
    <div className="form-group flex items-center justify-between">
      <label className="form-label mb-0">{label}</label>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        aria-label={label}
        className={`app-switch ${checked ? 'app-switch--on' : ''}`}
        onClick={() => onChange(!checked)}
        disabled={disabled}
      />
    </div>
  )
}

export function WebpageSection(props: Props) {
  const { refreshInterval, onRefreshIntervalChange, nocache, onNocacheChange, interactive, disabled } = props
  return (
    <>
      <div className="form-group">
        <label className="form-label">Refresh interval (seconds, 0 = never)</label>
        <input
          type="number"
          className="app-input"
          min={0}
          placeholder="0"
          value={refreshInterval ?? ''}
          onChange={e => onRefreshIntervalChange(e.target.value)}
          disabled={disabled}
        />
      </div>

      <Switch label="Disable browser cache" checked={nocache} onChange={onNocacheChange} disabled={disabled} />

      <Switch label="Interactive (touch)" checked={interactive} onChange={props.onInteractiveChange} disabled={disabled} />
      <p className="form-hint">
        People can use this page on a touchscreen. The playlist waits while they do, and the page starts over
        once nobody has touched it for the idle time.
      </p>

      {interactive && (
        <>
          <div className="form-group">
            <label className="form-label">Reset after idle (seconds)</label>
            <input
              type="number"
              className="app-input"
              min={5}
              max={3600}
              placeholder="60"
              value={props.idleTimeout}
              onChange={e => props.onIdleTimeoutChange(e.target.value)}
              disabled={disabled}
            />
          </div>

          <div className="form-group">
            <label className="form-label">Allowed sites (one per line)</label>
            <textarea
              className="app-input font-mono text-xs"
              rows={3}
              placeholder={'booking.example.com\n*.example.com\nhttps://pay.example.com'}
              value={props.allowedSites}
              onChange={e => props.onAllowedSitesChange(e.target.value)}
              disabled={disabled}
            />
            <p className="form-hint">Other sites the page may open. Its own site is always allowed.</p>
          </div>

          <Switch label="Start here on touch" checked={props.touchHome} onChange={props.onTouchHomeChange} disabled={disabled} />
          <p className="form-hint">A touch on any other asset jumps to this page. Only one asset can have this.</p>
        </>
      )}
    </>
  )
}
