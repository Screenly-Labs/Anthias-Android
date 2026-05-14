import { useEffect, useState } from 'react'
import { api } from '../../api'
import type { Asset, AssetRequest } from '../../types'
import { mimeCategory } from '../../utils'
import { SourceSection } from './SourceSection'
import { ScheduleSection } from './ScheduleSection'
import { WebpageSection } from './WebpageSection'

export type SourceType = 'file' | 'url' | 'stream'

interface Props {
  asset?: Asset | null
  defaultDuration: number
  onClose: () => void
  onSaved: () => void
  onError: (msg: string) => void
}

function toDateInput(iso: string | null | undefined): string {
  if (!iso) return ''
  return iso.slice(0, 10)
}

function toIso(dateInput: string): string | null {
  if (!dateInput) return null
  return `${dateInput}T00:00:00.000Z`
}

function getInitialSourceType(asset?: Asset | null): SourceType {
  if (!asset?.uri) return 'file'
  if (asset.mimetype?.includes('mpegURL') || asset.mimetype?.includes('rtsp') || asset.mimetype?.includes('dash') || asset.mimetype?.includes('ms-sstr')) return 'stream'
  if (asset.uri.startsWith('rtsp://')) return 'stream'
  if (asset.uri.startsWith('http://') || asset.uri.startsWith('https://')) return 'url'
  return 'file'
}

export function AssetForm({ asset, defaultDuration, onClose, onSaved, onError }: Props) {
  const isEdit = !!asset

  const [sourceType, setSourceType] = useState<SourceType>(() => getInitialSourceType(asset))
  const [file, setFile] = useState<File | null>(null)
  const [url, setUrl] = useState(asset?.uri ?? '')
  const [streamType, setStreamType] = useState(asset?.mimetype ?? 'application/x-mpegURL')
  const [name, setName] = useState(asset?.name ?? '')
  const [duration, setDuration] = useState(asset?.duration != null ? String(asset.duration / 1000) : '')
  const [detectedDefaultMs, setDetectedDefaultMs] = useState<number | null>(asset?.default_duration ?? null)
  const [startDate, setStartDate] = useState(toDateInput(asset?.start_date))
  const [endDate, setEndDate] = useState(toDateInput(asset?.end_date))
  const [playDays, setPlayDays] = useState<number[]>(asset?.play_days ?? [0, 1, 2, 3, 4, 5, 6])
  const [playTimeFrom, setPlayTimeFrom] = useState(asset?.play_time_from ?? '')
  const [playTimeTo, setPlayTimeTo] = useState(asset?.play_time_to ?? '')
  const [nocache, setNocache] = useState(asset?.nocache ?? false)
  const [refreshInterval, setRefreshInterval] = useState(String(asset?.refresh_interval_s ?? ''))
  const [width, setWidth] = useState<number | null>(asset?.width ?? null)
  const [height, setHeight] = useState<number | null>(asset?.height ?? null)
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

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault()

    let uri = url
    let mimetype = 'text/html'
    let uploadedWidth: number | null = null
    let uploadedHeight: number | null = null
    let uploadedDefaultDurationMs: number | null = null

    if (!isEdit || (isEdit && sourceType === 'file' && file)) {
      if (sourceType === 'file') {
        if (!file) { onError('Please select a file'); return }
        setUploading(true)
        setUploadProgress(0)
        try {
          const resp = await api.fileAsset.upload(file, (pct) => setUploadProgress(pct))
          uri = resp.uri
          mimetype = resp.mimetype || 'application/octet-stream'
          uploadedWidth = resp.width ?? null
          uploadedHeight = resp.height ?? null
          uploadedDefaultDurationMs = resp.default_duration ?? null
          setWidth(uploadedWidth)
          setHeight(uploadedHeight)
          setDetectedDefaultMs(uploadedDefaultDurationMs)
        } catch (err) {
          onError(err instanceof Error ? err.message : 'Upload failed')
          setUploading(false)
          return
        }
      } else if (sourceType === 'stream') {
        if (!url) { onError('Please enter a stream URL'); return }
        uri = url
        mimetype = streamType
      } else {
        if (!url) { onError('Please enter a URL'); return }
        uri = url
        mimetype = 'text/html'
      }
    } else {
      uri = asset!.uri ?? ''
      mimetype = sourceType === 'stream' ? streamType : (asset!.mimetype ?? 'text/html')
    }

    if (startDate && endDate && startDate > endDate) {
      onError('Start date must not be after end date')
      return
    }

    const durationMs = duration !== '' ? Math.round(parseFloat(duration) * 1000) : null
    const allDaysSelected = playDays.length === 7

    const payload: AssetRequest = {
      name: name || uri.split('/').pop() || 'Asset',
      uri,
      mimetype,
      duration: durationMs,
      default_duration: uploadedDefaultDurationMs ?? detectedDefaultMs ?? asset?.default_duration ?? (defaultDuration * 1000),
      is_enabled: asset?.is_enabled ?? true,
      start_date: toIso(startDate),
      end_date: toIso(endDate),
      play_days: allDaysSelected ? null : playDays,
      play_time_from: playTimeFrom || null,
      play_time_to: playTimeTo || null,
      nocache,
      refresh_interval_s: refreshInterval ? parseInt(refreshInterval) : null,
      width: uploadedWidth ?? width,
      height: uploadedHeight ?? height,
    }

    try {
      if (isEdit) {
        await api.assets.update(asset!.asset_id, payload)
      } else {
        await api.assets.create(payload)
      }
      onSaved()
    } catch (err) {
      onError(err instanceof Error ? err.message : 'Save failed')
      setUploading(false)
    }
  }

  const cat = isEdit ? mimeCategory(asset?.mimetype) : sourceType === 'url' ? 'webpage' : sourceType === 'stream' ? 'video' : 'image'
  const showWebpageOptions = cat === 'webpage' || (sourceType === 'url' && !isEdit)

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
            disabled={uploading}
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
              step="any"
              placeholder={detectedDefaultMs != null ? String(detectedDefaultMs / 1000) : String(defaultDuration)}
              value={duration}
              onChange={e => setDuration(e.target.value)}
              disabled={uploading}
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
