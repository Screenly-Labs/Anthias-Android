import { useQuery } from '@tanstack/react-query'
import { api } from '../api'
import { useSocketStore } from '../store/socketStore'
import type { Asset, PlaybackError } from '../types'

export interface AssetsData {
  assets: Asset[]
  errors: PlaybackError[]
}

export const ASSETS_KEY = ['assets'] as const

async function fetchAssetsData(): Promise<AssetsData> {
  const [list, errors] = await Promise.all([api.assets.list(), api.assets.getErrors()])
  return {
    assets: list.sort((a, b) => a.play_order - b.play_order),
    errors,
  }
}

export function useAssetsData() {
  const connected = useSocketStore(s => s.status === 'connected')
  return useQuery({
    queryKey: ASSETS_KEY,
    queryFn: fetchAssetsData,
    enabled: connected,
  })
}
