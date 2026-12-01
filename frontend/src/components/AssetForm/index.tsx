import { useEffect, useState } from 'react'
import { api } from '../../api'
import type { Asset, AssetCreate, AssetUpdate } from '../../types'
import { ALL_DAYS, NO_END, NO_START, isStreamMime, isUnboundedEnd, isUnboundedStart, mimeCategory } from '../../utils'
import { SourceSection } from './SourceSection'
import { ScheduleSection } from './ScheduleSection'
import { WebpageSection } from './WebpageSection'
import { parseAllowedSites } from './allowedSites'

export type SourceType = 'file' | 'url' | 'stream'

interface Props {
  asset?: Asset | null
  defaultDuration: number
  onClose: () => void
  onSaved: () => void
  onError: (msg: string) => void
}

function toDateInput(iso: string | null | undefined, unbounded: boolean): string {
  if (!iso || unbounded) return ''
  return iso.slice(0, 10)
}

/** `HH:MM:SS` from the API → `HH:MM` for a time input. */
function toTimeInput(t: string | null | undefined): string {
  return t ? t.slice(0, 5) : ''
}

function getInitialSourceType(asset?: Asset | null): SourceType {
  if (!asset) return 'file'
  if (isStreamMime(asset.mimetype) || asset.uri.startsWith('rtsp://')) return 'stream'
  if (asset.uri.startsWith('/')) return 'file'
  return asset.mimetype === 'webpage' ? 'url' : 'stream'
}

