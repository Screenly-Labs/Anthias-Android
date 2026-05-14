import type { PlaybackError } from '../types'

interface PlaybackErrorsProps {
  errors: PlaybackError[]
  onSelect: (error: PlaybackError) => void
}

export function PlaybackErrors({ errors, onSelect }: PlaybackErrorsProps) {
  if (errors.length === 0) return null

  return (
    <div className="mt-12">
      <h2 className="text-xl font-bold mb-4">Playback Errors</h2>
      <div className="surface p-0 overflow-hidden">
        <table className="asset-table w-full">
          <thead>
            <tr className="asset-table__head">
              <th className="asset-table__th" style={{ width: '25%' }}>Asset</th>
              <th className="asset-table__th" style={{ width: '55%' }}>Error Message</th>
              <th className="asset-table__th" style={{ width: '20%' }}>Time</th>
            </tr>
          </thead>
          <tbody>
            {errors.map(error => (
              <tr
                key={error.id}
                className="asset-table__row cursor-pointer hover:bg-red-50"
                onClick={() => onSelect(error)}
              >
                <td className="asset-table__cell">
                  <div className="font-semibold">{error.assetName || error.assetId}</div>
                </td>
                <td className="asset-table__cell">
                  <div className="truncate max-w-md text-sm text-red-600 font-medium">
                    {error.errorMessage}
                  </div>
                </td>
                <td className="asset-table__cell">
                  <div className="text-xs text-gray-500">
                    {new Date(error.timestamp).toLocaleString()}
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="text-xs mt-3 text-gray-500 italic">
        Assets listed above have been automatically disabled due to playback failure.
      </p>
    </div>
  )
}
