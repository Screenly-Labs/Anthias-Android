import { useEffect, useState } from 'react'
import { useBlocker } from 'react-router-dom'
import { api } from '../api'
import { usePageTitle } from '../hooks/usePageTitle'
import { UnsavedChangesModal } from '../components/UnsavedChangesModal'
import { useToastStore } from '../store/toastStore'
import type { DeviceSettings, DeviceSettingsPatch } from '../types'
import { ManagementSection } from '../components/ManagementSection'
import { AuthSection } from '../components/AuthSection'
import { PlayerSettingsSection } from '../components/PlayerSettingsSection'
import { fromPlayerForm, samePlayerForm, toPlayerForm, type PlayerForm } from '../playerSettings'

export default function Settings() {
  usePageTitle('Settings')
  const { push } = useToastStore()
  const [settings, setSettings] = useState<DeviceSettings | null>(null)
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)

  const [playerName, setPlayerName] = useState('')
  const [defaultDuration, setDefaultDuration] = useState('10')
  const [defaultStreamingDuration, setDefaultStreamingDuration] = useState('300')
  const [shufflePlaylist, setShufflePlaylist] = useState(false)
  const [screenRotation, setScreenRotation] = useState('0')
  const [stayOnTopInterval, setStayOnTopInterval] = useState('10')
  const [analyticsOptOut, setAnalyticsOptOut] = useState(false)
  const [playerForm, setPlayerForm] = useState<PlayerForm | null>(null)

  const isDirty = settings !== null && (
    playerName !== settings.player_name ||
    defaultDuration !== String(settings.default_duration) ||
    defaultStreamingDuration !== String(settings.default_streaming_duration) ||
    shufflePlaylist !== settings.shuffle_playlist ||
    screenRotation !== String(settings.screen_rotation) ||
    stayOnTopInterval !== String(settings.stay_on_top_interval) ||
    analyticsOptOut !== settings.analytics_opt_out ||
    (playerForm !== null && !samePlayerForm(playerForm, toPlayerForm(settings)))
  )

  const blocker = useBlocker(isDirty && !saving)

  useEffect(() => {
    if (!isDirty) return
    const handler = (e: BeforeUnloadEvent) => { e.preventDefault() }
    window.addEventListener('beforeunload', handler)
    return () => window.removeEventListener('beforeunload', handler)
  }, [isDirty])

  useEffect(() => {
    api.device.getSettings()
      .then(s => {
        setSettings(s)
        setPlayerName(s.player_name)
        setDefaultDuration(String(s.default_duration))
        setDefaultStreamingDuration(String(s.default_streaming_duration))
        setShufflePlaylist(s.shuffle_playlist)
        setScreenRotation(String(s.screen_rotation))
        setStayOnTopInterval(String(s.stay_on_top_interval))
        setAnalyticsOptOut(s.analytics_opt_out)
        setPlayerForm(toPlayerForm(s))
      })
      .catch(() => useToastStore.getState().push('Failed to load settings', 'error'))
      .finally(() => setLoading(false))
  }, [])

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()

    const player = playerForm ? fromPlayerForm(playerForm) : null
    if (player && 'error' in player) {
      push(player.error, 'error')
      return
    }

    setSaving(true)
    const patch: DeviceSettingsPatch = {
      ...player?.settings,
      player_name: playerName,
      default_duration: parseInt(defaultDuration) || 10,
      default_streaming_duration: parseInt(defaultStreamingDuration) || 300,
      shuffle_playlist: shufflePlaylist,
      screen_rotation: parseInt(screenRotation) || 0,
      stay_on_top_interval: parseInt(stayOnTopInterval) || 10,
      analytics_opt_out: analyticsOptOut,
    }

    try {
      await api.device.patchSettings(patch)
      const saved = await api.device.getSettings()
      setSettings(saved)
      setPlayerForm(toPlayerForm(saved))
      push('Settings saved', 'success')
    } catch (err) {
      push(err instanceof Error ? err.message : 'Save failed', 'error')
    } finally {
      setSaving(false)
    }
  }

  if (loading) {
    return (
      <div className="empty-state">
        <p style={{ color: 'var(--color-text-muted)' }}>Loading…</p>
      </div>
    )
  }

  return (
    <>
    <form onSubmit={handleSubmit} className='flex flex-col gap-5'>
      {blocker.state === 'blocked' && (
        <UnsavedChangesModal onLeave={() => blocker.proceed()} onStay={() => blocker.reset()} />
      )}
      <div className="flex items-center justify-between mb-6">
        <h1 className="text-2xl font-bold" style={{ color: 'var(--color-text)' }}>Settings</h1>
        <button type="submit" className="app-btn app-btn--primary" disabled={saving}>
          {saving ? 'Saving…' : 'Save settings'}
        </button>
      </div>

      {/* General */}
      <div className="settings-section">
        <h2 className="settings-section__title">General</h2>

        <div className="form-group">
          <label className="form-label">Player name</label>
          <input
            type="text"
            className="app-input"
            value={playerName}
            onChange={e => setPlayerName(e.target.value)}
            placeholder="My Anthias Player"
          />
          <p className="form-hint">Displayed in the UI and used for identification.</p>
        </div>

        <div className="form-group">
          <label className="form-label">Screen rotation</label>
          <select
            className="app-input"
            value={screenRotation}
            onChange={e => setScreenRotation(e.target.value)}
          >
            <option value="0">0° (Landscape)</option>
            <option value="90">90° (Portrait)</option>
            <option value="180">180° (Landscape Inverted)</option>
            <option value="270">270° (Portrait Inverted)</option>
          </select>
          <p className="form-hint">Rotate the display output to match your screen orientation.</p>
        </div>

        <div className="form-group flex items-center justify-between">
          <div>
            <label className="form-label mb-0">Shuffle playlist</label>
            <p className="form-hint">Play assets in random order.</p>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={shufflePlaylist}
            className={`app-switch ${shufflePlaylist ? 'app-switch--on' : ''}`}
            onClick={() => setShufflePlaylist(v => !v)}
          />
        </div>
      </div>

      <div className="settings-section">
        <h2 className="settings-section__title">Timing</h2>

        <div className="form-group">
          <label className="form-label">Default asset duration (seconds)</label>
          <input
            type="number"
            className="app-input"
            min={1}
            value={defaultDuration}
            onChange={e => setDefaultDuration(e.target.value)}
          />
          <p className="form-hint">Used when an asset has no explicit duration.</p>
        </div>

        <div className="form-group">
          <label className="form-label">Default streaming duration (seconds)</label>
          <input
            type="number"
            className="app-input"
            min={1}
            value={defaultStreamingDuration}
            onChange={e => setDefaultStreamingDuration(e.target.value)}
          />
          <p className="form-hint">Duration for live-stream assets.</p>
        </div>
      </div>

      {/* Stay on Top Service */}
      <div className="settings-section">
        <h2 className="settings-section__title">Stay on Top Service</h2>
        <div className="form-group">
          <label className="form-label">Check interval (seconds)</label>
          <input
            type="number"
            className="app-input"
            min={1}
            value={stayOnTopInterval}
            onChange={e => setStayOnTopInterval(e.target.value)}
          />
          <p className="form-hint">
            How often the app checks if it's in the foreground.
            <strong> Note:</strong> Requires the <strong>"Display over other apps" (Overlay)</strong> permission on the device.
          </p>
        </div>
      </div>

      {playerForm && <PlayerSettingsSection form={playerForm} onChange={setPlayerForm} />}

      <div className="settings-section">
        <h2 className="settings-section__title">Privacy</h2>
        <div className="form-group flex items-center justify-between">
          <div>
            <label className="form-label mb-0">Send usage statistics and crash reports</label>
            <p className="form-hint">
              A daily anonymous usage ping, and crash and error reports with URLs, file paths and IP addresses removed.
            </p>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={!analyticsOptOut}
            className={`app-switch ${!analyticsOptOut ? 'app-switch--on' : ''}`}
            onClick={() => setAnalyticsOptOut(v => !v)}
          />
        </div>
      </div>

      {settings && (
        <div className="settings-section">
          <h2 className="settings-section__title">About</h2>
          <p className="text-sm" style={{ color: 'var(--color-text-muted)' }}>
            Anthias for Android · open-source digital signage
          </p>
        </div>
      )}
    </form>
    <div className='mt-5 flex flex-col gap-5'><AuthSection /><ManagementSection /></div>
    </>
  )
}
