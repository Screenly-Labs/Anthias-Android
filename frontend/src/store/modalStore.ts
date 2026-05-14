import { create } from 'zustand'
import type { Asset, PlaybackError } from '../types'

interface ModalStore {
  addOpen: boolean
  editAsset: Asset | null
  previewAsset: Asset | null
  selectedError: PlaybackError | null
  showHelp: boolean
  showRestartConfirm: boolean

  setAddOpen: (v: boolean) => void
  setEditAsset: (a: Asset | null) => void
  setPreviewAsset: (a: Asset | null) => void
  setSelectedError: (e: PlaybackError | null) => void
  setShowHelp: (v: boolean) => void
  setShowRestartConfirm: (v: boolean) => void
}

export const useModalStore = create<ModalStore>((set) => ({
  addOpen: false,
  editAsset: null,
  previewAsset: null,
  selectedError: null,
  showHelp: false,
  showRestartConfirm: false,

  setAddOpen: (addOpen) => set({ addOpen }),
  setEditAsset: (editAsset) => set({ editAsset }),
  setPreviewAsset: (previewAsset) => set({ previewAsset }),
  setSelectedError: (selectedError) => set({ selectedError }),
  setShowHelp: (showHelp) => set({ showHelp }),
  setShowRestartConfirm: (showRestartConfirm) => set({ showRestartConfirm }),
}))
