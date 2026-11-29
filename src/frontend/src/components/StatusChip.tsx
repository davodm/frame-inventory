import type { FrameStatus } from '../api/frames'

const statuses = {
  DRAFT: { label: 'Draft', tone: 'neutral' },
  LIVE: { label: 'Live', tone: 'success' },
  PENDING: { label: 'Pending', tone: 'warning' },
  MAINTENANCE: { label: 'Maintenance', tone: 'warning' },
  BLOCKED: { label: 'Blocked', tone: 'error' },
} satisfies Record<FrameStatus, { label: string; tone: string }>

export function StatusChip({ status }: { status: FrameStatus }) {
  const { label, tone } = statuses[status]
  return (
    <span className={`chip ${tone}`}>
      <span className="dot" aria-hidden="true" />
      {label}
    </span>
  )
}
