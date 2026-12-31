import { CSS } from '@dnd-kit/utilities'
import { useState, type KeyboardEventHandler, type PointerEventHandler } from 'react'
import { useSortable } from '@dnd-kit/sortable'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { api } from '../api'
import { DeleteConfirm } from './DeleteConfirm'
import { useToastStore } from '../store/toastStore'
import { useSocketStore } from '../store/socketStore'
import { useModalStore } from '../store/modalStore'
import { ASSETS_KEY, type AssetsData } from '../queries/assets'
import type { Asset } from '../types'
import { buildScheduleSummary, formatDuration, getThumbnailUrl, mimeCategory } from '../utils'

function MimeIcon({ mimetype }: { mimetype: string | null | undefined }) {
  const cat = mimeCategory(mimetype)
  if (cat === 'image') return <span title="Image">🖼</span>
  if (cat === 'video') return <span title="Video">🎬</span>
  return <span title="Webpage">🌐</span>
}

function AssetThumbnail({ asset, onClick }: { asset: Asset; onClick?: () => void }) {
  const thumbUrl = getThumbnailUrl(asset)
  const content = thumbUrl ? (
    <img src={thumbUrl} alt="" className="w-full h-full object-cover" />
  ) : (
    <MimeIcon mimetype={asset.mimetype} />
  )
  return (
    <button
      type="button"
      onClick={onClick}
      className="w-10 h-10 rounded overflow-hidden bg-black/5 flex items-center justify-center cursor-pointer hover:opacity-80 transition-opacity border-none p-0"
      title="Preview"
    >
      {content}
    </button>
  )
}

