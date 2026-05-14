import { useEffect } from 'react'
import type { Asset } from '../types'

interface DeleteConfirmProps {
  asset: Asset
  onConfirm: () => void
  onCancel: () => void
}

export function DeleteConfirm({ asset, onConfirm, onCancel }: DeleteConfirmProps) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onCancel() }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [onCancel])

  return (
    <div className="modal-overlay" onClick={onCancel}>
      <div className="modal-card modal-card--sm" onClick={e => e.stopPropagation()}>
        <div className="modal-card__header">
          <h2 className="modal-card__title">Delete asset</h2>
          <button className="modal-card__close" onClick={onCancel} aria-label="Close">✕</button>
        </div>
        <div className="modal-card__body">
          <p style={{ color: 'var(--color-text-muted)' }}>
            Are you sure you want to delete <strong style={{ color: 'var(--color-text)' }}>{asset.name ?? asset.asset_id}</strong>?
            This cannot be undone.
          </p>
        </div>
        <div className="modal-card__footer">
          <button className="app-btn app-btn--ghost" onClick={onCancel}>Cancel</button>
          <button className="app-btn app-btn--danger" onClick={onConfirm}>Delete</button>
        </div>
      </div>
    </div>
  )
}
