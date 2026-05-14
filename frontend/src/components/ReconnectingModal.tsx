import { useSocketStore } from '../store/socketStore'

export function ReconnectingModal() {
  const { status, retries } = useSocketStore()

  if (status === 'connected') return null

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
