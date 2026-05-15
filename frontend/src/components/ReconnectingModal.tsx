import { useEffect, useRef, useState } from 'react'
import { useSocketStore } from '../store/socketStore'

const MIN_VISIBLE_MS = 1_000

export function ReconnectingModal() {
  const { status, retries } = useSocketStore()
  const [visible, setVisible] = useState(status !== 'connected')
  const shownAtRef = useRef<number | null>(status !== 'connected' ? Date.now() : null)
  const timerRef = useRef<number | null>(null)

  useEffect(() => {
    if (timerRef.current) window.clearTimeout(timerRef.current)

    if (status !== 'connected') {
      if (!shownAtRef.current) shownAtRef.current = Date.now()
      setVisible(true)
    } else {
      const elapsed = shownAtRef.current ? Date.now() - shownAtRef.current : MIN_VISIBLE_MS
      const remaining = Math.max(0, MIN_VISIBLE_MS - elapsed)
      timerRef.current = window.setTimeout(() => {
        setVisible(false)
        shownAtRef.current = null
      }, remaining)
    }

    return () => { if (timerRef.current) window.clearTimeout(timerRef.current) }
  }, [status])

  if (!visible) return null

  return (
    <div className="modal-overlay" style={{ zIndex: 9999 }}>
      <div className="modal-card modal-card--sm text-center">
        <div className="modal-card__body py-10">
          <div className="mb-4 text-4xl animate-pulse">🔌</div>
          <h2 className="text-xl font-bold mb-2">Connecting to player...</h2>
          <p className="text-sm" style={{ color: 'var(--color-text-muted)' }}>
            The connection to your Anthias player was lost.
          </p>
          <div className="mt-6 flex items-center justify-center gap-2">
            <div className="w-2 h-2 rounded-full bg-accent animate-bounce" />
            <div className="w-2 h-2 rounded-full bg-accent animate-bounce [animation-delay:-0.15s]" />
            <div className="w-2 h-2 rounded-full bg-accent animate-bounce [animation-delay:-0.3s]" />
          </div>
          {retries > 0 && (
            <p className="mt-4 text-xs font-mono" style={{ color: 'var(--color-text-faint)' }}>
              Retry attempt: {retries}
            </p>
          )}
        </div>
      </div>
    </div>
  )
}
