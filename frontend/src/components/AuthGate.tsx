import type { ReactNode } from 'react'
import { useEffect, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api, UNAUTHORIZED_EVENT } from '../api'
import { AUTH_KEY } from '../queries/auth'

/** With sign-in on, nothing but the sign-in form until the browser has a session. */
export function AuthGate({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const { data, isLoading } = useQuery({ queryKey: AUTH_KEY, queryFn: api.auth.status })

  useEffect(() => {
    const onUnauthorized = () => queryClient.invalidateQueries({ queryKey: AUTH_KEY })
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized)
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized)
  }, [queryClient])

  if (isLoading) return null
  if (data && !data.authenticated) return <SignIn />
  return <>{children}</>
}

function SignIn() {
  const queryClient = useQueryClient()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError('')
    try {
      queryClient.setQueryData(AUTH_KEY, await api.auth.login(username, password))
      queryClient.invalidateQueries()
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Sign-in failed')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="min-h-screen flex items-center justify-center p-6">
      <form onSubmit={submit} className="settings-section max-w-sm w-full flex flex-col gap-4" style={{ color: 'var(--color-text)' }}>
        <img src="/anthias-logo.svg" alt="Anthias" style={{ height: '1.75rem', width: 'fit-content' }} />
        <h1 className="text-xl font-bold">Sign in</h1>
        <div className="form-group">
          <label className="form-label" htmlFor="username">Username</label>
          <input id="username" className="app-input" autoComplete="username" value={username} onChange={e => setUsername(e.target.value)} autoFocus />
        </div>
        <div className="form-group">
          <label className="form-label" htmlFor="password">Password</label>
          <input id="password" type="password" className="app-input" autoComplete="current-password" value={password} onChange={e => setPassword(e.target.value)} />
        </div>
        {error && <p className="text-sm" role="alert" style={{ color: 'var(--color-danger, #dc3545)' }}>{error}</p>}
        <button type="submit" className="app-btn app-btn--primary" disabled={busy || !username || !password}>
          {busy ? 'Signing in…' : 'Sign in'}
        </button>
      </form>
    </div>
  )
}
