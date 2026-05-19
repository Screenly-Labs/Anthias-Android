import { useEffect } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api'
import { AssetList } from '../components/AssetList'
import { PlaybackErrors } from '../components/PlaybackErrors'
import { useSocketStore } from '../store/socketStore'
import { useAssetsStore } from '../store/assetsStore'
import { useModalStore } from '../store/modalStore'
import { useSystemInfoStore } from '../store/systemInfoStore'
import { useAssetsData, ASSETS_KEY } from '../queries/assets'
import { usePageTitle } from '../hooks/usePageTitle'

export default function Home() {
  usePageTitle('Home')
  const { status, lastUpdate } = useSocketStore()
  const { info, loadInfo } = useSystemInfoStore()
  const { setSelectedError, setAddOpen } = useModalStore()
  const queryClient = useQueryClient()

  const { data, isLoading } = useAssetsData()

  const { data: settings } = useQuery({
    queryKey: ['device', 'settings'],
    queryFn: api.device.getSettings,
    enabled: status === 'connected',
  })

  const { data: updateInfo } = useQuery({
    queryKey: ['app', 'update-check'],
    queryFn: api.app.getUpdateInfo,
    enabled: status === 'connected',
    staleTime: 60 * 60 * 1000,
  })

  useEffect(() => {
    if (settings) useAssetsStore.setState({ defaultDuration: settings.default_duration })
  }, [settings])

  useEffect(() => {
    if (status === 'connected') loadInfo()
  }, [status, loadInfo])

  useEffect(() => {
    if (lastUpdate > 0) queryClient.invalidateQueries({ queryKey: ASSETS_KEY })
  }, [lastUpdate, queryClient])

  return (
    <div>
      {updateInfo?.update_available && (
        <div className="mb-6 flex items-center gap-3 rounded-lg border border-blue-500/30 bg-blue-500/10 px-4 py-3 text-sm text-blue-300">
          <svg xmlns="http://www.w3.org/2000/svg" className="size-4 shrink-0" viewBox="0 0 20 20" fill="currentColor">
            <path fillRule="evenodd" d="M18 10a8 8 0 11-16 0 8 8 0 0116 0zm-7-4a1 1 0 11-2 0 1 1 0 012 0zM9 9a1 1 0 000 2v3a1 1 0 001 1h1a1 1 0 100-2v-3a1 1 0 00-1-1H9z" clipRule="evenodd" />
          </svg>
          <span>
            A newer version <span className="font-semibold text-blue-200">{updateInfo.latest_version}</span> is available — you are on <span className="font-semibold text-blue-200">{updateInfo.current_version}</span>. Please update.
          </span>
        </div>
      )}

      <div className="mb-8">
        <div className="flex flex-col gap-1">
          <div className="flex items-baseline gap-3">
            <h1 className="text-3xl font-black text-white">
              {settings?.player_name || 'Anthias'}
            </h1>
            {info && (
              <span className="text-sm font-medium text-(--color-text-muted) bg-white/5 px-2 py-0.5 rounded">
                {info.device_manufacturer} {info.device_model}
              </span>
            )}
          </div>
        </div>
      </div>

      <div className="flex items-center justify-between mb-6">
        <h2 className="text-xl font-bold text-white">
          Schedule Overview
        </h2>
        <button type="button" className="app-btn app-btn--primary" onClick={() => setAddOpen(true)}>
          + Add Asset
        </button>
      </div>

      <AssetList />

      {!isLoading && <PlaybackErrors errors={data?.errors ?? []} onSelect={setSelectedError} />}
    </div>
  )
}
