const HOST_LABEL = /^(?!-)[a-z0-9-]{1,63}(?<!-)$/

function validHost(host: string): boolean {
  return host.length > 0 && host.length <= 253 && host.split('.').every(label => HOST_LABEL.test(label))
}

function normalizeSite(raw: string): string | null {
  const entry = raw.trim().toLowerCase()
  if (!entry || entry.length > 260) return null
  if (entry.includes('://')) {
    let url: URL
    try {
      url = new URL(entry)
    } catch {
      return null
    }
    if ((url.protocol !== 'http:' && url.protocol !== 'https:') || url.username || url.password || !validHost(url.hostname)) return null
    return url.origin
  }
  const wildcard = entry.startsWith('*.')
  const host = wildcard ? entry.slice(2) : entry
  return validHost(host) ? (wildcard ? `*.${host}` : host) : null
}

/**
 * The "Allowed sites" textarea: one entry per line (commas also separate). As on Anthias, lines
 * that aren't a host, `*.host` or an http(s) origin are dropped; the API itself rejects them.
 */
export function parseAllowedSites(text: string): string[] {
  const out: string[] = []
  for (const line of text.split(/[\r\n,]+/)) {
    const site = normalizeSite(line)
    if (site && !out.includes(site)) out.push(site)
  }
  return out.slice(0, 50)
}
