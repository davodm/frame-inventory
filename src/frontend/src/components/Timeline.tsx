import { Link, useLocation } from 'react-router'
import type { FrameHistoryItem } from '../api/frames'
import { formatLondonTime } from '../framePresentation'
import { Icon } from './Icon'

export function Timeline({ items }: { items: readonly FrameHistoryItem[] }) {
  const { state } = useLocation()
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
              {item.importJobId !== null && (
                <Link className="chip primary" to={`/imports?id=${item.importJobId}`} state={state}>Import job {String(item.importJobId)}</Link>
              )}
              <time className="when" dateTime={item.changedAt}>{formatLondonTime(item.changedAt)}</time>
            </div>
            {item.fieldChanges.length > 0 && (
              <div className="tl-body">
                {item.fieldChanges.map((change) => (
                  <div className="diff-row" key={change.field}>
                    <span className="field-name">{change.label}</span>
                    <span className="from">{change.from === '' ? <em>Empty text</em> : change.from ?? 'Not set'}</span>
                    <span className="arrow"><Icon name="chev" /></span>
                    <span className="to">{change.to === '' ? <em>Empty text</em> : change.to ?? 'Not set'}</span>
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
