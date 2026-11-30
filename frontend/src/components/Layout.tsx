import { NavLink } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api'
import { AUTH_KEY } from '../queries/auth'
import { AssetForm } from './AssetForm'
import { ErrorDetailModal } from './ErrorDetailModal'
import { PreviewModal } from './PreviewModal'
import { ReconnectingModal } from './ReconnectingModal'
import { RestartConfirmModal } from './RestartConfirmModal'
import { StayOnTopHelpModal } from './StayOnTopHelpModal'
import { ToastStack } from './Toast'
import { useToastStore } from '../store/toastStore'
import { useAssetsStore } from '../store/assetsStore'
import { useModalStore } from '../store/modalStore'
import { ASSETS_KEY } from '../queries/assets'

function Modals() {
  const { push } = useToastStore()
  const { defaultDuration } = useAssetsStore()
  const { addOpen, editAsset, previewAsset, selectedError, showHelp, showRestartConfirm, setAddOpen, setEditAsset, setPreviewAsset, setSelectedError } = useModalStore()
  const queryClient = useQueryClient()

  function onSaved() {
    push('Asset saved', 'success')
    setAddOpen(false)
    setEditAsset(null)
    queryClient.invalidateQueries({ queryKey: ASSETS_KEY })
  }

  return (
    <>
      {addOpen && (
        <AssetForm
          defaultDuration={defaultDuration}
          onClose={() => setAddOpen(false)}
          onSaved={onSaved}
          onError={msg => push(msg, 'error')}
        />
      )}

      {editAsset && (
        <AssetForm
          asset={editAsset}
          defaultDuration={defaultDuration}
          onClose={() => setEditAsset(null)}
          onSaved={onSaved}
          onError={msg => push(msg, 'error')}
        />
      )}

      {previewAsset && (
        <PreviewModal asset={previewAsset} onClose={() => setPreviewAsset(null)} />
      )}

      {selectedError && (
        <ErrorDetailModal error={selectedError} onClose={() => setSelectedError(null)} />
      )}

      {showHelp && <StayOnTopHelpModal />}
      {showRestartConfirm && <RestartConfirmModal />}
    </>
  )
}

function SignOut() {
  const queryClient = useQueryClient()
  const { data } = useQuery({ queryKey: AUTH_KEY, queryFn: api.auth.status })
  if (!data?.enabled) return null
  return (
    <button
      type="button"
      className="nav-link"
      style={{ background: 'none', border: 'none', cursor: 'pointer' }}
      onClick={async () => {
        queryClient.setQueryData(AUTH_KEY, await api.auth.logout())
      }}
    >
      Sign out
    </button>
  )
}

export function Layout({ children }: { children: React.ReactNode }) {
  return (
    <div className="min-h-screen flex flex-col" style={{ background: 'var(--color-bg)' }}>
      <nav className="app-nav">
        <div className="app-nav-inner">
          <NavLink to="/" className="app-nav-brand" style={{ display: 'flex', alignItems: 'center' }}>
            <img src="/anthias-logo.svg" alt="Anthias Logo" style={{ height: '1.5rem' }} />
          </NavLink>
          <div className="app-nav-links">
            <NavLink to="/" end className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}>
              Schedule
            </NavLink>
            <NavLink to="/settings" className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}>
              Settings
            </NavLink>
            <NavLink to="/system-info" className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}>
              System Info
            </NavLink>
            <SignOut />
          </div>
        </div>
      </nav>

      <main className="flex-1 max-w-5xl mx-auto w-full px-4 py-6">
        {children}
      </main>

      <ToastStack />
      <ReconnectingModal />
      <Modals />
    </div>
  )
}
