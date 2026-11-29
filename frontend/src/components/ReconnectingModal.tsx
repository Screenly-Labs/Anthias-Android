import { useEffect, useRef, useState } from 'react'
import { useSocketStore } from '../store/socketStore'

const MIN_VISIBLE_MS = 1_000

export function ReconnectingModal() {
  const { status, retries } = useSocketStore()
  const connected = status === 'connected'
  const [hidden, setHidden] = useState(connected)
  const [prevConnected, setPrevConnected] = useState(connected)
  const shownAtRef = useRef<number | null>(null)

  // Show the modal as soon as the connection drops
  if (connected !== prevConnected) {
    setPrevConnected(connected)
    if (!connected) setHidden(false)
  }

  // Once reconnected, keep it up until it has been visible for MIN_VISIBLE_MS, so it doesn't just flash
  useEffect(() => {
    if (!connected) {
      shownAtRef.current ??= Date.now()
      return
    }
    const shownAt = shownAtRef.current
    const remaining = shownAt === null ? 0 : Math.max(0, MIN_VISIBLE_MS - (Date.now() - shownAt))
    const timer = window.setTimeout(() => {
      setHidden(true)
      shownAtRef.current = null
    }, remaining)
    return () => window.clearTimeout(timer)
  }, [connected])

  if (hidden) return null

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
