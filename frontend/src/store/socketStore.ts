import { create } from 'zustand'

export type SocketStatus = 'connected' | 'reconnecting' | 'disconnected'

interface SocketStore {
  status: SocketStatus
  retries: number
  lastUpdate: number
  nowPlayingId: string | null
  preloadingId: string | null
}

export const useSocketStore = create<SocketStore>(() => ({
  status: 'reconnecting',
  retries: 0,
  lastUpdate: 0,
  nowPlayingId: null,
  preloadingId: null,
}))
