import { useEffect } from 'react'

interface Props {
  onLeave: () => void
  onStay: () => void
}

export function UnsavedChangesModal({ onLeave, onStay }: Props) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onStay() }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [onStay])

  return (
    <div className="modal-overlay" onClick={onStay}>
      <div className="modal-card modal-card--sm" onClick={e => e.stopPropagation()}>
        <div className="modal-card__header">
          <h2 className="modal-card__title">Unsaved changes</h2>
          <button type="button" className="modal-card__close" onClick={onStay} aria-label="Close">✕</button>
        </div>
        <div className="modal-card__body">
          <p style={{ color: 'var(--color-text-muted)' }}>
            You have unsaved changes. If you leave now they will be lost.
          </p>
        </div>
        <div className="modal-card__footer">
          <button type="button" className="app-btn app-btn--ghost" onClick={onStay}>Stay</button>
          <button type="button" className="app-btn app-btn--danger" onClick={onLeave}>Leave anyway</button>
        </div>
      </div>
    </div>
  )
}
