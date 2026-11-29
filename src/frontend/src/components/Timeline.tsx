import type { FrameHistoryItem } from '../api/frames'
import { Icon } from './Icon'

const timestamp = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeStyle: 'short' })

export function Timeline({ items }: { items: readonly FrameHistoryItem[] }) {
  return (
    <ol className="timeline">
      {items.map((item) => {
        const created = item.type === 'CREATED'
        return (
          <li key={String(item.id)} className={created ? 'tl-item create' : 'tl-item'}>
            <div className="tl-meta">
              <span className="who">{item.actor}</span>
              <span className="verb">
                {created ? 'created the frame' : 'updated the frame'}
                {item.source === 'CSV_IMPORT' ? ' by CSV import' : ''}
              </span>
              <time className="when" dateTime={item.changedAt}>{timestamp.format(new Date(item.changedAt))}</time>
            </div>
            {item.fieldChanges.length > 0 && (
              <div className="tl-body">
                {item.fieldChanges.map((change) => (
                  <div className="diff-row" key={change.field}>
                    <span className="field-name">{change.label}</span>
                    <span className="from">{change.from ?? '—'}</span>
                    <span className="arrow"><Icon name="chev" /></span>
                    <span className="to">{change.to ?? '—'}</span>
                  </div>
                ))}
              </div>
            )}
          </li>
        )
      })}
    </ol>
  )
}
