import type { PlaybackError } from '../types'

interface ErrorDetailModalProps {
  error: PlaybackError
  onClose: () => void
}

export function ErrorDetailModal({ error, onClose }: ErrorDetailModalProps) {
  return (
    <div className="modal-overlay" onClick={onClose}>
      <div className="modal-card" onClick={e => e.stopPropagation()}>
        <div className="modal-card__header">
          <h2 className="modal-card__title">Playback Error</h2>
          <button className="modal-card__close" onClick={onClose} aria-label="Close">✕</button>
        </div>
        <div className="modal-card__body">
          <div className="mb-4">
            <label className="form-label">Asset</label>
            <div className="font-bold">{error.assetName || error.assetId}</div>
          </div>
          <div className="mb-4">
            <label className="form-label">Time</label>
            <div className="text-sm">{new Date(error.timestamp).toLocaleString()}</div>
          </div>
          <div>
            <label className="form-label">Error Details</label>
            <div className="p-3 bg-red-50 text-red-900 rounded border border-red-200 font-mono text-sm break-words whitespace-pre-wrap">
              {error.errorMessage}
            </div>
          </div>
        </div>
        <div className="modal-card__footer">
          <button className="app-btn app-btn--primary" onClick={onClose}>Close</button>
        </div>
      </div>
    </div>
  )
}
