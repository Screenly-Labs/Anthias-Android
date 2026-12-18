import type { ReactNode } from 'react'
import type { MixedContentMode } from '../types'
import type { PlayerForm } from '../playerSettings'

interface Props {
  form: PlayerForm
  onChange: (form: PlayerForm) => void
}

type BoolKey = { [K in keyof PlayerForm]: PlayerForm[K] extends boolean ? K : never }[keyof PlayerForm]
type TextKey = { [K in keyof PlayerForm]: PlayerForm[K] extends string ? K : never }[keyof PlayerForm]

const GUIDE = 'https://github.com/Screenly-Labs/gapless/blob/v2026.12.2/docs/signage/configuration.md'
const GROUP = 'text-base font-bold mb-3'
const DEVICES = 'https://github.com/Screenly-Labs/gapless/blob/v2026.12.2/docs/devices/README.md'

/**
 * gapless's settings: what plays best depends on the device. The common ones first; buffers,
 * memory and debugging under Advanced.
 */
export function PlayerSettingsSection({ form, onChange }: Props) {
  const set = <K extends keyof PlayerForm>(key: K, value: PlayerForm[K]) => onChange({ ...form, [key]: value })

  const toggle = (key: BoolKey, label: string, hint: ReactNode, disabled = false) => (
    <div className="form-group flex items-center justify-between gap-4">
      <div>
        <label className="form-label mb-0">{label}</label>
        <p className="form-hint">{hint}</p>
      </div>
      <button
        type="button"
        role="switch"
        aria-label={label}
        aria-checked={form[key]}
        disabled={disabled}
        className={`app-switch ${form[key] ? 'app-switch--on' : ''}`}
        onClick={() => set(key, !form[key])}
      />
    </div>
  )

  const field = (key: TextKey, label: string, hint: ReactNode, props: { step?: number; placeholder?: string } = {}) => (
    <div className="form-group">
      <label className="form-label" htmlFor={`player-${key}`}>{label}</label>
      <input
        id={`player-${key}`}
        type="number"
        className="app-input"
        min={0}
        step={props.step ?? 'any'}
        placeholder={props.placeholder}
        value={form[key]}
        onChange={e => set(key, e.target.value)}
      />
      <p className="form-hint">{hint}</p>
    </div>
  )

  return (
    <div className="settings-section">
      <h2 className="settings-section__title">Player</h2>
      <p className="form-hint mb-4">
        What plays best depends on the device. The <a href={GUIDE} target="_blank" rel="noreferrer">configuration guide</a> has
        starting points per kind of device, and the <a href={DEVICES} target="_blank" rel="noreferrer">device notes</a> what
        worked on each device tested. Decoder limits, the stall timeout, decoder reuse and playing beyond decoder limits apply
        from the next clip; other changes restart what is on screen.
      </p>

      <h3 className={GROUP}>Video</h3>
      <div className="form-group">
        <label className="form-label" htmlFor="player-video-view">Video view</label>
        <select
          id="player-video-view"
          className="app-input"
          value={form.surfaceView ? 'surface' : 'texture'}
          onChange={e => set('surfaceView', e.target.value === 'surface')}
        >
          <option value="texture">TextureView (default)</option>
          <option value="surface">SurfaceView</option>
        </select>
        <p className="form-hint">
          SurfaceView for 4K output on boxes whose app window is 1080p, HDR, or video next to busy animated pages. Only
          applies at 0° rotation.
        </p>
      </div>
      {toggle(
        'surfaceControlLayers',
        'Separate surfaces per decoder',
        'With SurfaceView, on Android 10 and later. On for devices that lose memory on SurfaceView, such as the Fire TV Stick 4K. Some devices blink at cuts with it.',
        !form.surfaceView,
      )}
      {toggle('reuseDecoder', 'Reuse one decoder', "On for devices that can't run two decoders, with content encoded alike.")}
      {toggle(
        'playBeyondDecoderCapabilities',
        'Play beyond decoder limits',
        'On for a device whose decoders declare less than they play. Off, a video beyond them (such as 4K on a 1080p decoder) fails at once.',
      )}
      {toggle(
        'decoderFallback',
        'Software decoder fallback',
        'On only for formats the device has no hardware decoder for; software decoding stutters on TV chips.',
      )}
      {field('stallTimeoutS', 'Stall timeout (seconds)', 'Longer on slow networks. 0 turns the check off; otherwise at least 1 second.')}

      <h3 className={`${GROUP} mt-6`}>Decoders</h3>
      {field(
        'maxVideoDecoders',
        'Video decoders at once',
        'Empty for no limit (the device\'s). Lower it on a device whose second decoder fails. 1 gives hard cuts throughout.',
        { step: 1, placeholder: 'No limit' },
      )}
      {field(
        'maxLargeVideoDecoders',
        '4K decoders at once',
        'Raise it only on a device known to run two 4K decoders. Empty for no limit.',
        { step: 1, placeholder: 'No limit' },
      )}

      <h3 className={`${GROUP} mt-6`}>Web pages</h3>
      <div className="form-group">
        <label className="form-label" htmlFor="player-user-agent">Web user agent</label>
        <input
          id="player-user-agent"
          type="text"
          className="app-input"
          value={form.userAgent}
          placeholder="The WebView's own"
          onChange={e => set('userAgent', e.target.value)}
        />
        <p className="form-hint">
          For pages that need a specific browser, or a desktop browser's string for the full layout of sites that serve
          Android a mobile one. Empty keeps the WebView's own.
        </p>
      </div>
      {toggle('allowThirdPartyCookies', 'Third-party cookies', 'On for pages with embedded logins or dashboards that need them.')}
      <div className="form-group">
        <label className="form-label" htmlFor="player-mixed-content">Mixed content</label>
        <select
          id="player-mixed-content"
          className="app-input"
          value={form.mixedContentMode}
          onChange={e => set('mixedContentMode', e.target.value as MixedContentMode)}
        >
          <option value="never_allow">Never allow (default)</option>
          <option value="compatibility">Compatibility</option>
          <option value="always_allow">Always allow</option>
        </select>
        <p className="form-hint">For HTTPS pages that load HTTP resources, such as a camera feed on the LAN.</p>
      </div>
      {toggle(
        'killHungRenderer',
        'Kill hung renderer',
        "Restarts the web renderer when a page hangs. Off only if a WebView in the app can't handle losing its renderer.",
      )}

      <h3 className={`${GROUP} mt-6`}>Playback</h3>
      {field('readyTimeoutS', 'Asset ready timeout (seconds)', 'How long a cut waits for an asset to load. Longer for slow pages or networks. Must be above 0.')}

      <details className="mt-6">
        <summary className={`${GROUP} mt-0 cursor-pointer`}>Advanced: buffers, memory and debugging</summary>
        <div className="mt-4">
          {field(
            'targetBufferMb',
            'Video memory per player (MB)',
            "Lower on devices short of Java heap, higher for high-bitrate streams. 0 uses Media3's limit; otherwise at least 1 MB.",
          )}
          {field('minBufferS', 'Minimum buffer (seconds)', 'At least both "buffer to start" values.')}
          {field('maxBufferS', 'Maximum buffer (seconds)', 'At least the minimum buffer. Raise for streams on unsteady networks.')}
          {field('bufferForPlaybackS', 'Buffer to start (seconds)', 'Media buffered before playback starts.')}
          {field('bufferForPlaybackAfterRebufferS', 'Buffer to resume after a rebuffer (seconds)', 'Media buffered before playback resumes after a rebuffer.')}
          {toggle('chromeDebugging', 'Chrome remote debugging', 'On while debugging a page on the device.')}
        </div>
      </details>
    </div>
  )
}
