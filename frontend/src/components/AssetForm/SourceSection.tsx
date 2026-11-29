import { useRef } from 'react'
import type { SourceType } from './index'

const STREAM_TYPES = [
  { label: 'Detect from the URL', value: 'streaming' },
  { label: 'HLS (.m3u8)', value: 'application/x-mpegURL' },
  { label: 'RTSP (rtsp://)', value: 'application/x-rtsp' },
  { label: 'DASH (.mpd)', value: 'application/dash+xml' },
  { label: 'Smooth Streaming', value: 'application/vnd.ms-sstr+xml' },
]

interface Props {
  sourceType: SourceType
  onSourceTypeChange: (t: SourceType) => void
  file: File | null
  onFileSelect: (f: File, suggestedName: string) => void
  url: string
  onUrlChange: (url: string) => void
  streamType: string
  onStreamTypeChange: (t: string) => void
  disabled: boolean
}

export function SourceSection({
  sourceType, onSourceTypeChange,
  file, onFileSelect,
  url, onUrlChange,
  streamType, onStreamTypeChange,
  disabled,
}: Props) {
  const dropRef = useRef<HTMLDivElement>(null)

  function handleDrop(e: React.DragEvent) {
    e.preventDefault()
    if (disabled) return
    const f = e.dataTransfer.files[0]
    if (f) onFileSelect(f, f.name.replace(/\.[^.]+$/, ''))
  }

  return (
    <div className="form-group">
      <div className="app-tabs mb-3">
        <button type="button" className={`app-tab ${sourceType === 'file' ? 'app-tab--active' : ''}`} onClick={() => onSourceTypeChange('file')} disabled={disabled}>
          File Upload
        </button>
        <button type="button" className={`app-tab ${sourceType === 'url' ? 'app-tab--active' : ''}`} onClick={() => onSourceTypeChange('url')} disabled={disabled}>
          URL / Webpage
        </button>
        <button type="button" className={`app-tab ${sourceType === 'stream' ? 'app-tab--active' : ''}`} onClick={() => onSourceTypeChange('stream')} disabled={disabled}>
          Stream
        </button>
      </div>

      <div key={sourceType} className="tab-content">
        {sourceType === 'file' ? (
          <div
            ref={dropRef}
            className={`upload-dropzone ${file ? 'upload-dropzone--has-file' : ''}`}
            onDragOver={e => e.preventDefault()}
            onDrop={handleDrop}
            onClick={() => !disabled && document.getElementById('file-input')?.click()}
          >
            <input
              id="file-input"
              type="file"
              accept="image/*,video/*"
              className="hidden"
              onChange={e => {
                const f = e.target.files?.[0]
                if (f) onFileSelect(f, f.name.replace(/\.[^.]+$/, ''))
              }}
              disabled={disabled}
            />
            {file
              ? <span className="upload-dropzone__filename">{file.name}</span>
              : <span className="upload-dropzone__hint">{disabled ? 'The file of an asset can\'t be replaced; add a new asset instead' : 'Drop a file here or tap to browse'}</span>
            }
          </div>
        ) : (
          <div className="flex flex-col gap-3">
            <input
              type="text"
              className="app-input"
              placeholder={sourceType === 'stream' ? 'rtsp://... or https://...' : 'https://example.com'}
              value={url ?? ''}
              onChange={e => onUrlChange(e.target.value)}
              required
              disabled={disabled}
            />
            {sourceType === 'stream' && (
              <div className="form-group">
                <label className="form-label">Stream Type</label>
                <select className="app-input" value={streamType ?? ''} onChange={e => onStreamTypeChange(e.target.value)} disabled={disabled}>
                  {STREAM_TYPES.map(t => (
                    <option key={t.value} value={t.value}>{t.label}</option>
                  ))}
                </select>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  )
}