export function AssetForm({ asset, defaultDuration, onClose, onSaved, onError }: Props) {
  const isEdit = !!asset
  const isVideo = isEdit && asset!.mimetype.includes('video')
  const initialStart = toDateInput(asset?.start_date, isUnboundedStart(asset?.start_date))
  const initialEnd = toDateInput(asset?.end_date, isUnboundedEnd(asset?.end_date))

  const [sourceType, setSourceType] = useState<SourceType>(() => getInitialSourceType(asset))
  const [file, setFile] = useState<File | null>(null)
  const [url, setUrl] = useState(asset?.uri ?? '')
  const [streamType, setStreamType] = useState(asset && isStreamMime(asset.mimetype) ? asset.mimetype : 'streaming')
  const [name, setName] = useState(asset?.name ?? '')
  const [duration, setDuration] = useState(asset ? String(asset.duration) : '')
  const [startDate, setStartDate] = useState(initialStart)
  const [endDate, setEndDate] = useState(initialEnd)
  const [playDays, setPlayDays] = useState<number[]>(asset?.play_days ?? ALL_DAYS)
  const [playTimeFrom, setPlayTimeFrom] = useState(toTimeInput(asset?.play_time_from))
  const [playTimeTo, setPlayTimeTo] = useState(toTimeInput(asset?.play_time_to))
  const [nocache, setNocache] = useState(asset?.nocache ?? false)
  const [refreshInterval, setRefreshInterval] = useState(asset?.refresh_interval_s ? String(asset.refresh_interval_s) : '')
  const [interactive, setInteractive] = useState(asset?.interactive ?? false)
  const [idleTimeout, setIdleTimeout] = useState(String(asset?.idle_timeout_s ?? 60))
  const [allowedSites, setAllowedSites] = useState((asset?.allowed_sites ?? []).join('\n'))
  const [touchHome, setTouchHome] = useState(asset?.touch_home ?? false)
  const [uploading, setUploading] = useState(false)
  const [uploadProgress, setUploadProgress] = useState(0)

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape' && !uploading) onClose() }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [onClose, uploading])

  function handleFileSelect(f: File, suggestedName: string) {
    setFile(f)
    if (!name) setName(suggestedName)
  }

  const cat = isEdit ? mimeCategory(asset?.mimetype) : sourceType === 'url' ? 'webpage' : sourceType === 'stream' ? 'video' : 'image'
  const showWebpageOptions = cat === 'webpage' || (sourceType === 'url' && !isEdit)

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault()

    if (startDate && endDate && startDate > endDate) { onError('Start date must not be after end date'); return }
    if (!!playTimeFrom !== !!playTimeTo) { onError('Set both ends of the play time window, or neither'); return }
    if (playDays.length === 0) { onError('Pick at least one play day, or disable the asset instead'); return }

    // Keep a date the user didn't touch exactly as stored (it may carry a time of day).
    const start_date = startDate === initialStart && asset ? asset.start_date : (startDate ? `${startDate}T00:00:00Z` : NO_START)
    const end_date = endDate === initialEnd && asset ? asset.end_date : (endDate ? `${endDate}T23:59:59Z` : NO_END)
    const parsedDuration = duration !== '' ? Math.max(0, Math.round(parseFloat(duration))) : defaultDuration
    const parsedIdle = idleTimeout !== '' ? Math.round(parseFloat(idleTimeout)) : 60
    if (showWebpageOptions && interactive && !(parsedIdle >= 5 && parsedIdle <= 3600)) {
      onError('Reset after idle must be 5 to 3600 seconds')
      return
    }

    const fields: AssetUpdate = {
      name: name.trim(),
      start_date,
      end_date,
      duration: parsedDuration,
      is_enabled: asset?.is_enabled ?? true,
      nocache,
      play_days: playDays,
      play_time_from: playTimeFrom || null,
      play_time_to: playTimeTo || null,
      refresh_interval_s: refreshInterval ? parseInt(refreshInterval) : 0,
    }
    if (showWebpageOptions) {
      // Touch settings exist for web pages only. Turning interactive off also gives up touch home.
      fields.interactive = interactive
      if (interactive) {
        fields.idle_timeout_s = parsedIdle
        fields.allowed_sites = parseAllowedSites(allowedSites)
      }
      fields.touch_home = interactive && touchHome
    }

    try {
      if (isEdit) {
        if (!fields.name) fields.name = asset!.name
        await api.assets.update(asset!.asset_id, fields)
        onSaved()
        return
      }

      let payload: AssetCreate
      if (sourceType === 'file') {
        if (!file) { onError('Please select a file'); return }
        setUploading(true)
        setUploadProgress(0)
        const resp = await api.fileAsset.upload(file, (pct) => setUploadProgress(pct))
        const video = file.type.startsWith('video/') || /^\.(mp4|m4v|mov|mkv|webm|3gp|ts)$/.test(resp.ext)
        payload = {
          ...fields,
          name: fields.name || file.name,
          uri: resp.uri,
          ext: resp.ext,
          mimetype: video ? 'video' : 'image',
          duration: video ? 0 : fields.duration, // the device measures videos
        }
      } else {
        if (!url) { onError(sourceType === 'stream' ? 'Please enter a stream URL' : 'Please enter a URL'); return }
        payload = {
          ...fields,
          name: fields.name || url,
          uri: url,
          mimetype: sourceType === 'stream' ? streamType : 'webpage',
        }
      }
      await api.assets.create(payload)
      onSaved()
    } catch (err) {
      onError(err instanceof Error ? err.message : 'Save failed')
      setUploading(false)
    }
  }

  const durationLocked = isVideo || (!isEdit && sourceType === 'file' && !!file?.type.startsWith('video/'))

  return (
    <div className="modal-overlay" onClick={() => !uploading && onClose()}>
      <div className="modal-card" onClick={e => e.stopPropagation()}>
        <div className="modal-card__header">
          <h2 className="modal-card__title">{isEdit ? 'Edit Asset' : 'Add Asset'}</h2>
          <button className="modal-card__close" onClick={onClose} aria-label="Close" disabled={uploading}>✕</button>
        </div>

        <form className="modal-card__body" onSubmit={handleSubmit}>
          <SourceSection
            sourceType={sourceType}
            onSourceTypeChange={setSourceType}
            file={file}
            onFileSelect={handleFileSelect}
            url={url}
            onUrlChange={setUrl}
            streamType={streamType}
            onStreamTypeChange={setStreamType}
            disabled={uploading || isEdit}
          />

          {uploading && (
            <div className="upload-progress">
              <div className="flex justify-between text-[0.7rem] font-bold uppercase tracking-wider text-[var(--color-text-muted)] mb-1">
                <span>{uploadProgress < 100 ? 'Uploading file...' : 'Saving...'}</span>
                {uploadProgress < 100 && <span>{uploadProgress}%</span>}
              </div>
              <div className="upload-progress__bar">
                <div className="upload-progress__fill" style={{ width: `${uploadProgress}%` }} />
              </div>
            </div>
          )}

          <div className="form-group">
            <label className="form-label">Name</label>
            <input
              type="text"
              className="app-input"
              placeholder="My asset"
              value={name}
              onChange={e => setName(e.target.value)}
              disabled={uploading}
            />
          </div>

          <div className="form-group">
            <label className="form-label">Duration (seconds)</label>
            <input
              type="number"
              className="app-input"
              min={0}
              step={1}
              placeholder={durationLocked ? 'Measured by the device' : String(defaultDuration)}
              value={durationLocked && !isEdit ? '' : duration}
              onChange={e => setDuration(e.target.value)}
              disabled={uploading || durationLocked}
              title={durationLocked ? "A video plays for its own length" : undefined}
            />
          </div>

          <ScheduleSection
            startDate={startDate} onStartDateChange={setStartDate}
            endDate={endDate} onEndDateChange={setEndDate}
            playDays={playDays} onPlayDaysChange={setPlayDays}
            playTimeFrom={playTimeFrom} onPlayTimeFromChange={setPlayTimeFrom}
            playTimeTo={playTimeTo} onPlayTimeToChange={setPlayTimeTo}
            disabled={uploading}
          />

          {showWebpageOptions && (
            <WebpageSection
              refreshInterval={refreshInterval}
              onRefreshIntervalChange={setRefreshInterval}
              nocache={nocache}
              onNocacheChange={setNocache}
              interactive={interactive}
              onInteractiveChange={setInteractive}
              idleTimeout={idleTimeout}
              onIdleTimeoutChange={setIdleTimeout}
              allowedSites={allowedSites}
              onAllowedSitesChange={setAllowedSites}
              touchHome={touchHome}
              onTouchHomeChange={setTouchHome}
              disabled={uploading}
            />
          )}

          <div className="modal-card__footer">
            <button type="button" className="app-btn app-btn--ghost" onClick={onClose} disabled={uploading}>
              Cancel
            </button>
            <button type="submit" className="app-btn app-btn--primary" disabled={uploading}>
              {uploading
                ? (uploadProgress < 100 ? `Uploading ${uploadProgress}%` : 'Saving...')
                : isEdit ? 'Save changes' : 'Add asset'
              }
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
