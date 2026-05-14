interface Props {
  refreshInterval: string
  onRefreshIntervalChange: (v: string) => void
  nocache: boolean
  onNocacheChange: (v: boolean) => void
  disabled: boolean
}

export function WebpageSection({ refreshInterval, onRefreshIntervalChange, nocache, onNocacheChange, disabled }: Props) {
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

      <div className="form-group flex items-center justify-between">
        <label className="form-label mb-0">Disable browser cache</label>
        <button
          type="button"
          role="switch"
          aria-checked={nocache}
          className={`app-switch ${nocache ? 'app-switch--on' : ''}`}
          onClick={() => onNocacheChange(!nocache)}
          disabled={disabled}
        />
      </div>
    </>
  )
}
