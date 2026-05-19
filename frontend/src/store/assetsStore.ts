import { create } from 'zustand'

interface AssetsStore {
  defaultDuration: number
}

export const useAssetsStore = create<AssetsStore>(() => ({
  defaultDuration: 10,
}))
