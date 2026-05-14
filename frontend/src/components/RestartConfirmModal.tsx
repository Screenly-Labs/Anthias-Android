import { useModalStore } from '../store/modalStore'
import { useSystemInfoStore } from '../store/systemInfoStore'

export function RestartConfirmModal() {
  const { setShowRestartConfirm } = useModalStore()
  const { isRestarting, handleRestart } = useSystemInfoStore()

  async function onConfirm() {
    await handleRestart()
    setShowRestartConfirm(false)
  }

  return (
    <div className="modal-overlay" onClick={() => setShowRestartConfirm(false)}>
      <div className="modal-card" onClick={e => e.stopPropagation()} style={{ maxWidth: '400px' }}>
        <div className="modal-card__header">
          <h2 className="modal-card__title">Restart App?</h2>
          <button className="modal-card__close" onClick={() => setShowRestartConfirm(false)} aria-label="Close">✕</button>
        </div>
        <div className="modal-card__body">
          <p>
            This will completely restart the Anthias application and all background services.
            The screen may go black for a few seconds.
          </p>
        </div>
        <div className="modal-card__footer flex gap-3">
          <button className="app-btn flex-1" onClick={() => setShowRestartConfirm(false)} disabled={isRestarting}>Cancel</button>
          <button className="app-btn app-btn--danger flex-1" onClick={onConfirm} disabled={isRestarting}>
            {isRestarting ? 'Restarting…' : 'Restart Now'}
          </button>
        </div>
      </div>
    </div>
  )
}
