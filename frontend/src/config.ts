const host = import.meta.env.VITE_API_HOST ?? window.location.host

const isHttps = window.location.protocol === 'https:'

export const config = {
  apiBase: `${isHttps ? 'https' : 'http'}://${host}/api/v1`,
  wsUrl: `${isHttps ? 'wss' : 'ws'}://${host}/ws`,
}