import { create } from 'zustand'
import { api } from '../api'
import { useToastStore } from './toastStore'
import type { DeviceInfo } from '../types'

interface SystemInfoStore {
  info: DeviceInfo | null
  loading: boolean
  error: boolean
  lastUpdated: Date | null
  isRestarting: boolean

  loadInfo: () => Promise<void>
  handleRestart: () => Promise<void>
}

export const useSystemInfoStore = create<SystemInfoStore>((set) => ({
  info: null,
  loading: true,
  error: false,
  lastUpdated: null,
  isRestarting: false,

  loadInfo: async () => {
    try {
      const data = await api.device.getInfo()
      set({ info: data.android, lastUpdated: new Date(), error: false })
    } catch {
      set({ error: true })
    } finally {
      set({ loading: false })
    }
  },

  handleRestart: async () => {
    const { push } = useToastStore.getState()
    set({ isRestarting: true })
    try {
      await api.app.restart()
      push('Restart signal sent. App is restarting...', 'success')
    } catch (err) {
      push(err instanceof Error ? err.message : 'Restart failed', 'error')
    } finally {
      set({ isRestarting: false })
    }
  },
}))
