import type { ReactNode } from 'react'

interface Entry {
  label: string
  value: ReactNode
  muted?: boolean
  mono?: boolean
}

export function KVGrid({ entries }: { entries: readonly Entry[] }) {
  return (
    <dl className="kv">
      {entries.map(({ label, value, muted, mono }) => (
        <div key={label}>
          <dt className="k">{label}</dt>
          <dd className={`v${muted ? ' muted' : ''}${mono ? ' mono' : ''}`}>{value}</dd>
        </div>
      ))}
    </dl>
  )
}
