import { useModalStore } from '../store/modalStore'

export function StayOnTopHelpModal() {
  const { setShowHelp } = useModalStore()
  const close = () => setShowHelp(false)

  return (
    <div className="modal-overlay" onClick={close}>
      <div className="modal-card" onClick={e => e.stopPropagation()} style={{ maxWidth: '500px' }}>
        <div className="modal-card__header">
          <h2 className="modal-card__title">Stay on Top Service</h2>
          <button className="modal-card__close" onClick={close} aria-label="Close">✕</button>
        </div>
        <div className="modal-card__body">
          <p className="mb-4">
            The <strong>Stay on Top</strong> service ensures that Anthias remains the active application on your screen.
            If another app (like a system update or launcher) tries to take focus, Anthias will automatically bring itself back to the front.
          </p>
          <h3 className="font-bold mb-2">How it works:</h3>
          <ul className="list-disc pl-5 mb-4 text-sm flex flex-col gap-1">
            <li>Runs as a background service on the device.</li>
            <li>Checks if Anthias is visible at regular intervals.</li>
            <li>If the app is obscured, it triggers a "Bring to Front" action.</li>
          </ul>
          <h3 className="font-bold mb-2">How to set up:</h3>
          <ol className="list-decimal pl-5 text-sm flex flex-col gap-1">
            <li>Go to Android <strong>Settings</strong> on your device.</li>
            <li>Navigate to <strong>Apps</strong> &gt; <strong>Special app access</strong>.</li>
            <li>Select <strong>Display over other apps</strong>.</li>
            <li>Find <strong>Anthias</strong> in the list and enable the permission.</li>
            <li>The service will start automatically once granted.</li>
          </ol>
        </div>
        <div className="modal-card__footer">
          <button className="app-btn app-btn--primary w-full" onClick={close}>Got it</button>
        </div>
      </div>
    </div>
  )
}
