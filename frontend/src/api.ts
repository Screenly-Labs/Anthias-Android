import type { Asset, AssetCreate, AssetUpdate, AuthSettingsPatch, AuthStatus, DeviceSettings, DeviceSettingsPatch, FileAssetResponse, Info, Management, PlaybackError, UpdateInfo } from './types'

/** Fired when an API call answers 401. */
export const UNAUTHORIZED_EVENT = 'anthias-unauthorized'

/** Upload piece size; the same as Anthias's controller uses. */
const CHUNK_SIZE = 8 * 1024 * 1024
import { config } from './config'

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const headers = new Headers(init?.headers)
  if (init?.body != null) headers.set('Content-Type', 'application/json')
  const res = await fetch(url, { ...init, headers })
  // Signed out (or the session expired): let the sign-in gate take over.
  if (res.status === 401 && !url.includes('/auth/')) window.dispatchEvent(new Event(UNAUTHORIZED_EVENT))
  if (!res.ok) {
    const body = await res.text().catch(() => '')
    throw new Error(errorMessage(body) || `HTTP ${res.status}`)
  }
  if (res.status === 204) return undefined as T
  if (res.status === 202) return undefined as T
  return res.json() as Promise<T>
}

/** The first message from an Anthias error body: {"error"}, {"detail"} or {"field": ["msg"]}. */
export function errorMessage(body: string): string {
  try {
    const data = JSON.parse(body)
    if (typeof data === 'string') return data
    if (data && typeof data === 'object') {
      if (typeof data.error === 'string') return data.error
      if (typeof data.detail === 'string') return data.detail
      if (typeof data.message === 'string') return data.message
      for (const [field, value] of Object.entries(data)) {
        const msg = Array.isArray(value) ? value[0] : value
        if (typeof msg === 'string') return `${field}: ${msg}`
      }
    }
  } catch { /* not JSON */ }
  return body
}

function uploadChunk(form: FormData, headers: Record<string, string>, onProgress: (loaded: number) => void): Promise<FileAssetResponse> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.upload.addEventListener('progress', (e) => { if (e.lengthComputable) onProgress(e.loaded) })
    xhr.addEventListener('load', () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        try { resolve(JSON.parse(xhr.responseText)) } catch { reject(new Error('Invalid JSON response')) }
      } else {
        reject(new Error(errorMessage(xhr.responseText) || `HTTP ${xhr.status}`))
      }
    })
    xhr.addEventListener('error', () => reject(new Error('Network error')))
    xhr.addEventListener('abort', () => reject(new Error('Upload aborted')))
    xhr.open('POST', `${config.apiBase}/file_asset`)
    for (const [k, v] of Object.entries(headers)) xhr.setRequestHeader(k, v)
    xhr.send(form)
  })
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
    create: (data: AssetCreate) =>
      request<Asset>(`${config.apiBase}/assets`, {
        method: 'POST',
        body: JSON.stringify(data),
      }),
    update: (id: string, data: AssetUpdate) =>
      request<Asset>(`${config.apiBase}/assets/${id}`, {
        method: 'PUT',
        body: JSON.stringify(data),
      }),
    patch: (id: string, data: Partial<AssetUpdate>) =>
      request<Asset>(`${config.apiBase}/assets/${id}`, {
        method: 'PATCH',
        body: JSON.stringify(data),
      }),
    delete: (id: string) =>
      request<void>(`${config.apiBase}/assets/${id}`, { method: 'DELETE' }),
    reorder: (ids: string[]) =>
      request<void>(`${config.apiBase}/assets/order`, {
        method: 'POST',
        body: JSON.stringify({ ids: ids.join(',') }),
      }),
    getErrors: () => request<PlaybackError[]>(`${config.apiBase}/assets/errors`),
  },

  fileAsset: {
    /** Sends the file in pieces with Content-Range, as Anthias does; the device checks it once complete. */
    upload: async (file: File, onProgress?: (pct: number) => void): Promise<FileAssetResponse> => {
      const total = file.size
      if (total === 0) throw new Error('The file is empty')
      let uploadId: string | null = null
      let last: FileAssetResponse | null = null
      for (let start = 0; start < total; start += CHUNK_SIZE) {
        const end = Math.min(start + CHUNK_SIZE, total) - 1
        const form = new FormData()
        form.append('file_upload', file.slice(start, end + 1), file.name)
        const headers: Record<string, string> = { 'Content-Range': `bytes ${start}-${end}/${total}` }
        if (uploadId) headers['X-Upload-Id'] = uploadId
        last = await uploadChunk(form, headers, (loaded) => {
          onProgress?.(Math.min(100, Math.round(((start + loaded) / total) * 100)))
        })
        uploadId = last.upload_id
      }
      return last!
    },
  },

  device: {
    getSettings: () => request<DeviceSettings>(`${config.apiBase}/device_settings`),
    patchSettings: (data: DeviceSettingsPatch) =>
      request<{ message: string }>(`${config.apiBase}/device_settings`, {
        method: 'PATCH',
        body: JSON.stringify(data),
      }),
    getInfo: () => request<Info>(`${config.apiBase}/info`),
  },

  management: {
    get: () => request<Management>(`${config.apiBase}/management`),
    join: (joinInfo: string, screenHost: string) =>
      request<Management>(`${config.apiBase}/management/join`, {
        method: 'POST',
        body: JSON.stringify({ join_info: joinInfo, screen_host: screenHost }),
      }),
    leave: () => request<Management>(`${config.apiBase}/management/leave`, { method: 'POST' }),
  },

  auth: {
    status: () => request<AuthStatus>(`${config.apiBase}/auth/status`),
    login: (username: string, password: string) =>
      request<AuthStatus>(`${config.apiBase}/auth/login`, { method: 'POST', body: JSON.stringify({ username, password }) }),
    logout: () => request<AuthStatus>(`${config.apiBase}/auth/logout`, { method: 'POST' }),
    /** Turn sign-in on or off, or change the credentials (Anthias's device-settings fields). */
    update: (data: AuthSettingsPatch) =>
      request<{ message: string }>(`${config.apiBase}/device_settings`, { method: 'PATCH', body: JSON.stringify(data) }),
  },
}
