import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api'
import { useToastStore } from '../store/toastStore'
import { AUTH_KEY } from '../queries/auth'

/** Settings → Authentication: one operator, as on Anthias. */
export function AuthSection() {
  const { push } = useToastStore()
  const queryClient = useQueryClient()
  const { data: status } = useQuery({ queryKey: AUTH_KEY, queryFn: api.auth.status })
  const enabled = !!status?.enabled
  const [wantOn, setWantOn] = useState<boolean | null>(null)
  const on = wantOn ?? enabled
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [password2, setPassword2] = useState('')
  const [current, setCurrent] = useState('')
  const [busy, setBusy] = useState(false)

  async function save() {
    setBusy(true)
    try {
      await api.auth.update({
        auth_backend: on ? 'auth_basic' : '',
        username: username || undefined,
        password: password || undefined,
        password_2: password2 || undefined,
        current_password: current || undefined,
      })
      push(on ? 'Sign-in settings saved. Sign in with the new credentials.' : 'Sign-in turned off.', 'success')
      setPassword(''); setPassword2(''); setCurrent(''); setWantOn(null)
      queryClient.invalidateQueries()
    } catch (err) {
      push(err instanceof Error ? err.message : 'Could not save', 'error')
    } finally {
      setBusy(false)
    }
  }

  const dirty = on !== enabled || !!password || (!!username && username !== status?.username)

  return (
    <div className="settings-section" style={{ color: 'var(--color-text)' }}>
      <h2 className="settings-section__title">Authentication</h2>
      <div className="form-group flex items-center justify-between">
        <div>
          <label className="form-label mb-0">Require sign-in</label>
          <p className="form-hint">
            Protects this page and the API on the network. Needed before joining a multi-screen controller.
          </p>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={on}
          aria-label="Require sign-in"
          className={`app-switch ${on ? 'app-switch--on' : ''}`}
          onClick={() => setWantOn(!on)}
        />
      </div>

      {on && (
        <>
          <div className="form-group">
            <label className="form-label">Username</label>
            <input className="app-input" autoComplete="username" placeholder={status?.username || 'operator'} value={username} onChange={e => setUsername(e.target.value)} />
          </div>
          <div className="form-group">
            <label className="form-label">{enabled ? 'New password (leave empty to keep)' : 'Password'}</label>
            <input type="password" className="app-input" autoComplete="new-password" value={password} onChange={e => setPassword(e.target.value)} />
          </div>
          <div className="form-group">
            <label className="form-label">Confirm password</label>
            <input type="password" className="app-input" autoComplete="new-password" value={password2} onChange={e => setPassword2(e.target.value)} />
            <p className="form-hint">At least 8 characters, not only digits, not the username.</p>
          </div>
        </>
      )}
      {enabled && (
        <div className="form-group">
          <label className="form-label">Current password</label>
          <input type="password" className="app-input" autoComplete="current-password" value={current} onChange={e => setCurrent(e.target.value)} />
          <p className="form-hint">Needed to change or turn off sign-in.</p>
        </div>
      )}
      <div>
        <button type="button" className="app-btn app-btn--primary" onClick={save} disabled={busy || !dirty}>
          {busy ? 'Saving…' : 'Save sign-in settings'}
        </button>
      </div>
    </div>
  )
}
