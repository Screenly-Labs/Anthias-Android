import type { ReactNode } from 'react'
import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api'
import { MANAGEMENT_KEY } from '../queries/management'

/**
 * While a controller manages this screen, its own UI is replaced by a
 * "Managed by …" page, as on Anthias: changes go through the controller.
 */
export function ManagedGate({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const [leaving, setLeaving] = useState(false)
  const [confirm, setConfirm] = useState(false)
  const { data } = useQuery({ queryKey: MANAGEMENT_KEY, queryFn: api.management.get, refetchInterval: 15000 })

  if (!data?.managed) return <>{children}</>

  async function leave() {
    setLeaving(true)
    try {
      queryClient.setQueryData(MANAGEMENT_KEY, await api.management.leave())
      queryClient.invalidateQueries()
    } finally {
      setLeaving(false)
      setConfirm(false)
    }
  }

  return (
    <div className="min-h-screen flex items-center justify-center p-6">
      <div className="settings-section max-w-lg w-full flex flex-col gap-4" style={{ color: 'var(--color-text)' }}>
        <h1 className="text-2xl font-bold">Managed by {data.controller_name}</h1>
        <p className="text-sm">
          This screen is managed by a multi-screen controller. Its content and settings are changed on the
          controller; this page is read-only.
        </p>
        <p className="form-hint">The controller reaches this screen on port {data.port}.</p>
        {data.controller_url && (
          <a className="app-btn app-btn--primary w-fit" href={data.controller_url} target="_blank" rel="noopener noreferrer">
            Open the controller
          </a>
        )}
        <hr className="opacity-20" />
        <p className="form-hint">
          If the controller is gone, take this screen back. It keeps playing what it has, and its own web
          interface comes back.
        </p>
        {confirm ? (
          <div className="flex gap-2">
            <button type="button" className="app-btn app-btn--danger" onClick={leave} disabled={leaving}>
              {leaving ? 'Leaving…' : 'Yes, leave management'}
            </button>
            <button type="button" className="app-btn app-btn--ghost" onClick={() => setConfirm(false)} disabled={leaving}>
              Cancel
            </button>
          </div>
        ) : (
          <button type="button" className="app-btn app-btn--ghost w-fit" onClick={() => setConfirm(true)}>
            Leave management
          </button>
        )}
      </div>
    </div>
  )
}
