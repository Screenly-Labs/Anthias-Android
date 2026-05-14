import { useEffect } from 'react'
import { useQuery } from '@tanstack/react-query'
import { api } from '../api'
import { useSocketStore } from '../store/socketStore'

export function usePageTitle(page: string) {
  const connected = useSocketStore(s => s.status === 'connected')
  const { data: settings } = useQuery({
    queryKey: ['device', 'settings'],
    queryFn: api.device.getSettings,
    enabled: connected,
  })

  const deviceName = settings?.player_name
  const suffix =
    deviceName && deviceName !== 'Anthias'
      ? `${deviceName} - Anthias`
      : 'Anthias'

  useEffect(() => {
    document.title = `${page} - ${suffix}`
    return () => { document.title = 'Anthias' }
  }, [page, suffix])
}
