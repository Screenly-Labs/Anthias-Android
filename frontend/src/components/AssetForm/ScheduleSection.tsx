import { DAY_LABELS } from '../../utils'

interface Props {
  startDate: string
  onStartDateChange: (v: string) => void
  endDate: string
  onEndDateChange: (v: string) => void
  playDays: number[]
  onPlayDaysChange: (days: number[]) => void
  playTimeFrom: string
  onPlayTimeFromChange: (v: string) => void
  playTimeTo: string
  onPlayTimeToChange: (v: string) => void
  disabled: boolean
}

export function ScheduleSection({
  startDate, onStartDateChange,
  endDate, onEndDateChange,
  playDays, onPlayDaysChange,
  playTimeFrom, onPlayTimeFromChange,
  playTimeTo, onPlayTimeToChange,
  disabled,
}: Props) {
  function toggleDay(d: number) {
    onPlayDaysChange(
      playDays.includes(d) ? playDays.filter(x => x !== d) : [...playDays, d].sort((a, b) => a - b)
    )
  }

  return (
    <>
      <div className="form-group">
        <label className="form-label">Active period</label>
        <div className="flex gap-2">
          <input
            type="date"
            className="app-input flex-1"
            value={startDate ?? ''}
            onChange={e => onStartDateChange(e.target.value)}
            disabled={disabled}
          />
          <span className="flex items-center text-[var(--color-text-muted)]">–</span>
          <input
            type="date"
            className="app-input flex-1"
            value={endDate ?? ''}
            onChange={e => onEndDateChange(e.target.value)}
            disabled={disabled}
          />
        </div>
      </div>

      <div className="form-group">
        <label className="form-label">Play days</label>
        <div className="weekday-picker">
          {DAY_LABELS.map((label, i) => (
            <button
              key={i}
              type="button"
              className={`weekday-btn ${playDays.includes(i + 1) ? 'weekday-btn--active' : ''}`}
              onClick={() => toggleDay(i + 1)}
              disabled={disabled}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      <div className="form-group">
        <label className="form-label">Play time window</label>
        <div className="flex gap-2">
          <input
            type="time"
            className="app-input flex-1"
            value={playTimeFrom ?? ''}
            onChange={e => onPlayTimeFromChange(e.target.value)}
            disabled={disabled}
          />
          <span className="flex items-center text-[var(--color-text-muted)]">–</span>
          <input
            type="time"
            className="app-input flex-1"
            value={playTimeTo ?? ''}
            onChange={e => onPlayTimeToChange(e.target.value)}
            disabled={disabled}
          />
        </div>
      </div>
    </>
  )
}
