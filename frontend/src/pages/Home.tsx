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