export function AssetRow({ asset }: { asset: Asset }) {
  const { push } = useToastStore()
  const { nowPlayingId, preloadingId } = useSocketStore()
  const { setEditAsset, setPreviewAsset } = useModalStore()
  const queryClient = useQueryClient()
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false)

  const { attributes, listeners, setNodeRef, transform, transition, isDragging } = useSortable({
    id: asset.asset_id,
  })

  const style = {
    height: 80,
    transform: CSS.Transform.toString(transform),
    transition,
    opacity: isDragging ? 0.5 : 1,
  }

  const toggleMutation = useMutation({
    mutationFn: (enabled: boolean) => api.assets.patch(asset.asset_id, { is_enabled: enabled }),
    onMutate: async (enabled) => {
      await queryClient.cancelQueries({ queryKey: ASSETS_KEY })
      const previous = queryClient.getQueryData<AssetsData>(ASSETS_KEY)
      queryClient.setQueryData<AssetsData>(ASSETS_KEY, old => ({
        ...old!,
        assets: old!.assets.map(a =>
          a.asset_id === asset.asset_id ? { ...a, is_enabled: enabled } : a
        ),
      }))
      return { previous }
    },
    onError: (_, __, ctx) => {
      if (ctx?.previous) queryClient.setQueryData(ASSETS_KEY, ctx.previous)
      push('Failed to update asset', 'error')
    },
    onSettled: () => {
      queryClient.invalidateQueries({ queryKey: ASSETS_KEY })
    },
  })

  const deleteMutation = useMutation({
    mutationFn: () => api.assets.delete(asset.asset_id),
    onMutate: async () => {
      await queryClient.cancelQueries({ queryKey: ASSETS_KEY })
      const previous = queryClient.getQueryData<AssetsData>(ASSETS_KEY)
      queryClient.setQueryData<AssetsData>(ASSETS_KEY, old => ({
        ...old!,
        assets: old!.assets.filter(a => a.asset_id !== asset.asset_id),
      }))
      return { previous }
    },
    onSuccess: () => {
      push(`"${asset.name ?? asset.asset_id}" deleted`, 'success')
    },
    onError: (_, __, ctx) => {
      if (ctx?.previous) queryClient.setQueryData(ASSETS_KEY, ctx.previous)
      push('Failed to delete asset', 'error')
    },
    onSettled: () => {
      setShowDeleteConfirm(false)
      queryClient.invalidateQueries({ queryKey: ASSETS_KEY })
    },
  })

  const schedule = buildScheduleSummary(asset)
  const cell = 'px-3 py-3 border-b border-black/8 align-middle text-[#1f002a]'

  return (
    <>
      <tr
        ref={setNodeRef}
        style={style}
        className={[
          'transition-colors',
          '[&:hover>td]:bg-black/[0.02]',
          '[&:last-child>td]:border-b-0',
          asset.is_active ? '[&>td]:!bg-[rgba(255,225,26,.16)]' : '',
          !asset.is_enabled ? 'opacity-55' : '',
        ].filter(Boolean).join(' ')}
      >
        <td className={`${cell} w-8`}>
          <span
            className="cursor-grab opacity-55 text-[#5e5868] transition-opacity flex-none hover:opacity-100"
            role={attributes.role}
            tabIndex={attributes.tabIndex}
            aria-disabled={attributes['aria-disabled']}
            aria-pressed={attributes['aria-pressed']}
            aria-roledescription={attributes['aria-roledescription']}
            aria-describedby={attributes['aria-describedby']}
            // The activators of the PointerSensor and KeyboardSensor that AssetList sets up
            onPointerDown={listeners?.onPointerDown as PointerEventHandler<HTMLSpanElement> | undefined}
            onKeyDown={listeners?.onKeyDown as KeyboardEventHandler<HTMLSpanElement> | undefined}
            aria-label="Drag to reorder"
          >
            ⋮⋮
          </span>
        </td>

        <td className={`${cell} w-[50px] text-center`}>
          <AssetThumbnail asset={asset} onClick={() => setPreviewAsset(asset)} />
        </td>

        <td className={cell}>
          <button
            className="bg-transparent border-none p-0 font-[inherit] font-semibold text-[#1f002a] cursor-pointer text-left overflow-hidden text-ellipsis whitespace-nowrap max-w-full block hover:text-[#6633a0] hover:underline"
            onClick={() => setPreviewAsset(asset)}
            title="Preview"
          >
            {asset.name ?? asset.uri ?? '—'}
          </button>
          {asset.asset_id === nowPlayingId && (
            <span className="inline-flex items-center gap-[0.35em] px-[0.55rem] py-[0.15rem] rounded-full text-[0.72rem] font-semibold bg-[rgba(52,211,153,.22)] text-[#0e4a30] border border-[rgba(52,211,153,.45)] ml-2">
              Now playing
            </span>
          )}
          {asset.interactive && (
            <span
              className="inline-flex items-center gap-[0.35em] px-[0.55rem] py-[0.15rem] rounded-full text-[0.72rem] font-semibold bg-[rgba(102,51,160,.12)] text-[#4a2275] border border-[rgba(102,51,160,.35)] ml-2"
              title={`Accepts touch; starts over after ${asset.idle_timeout_s} s without a touch`}
            >
              {asset.touch_home ? 'Touch home' : 'Interactive'}
            </span>
          )}
          {asset.asset_id === preloadingId && (
            <span className="inline-flex items-center gap-[0.35em] px-[0.55rem] py-[0.15rem] rounded-full text-[0.72rem] font-semibold bg-[rgba(234,179,8,.15)] text-[#713f12] border border-[rgba(234,179,8,.4)] ml-2">
              Preloading
            </span>
          )}
        </td>

        <td className={cell}>
          <span className="text-sm text-[#5e5868]">{schedule}</span>
        </td>

        <td className={cell}>
          <span className="text-sm">{formatDuration(asset.duration)}</span>
        </td>

        <td className={`${cell} w-16 text-center`}>
          <button
            type="button"
            role="switch"
            aria-checked={asset.is_enabled}
            className={[
              "relative w-10 h-[1.375rem] rounded-full border-0 cursor-pointer transition-[background-color] flex-none p-0",
              "after:content-[''] after:absolute after:top-1/2 after:-translate-y-1/2 after:size-4 after:rounded-full after:bg-white after:shadow-[var(--shadow-sm)] after:transition-[left]",
              asset.is_enabled
                ? 'bg-[#FFE11A] after:left-[calc(100%-1.1875rem)]'
                : 'bg-black/[0.18] after:left-[3px]',
            ].join(' ')}
            onClick={() => toggleMutation.mutate(!asset.is_enabled)}
            title={asset.is_enabled ? 'Disable' : 'Enable'}
          />
        </td>

        <td className={`${cell} w-32 text-right whitespace-nowrap`}>
          <button
            className="inline-flex items-center justify-center gap-[0.4em] py-[0.35rem] px-3 font-[inherit] font-semibold leading-[1.4] border border-black/[0.18] rounded-md bg-transparent text-[#5e5868] cursor-pointer text-[0.8125rem] whitespace-nowrap transition-[transform,box-shadow,background-color,color,border-color] hover:bg-black/[0.05] hover:text-[#1f002a] hover:border-black/25 hover:-translate-y-px"
            onClick={() => setEditAsset(asset)}
            title="Edit"
          >
            Edit
          </button>
          <button
            className="inline-flex items-center justify-center gap-[0.4em] py-[0.35rem] px-3 font-[inherit] font-semibold leading-[1.4] border border-[#dc3545] rounded-md bg-[#dc3545] text-white cursor-pointer text-[0.8125rem] whitespace-nowrap transition-[transform,box-shadow,background-color,color,border-color] hover:bg-[#c82333] hover:-translate-y-px ml-1"
            onClick={() => setShowDeleteConfirm(true)}
            title="Delete"
          >
            Delete
          </button>
        </td>
      </tr>

      {showDeleteConfirm && (
        <DeleteConfirm
          asset={asset}
          onConfirm={() => deleteMutation.mutate()}
          onCancel={() => setShowDeleteConfirm(false)}
        />
      )}
    </>
  )
}
