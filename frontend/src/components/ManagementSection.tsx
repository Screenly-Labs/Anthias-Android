import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api'
import { useToastStore } from '../store/toastStore'
import { MANAGEMENT_KEY } from '../queries/management'
import { AUTH_KEY } from '../queries/auth'


/** Settings → Multi-screen management: join a controller, or wait for its approval. */
export function ManagementSection() {
  const { push } = useToastStore()
  const queryClient = useQueryClient()
  const [joinInfo, setJoinInfo] = useState('')
  const [screenHost, setScreenHost] = useState('')
  const [advanced, setAdvanced] = useState(false)
  const [busy, setBusy] = useState(false)

  const { data: auth } = useQuery({ queryKey: AUTH_KEY, queryFn: api.auth.status })
  const { data } = useQuery({
    queryKey: MANAGEMENT_KEY,
    queryFn: api.management.get,
    // While waiting for approval, notice it promptly.
    refetchInterval: q => (q.state.data?.state === 'pending' ? 3000 : false),
  })

  async function join() {
    setBusy(true)
    try {
      const state = await api.management.join(joinInfo, screenHost)
      queryClient.setQueryData(MANAGEMENT_KEY, state)
      setJoinInfo('')
      push('Asked to join. Approve this screen on the controller.', 'success')
    } catch (err) {
      push(err instanceof Error ? err.message : 'Could not join', 'error')
    } finally {
      setBusy(false)
    }
  }

  async function cancel() {
    setBusy(true)
    try {
      queryClient.setQueryData(MANAGEMENT_KEY, await api.management.leave())
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="settings-section" style={{ color: 'var(--color-text)' }}>
      <h2 className="settings-section__title">Multi-screen management</h2>

      {data?.state === 'pending' ? (
        <div className="flex flex-col gap-3">
          <p className="text-sm">
            Waiting for approval by <strong>{data.controller_name}</strong>. On the controller's
            <strong> Screens</strong> page, make sure the check code matches, then approve.
          </p>
          <div className="text-3xl font-black tracking-widest" aria-label="Check code">{data.check_code}</div>
          <p className="form-hint">
            The request expires after 24 hours if nobody approves it. The controller reaches this screen on
            port {data.port}.
          </p>
          <div>
            <button type="button" className="app-btn app-btn--ghost" onClick={cancel} disabled={busy}>
              Cancel request
            </button>
          </div>
        </div>
      ) : (
        <div className="flex flex-col gap-3">
          <div className="form-group">
            <label className="form-label">Join a controller</label>
            <textarea
              className="app-input font-mono text-xs"
              rows={3}
              placeholder="anthias-join:…"
              value={joinInfo}
              onChange={e => setJoinInfo(e.target.value)}
              disabled={busy}
            />
            {auth && !auth.enabled && (
              <p className="form-hint" role="alert">Turn on <strong>Require sign-in</strong> above first: a controller can only manage a screen that needs a sign-in.</p>
            )}
            <p className="form-hint">
              Paste the join information from the controller's <strong>Screens</strong> page. The controller must
              be able to reach this screen on port {data?.port ?? 8443}. If another app (Google Cast, on many TV
              boxes) holds that port when you join, the screen uses the next free one, up to 8452.
            </p>
          </div>
          <button type="button" className="text-left text-sm underline w-fit" onClick={() => setAdvanced(v => !v)}>
            {advanced ? 'Hide advanced' : 'Advanced'}
          </button>
          {advanced && (
            <div className="form-group">
              <label className="form-label">This screen's address (optional)</label>
              <input
                type="text"
                className="app-input"
                placeholder="192.168.1.20 or screen.example.lan"
                value={screenHost}
                onChange={e => setScreenHost(e.target.value)}
                disabled={busy}
              />
              <p className="form-hint">Only needed when the controller can't reach this screen at the address it connects from.</p>
            </div>
          )}
          <div>
            <button type="button" className="app-btn app-btn--primary" onClick={join} disabled={busy || !joinInfo.trim()}>
              {busy ? 'Joining…' : 'Join controller'}
            </button>
          </div>
        </div>
      )}
    </div>
  )
}
