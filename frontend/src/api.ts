import type { Asset, AssetRequest, DeviceInfo, DeviceSettings, DeviceSettingsPatch, FileUploadResponse, PlaybackError, UpdateInfo } from './types'
import { config } from './config'

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const headers = new Headers(init?.headers)
  if (init?.body != null) headers.set('Content-Type', 'application/json')
  const res = await fetch(url, { ...init, headers })
  if (!res.ok) {
    const body = await res.text().catch(() => '')
    throw new Error(body || `HTTP ${res.status}`)
  }
  if (res.status === 204) return undefined as T
  if (res.status === 202) return undefined as T
  return res.json() as Promise<T>
}

export const api = {
  app: {
    restart: () => request<void>(`${config.apiBase}/app/restart`, { method: 'POST' }),
    bringToFront: () => request<void>(`${config.apiBase}/app/bring-to-front`, { method: 'POST' }),
    getUpdateInfo: () => request<UpdateInfo>(`${config.apiBase}/app/update-check`),
  },

  assets: {
    list: () => request<Asset[]>(`${config.apiBase}/assets`),
    get: (id: string) => request<Asset>(`${config.apiBase}/assets/${id}`),
    create: (data: AssetRequest) =>
      request<Asset>(`${config.apiBase}/assets`, {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    update: (id: string, data: AssetRequest) =>
      request<Asset>(`${config.apiBase}/assets/${id}`, {
        method: 'PUT',
        body: JSON.stringify(data),
      }),
    patch: (id: string, data: Partial<AssetRequest>) =>
      request<Asset>(`${config.apiBase}/assets/${id}`, {
        method: 'PATCH',
        body: JSON.stringify(data),
      }),
    delete: (id: string) =>
      request<void>(`${config.apiBase}/assets/${id}`, { method: 'DELETE' }),
    reorder: (ids: string[]) =>
      request<void>(`${config.apiBase}/assets/order`, {
        method: 'POST',
        body: JSON.stringify({ ids }),
      }),
    getErrors: () => request<PlaybackError[]>(`${config.apiBase}/assets/errors`),
  },

  fileAsset: {
    upload: (file: File, onProgress?: (pct: number) => void): Promise<FileUploadResponse> => {
      return new Promise((resolve, reject) => {
        const xhr = new XMLHttpRequest()

        xhr.upload.addEventListener('progress', (e) => {
          if (e.lengthComputable && onProgress) {
            onProgress(Math.round((e.loaded / e.total) * 100))
          }
        })

        xhr.addEventListener('load', () => {
          if (xhr.status >= 200 && xhr.status < 300) {
            try {
              resolve(JSON.parse(xhr.responseText))
            } catch (e) {
              reject(new Error('Invalid JSON response'))
            }
          } else {
            reject(new Error(xhr.responseText || `HTTP ${xhr.status}`))
          }
        })

        xhr.addEventListener('error', () => reject(new Error('Network error')))
        xhr.addEventListener('abort', () => reject(new Error('Upload aborted')))

        xhr.open('POST', `${config.apiBase}/assets/file`)
        xhr.setRequestHeader('Content-Type', file.type || 'application/octet-stream')
        xhr.setRequestHeader('X-File-Name', file.name.replace(/[\r\n\x00-\x1f]/g, '_'))
        xhr.send(file)
      })
    },
  },

  device: {
    getSettings: () => request<DeviceSettings>(`${config.apiBase}/device/settings`),
    patchSettings: (data: DeviceSettingsPatch) =>
      request<DeviceSettings>(`${config.apiBase}/device/settings`, {
        method: 'PATCH',
        body: JSON.stringify(data),
      }),
    getInfo: () => request<DeviceInfo>(`${config.apiBase}/device/info`),
  },
}
