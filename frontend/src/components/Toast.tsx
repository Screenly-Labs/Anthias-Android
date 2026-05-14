import { useToastStore } from '../store/toastStore'

export function ToastStack() {
  const { toasts, dismiss } = useToastStore()

  return (
    <div className="app-toast-stack">
      {toasts.map(t => (
        <div
          key={t.id}
          className={`app-toast app-toast--${t.kind}`}
          role="alert"
          onClick={() => dismiss(t.id)}
        >
          <span>{t.message}</span>
          <button
            className="app-toast__close"
            aria-label="Dismiss"
            onClick={e => { e.stopPropagation(); dismiss(t.id) }}
          >
            ✕
          </button>
        </div>
      ))}
    </div>
  )
}
