import {
  DndContext,
  KeyboardSensor,
  PointerSensor,
  closestCenter,
  useSensor,
  useSensors,
  type DragEndEvent,
} from '@dnd-kit/core'
import {
  SortableContext,
  arrayMove,
  sortableKeyboardCoordinates,
  verticalListSortingStrategy,
} from '@dnd-kit/sortable'
import { useRef } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { api } from '../api'
import { useToastStore } from '../store/toastStore'
import { useModalStore } from '../store/modalStore'
import { useAssetsData, ASSETS_KEY, type AssetsData } from '../queries/assets'
import { AssetRow } from './AssetRow'
import type { Asset } from '../types'

export function AssetList() {
  const { push } = useToastStore()
  const { setAddOpen } = useModalStore()
  const queryClient = useQueryClient()

  const { data, isLoading } = useAssetsData()
  const assets = data?.assets ?? []

  const sensors = useSensors(
    useSensor(PointerSensor),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  )

  const pendingOrder = useRef<Asset[] | null>(null)

  const reorderMutation = useMutation({
    mutationFn: (reordered: Asset[]) => api.assets.reorder(reordered.map(a => a.asset_id)),
    onMutate: async (reordered) => {
      await queryClient.cancelQueries({ queryKey: ASSETS_KEY })
      const previous = queryClient.getQueryData<AssetsData>(ASSETS_KEY)
      queryClient.setQueryData<AssetsData>(ASSETS_KEY, old => ({ ...old!, assets: reordered }))
      return { previous }
    },
    onError: (_, __, ctx) => {
      if (ctx?.previous) queryClient.setQueryData(ASSETS_KEY, ctx.previous)
      push('Failed to save order', 'error')
    },
    onSettled: () => {
      const queued = pendingOrder.current
      if (queued) {
        pendingOrder.current = null
        reorderMutation.mutate(queued)
      } else {
        queryClient.invalidateQueries({ queryKey: ASSETS_KEY })
      }
    },
  })

  function handleDragEnd(event: DragEndEvent) {
    const { active, over } = event
    if (!over || active.id === over.id) return
    const oldIndex = assets.findIndex(a => a.asset_id === active.id)
    const newIndex = assets.findIndex(a => a.asset_id === over.id)
    const reordered = arrayMove(assets, oldIndex, newIndex)
    if (reorderMutation.isPending) {
      pendingOrder.current = reordered
      queryClient.setQueryData<AssetsData>(ASSETS_KEY, old => ({ ...old!, assets: reordered }))
    } else {
      reorderMutation.mutate(reordered)
    }
  }

  if (isLoading) {
    return (
      <div className="text-center py-12 px-5">
        <p className="text-[#5e5868]">Loading…</p>
      </div>
    )
  }

  if (assets.length === 0) {
    return (
      <div className="text-center py-12 px-5">
        <div className="text-4xl text-[#5e5868]/60 mb-3">📋</div>
        <p className="text-base font-bold text-[#1f002a] m-0 mb-2">No assets yet</p>
        <p className="text-sm text-[#5e5868] m-0 mb-4">Add an image, video, or webpage to get started.</p>
        <button
          className="inline-flex items-center justify-center gap-[0.4em] py-[0.5625rem] px-4 font-[inherit] font-bold leading-[1.4] border border-transparent rounded-md bg-gradient-to-br from-[#FFED75] to-[#FFE11A] text-[#1f002a] cursor-pointer whitespace-nowrap transition-[transform,box-shadow,background-color,color,border-color] hover:shadow-[var(--shadow-md)] hover:-translate-y-px active:translate-y-0 mt-4"
          type="button"
          onClick={() => setAddOpen(true)}
        >
          Add your first asset
        </button>
      </div>
    )
  }

  const th = 'text-[0.7rem] font-bold tracking-[0.08em] uppercase px-3 py-3 border-b border-black/8 text-[#5e5868] text-left bg-[#fafafa] whitespace-nowrap'

  return (
    <div className="bg-white rounded-xl overflow-hidden mb-10 shadow-[var(--shadow-md)]">
      <DndContext sensors={sensors} collisionDetection={closestCenter} onDragEnd={handleDragEnd}>
        <SortableContext items={assets.map(a => a.asset_id)} strategy={verticalListSortingStrategy}>
          <table className="w-full border-separate border-spacing-0 table-fixed">
            <thead>
              <tr>
                <th className={`${th} w-8`} />
                <th className={`${th} w-[50px]`} />
                <th className={`${th} w-[200px]`}>Name</th>
                <th className={`${th} w-40`}>Schedule</th>
                <th className={`${th} w-28`}>Duration</th>
                <th className={`${th} w-16`}>Enabled</th>
                <th className={`${th} w-32`}></th>
              </tr>
            </thead>
            <tbody>
              {assets.map(asset => (
                <AssetRow key={asset.asset_id} asset={asset} />
              ))}
            </tbody>
          </table>
        </SortableContext>
      </DndContext>
    </div>
  )
}
