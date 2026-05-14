import { useEffect } from 'react'
import type { Asset } from '../types'
import { getAssetUrl, mimeCategory } from '../utils'

interface Props {
  asset: Asset
  onClose: () => void
}

export function PreviewModal({ asset, onClose }: Props) {
  const cat = mimeCategory(asset.mimetype)

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose() }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [onClose])

  const assetUrl = getAssetUrl(asset)

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div
        className="modal-card modal-card--wide"
        onClick={e => e.stopPropagation()}
        style={{ maxWidth: '80vw' }}
      >
        <div className="modal-card__header">
          <h2 className="modal-card__title">{asset.name ?? 'Preview'}</h2>
          <button className="modal-card__close" onClick={onClose} aria-label="Close">✕</button>
        </div>

        <div className="modal-card__body flex items-center justify-center" style={{ minHeight: '40vh' }}>
          {cat === 'image' && (
            <img
              src={assetUrl}
              alt={asset.name ?? ''}
              className="max-w-full h-[60vh] rounded object-contain"
            />
          )}
          {cat === 'video' && (
            <video
              src={assetUrl}
              controls
              className="max-w-full h-[60vh] rounded"
            />
          )}
          {cat === 'webpage' && (
            <div className="text-center" style={{ color: 'var(--color-text-muted)' }}>
              <p className="mb-2 text-sm">URL preview</p>
              {assetUrl && (assetUrl.startsWith('http://') || assetUrl.startsWith('https://')) ? (
                <a
                  href={assetUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="app-btn app-btn--ghost"
                  title={assetUrl}
                >
                  Open {assetUrl.length > 60 ? `${assetUrl.slice(0, 60)}…` : assetUrl}
                </a>
              ) : (
                <span className="app-btn app-btn--ghost" style={{ opacity: 0.4, cursor: 'default' }}>
                  {assetUrl ?? '—'}
                </span>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
