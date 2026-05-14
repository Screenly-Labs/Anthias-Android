import { useEffect, useRef } from 'react'
import { config } from '../config'
import { useSocketStore } from '../store/socketStore'
import { useToastStore } from '../store/toastStore'

export function SocketInit() {
  const wsRef = useRef<WebSocket | null>(null)
  const retryTimerRef = useRef<number | null>(null)

  useEffect(() => {
    let destroyed = false
    const { push } = useToastStore.getState()

    function connect() {
      if (wsRef.current?.readyState === WebSocket.OPEN) return

      const ws = new WebSocket(config.wsUrl)
      wsRef.current = ws

      ws.onopen = () => {
        useSocketStore.setState({ status: 'connected', retries: 0 })
        const ping = setInterval(() => {
          if (ws.readyState === WebSocket.OPEN) ws.send('ping')
        }, 30_000)
        ws.addEventListener('close', () => clearInterval(ping))
      }

      ws.onmessage = (ev) => {
        try {
          const msg = JSON.parse(ev.data)
          switch (msg.type) {
            case 'asset_update':
            case 'asset_disabled':
              useSocketStore.setState({ lastUpdate: Date.now() })
              break
            case 'asset_error':
              push(`Playback error on asset: ${msg.asset_id}`, 'error')
              useSocketStore.setState({ lastUpdate: Date.now() })
              break
            case 'now_playing':
              useSocketStore.setState({ nowPlayingId: msg.asset_id || null })
              break
            case 'preloading':
              useSocketStore.setState({ preloadingId: msg.asset_id || null })
              break
          }
        } catch {
          // ignore pong / malformed
        }
      }

      ws.onclose = () => {
        useSocketStore.setState(s => ({ status: 'reconnecting', retries: s.retries + 1 }))
        if (!destroyed) {
          retryTimerRef.current = window.setTimeout(connect, 3000)
        }
      }

      ws.onerror = () => ws.close()
    }

    connect()

    return () => {
      destroyed = true
      if (retryTimerRef.current) window.clearTimeout(retryTimerRef.current)
      wsRef.current?.close()
    }
  }, [])

  return null
}
