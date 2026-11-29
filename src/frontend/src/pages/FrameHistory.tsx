import { useInfiniteQuery } from '@tanstack/react-query'
import { useLocation, useSearchParams } from 'react-router'
import { getFrameHistory } from '../api/frames'
import { RequestError } from '../components/RequestError'
import { Timeline } from '../components/Timeline'
import { frameHistoryKey } from '../frameQueries'

export function FrameHistory({ frameId }: { frameId: string }) {
  const [params, setParams] = useSearchParams()
  const { state } = useLocation()
  const value = params.get('source')
  const source = value === 'UI' || value === 'CSV_IMPORT' ? value : undefined
  const history = useInfiniteQuery({
    queryKey: [...frameHistoryKey, frameId, 'events', source],
    initialPageParam: '',
    queryFn: ({ pageParam, signal }) => getFrameHistory(frameId, { source, cursor: pageParam || undefined }, signal),
    getNextPageParam: (page) => page.nextCursor ?? undefined,
  })
  const items = history.data?.pages.flatMap((page) => page.items)

  return (
    <section className="surface section-block history-panel">
      <div className="history-controls">
        <h2>Change history</h2>
        <label className="field">
          Source
          <select className="input" value={source ?? ''} onChange={(event) => {
            const next = new URLSearchParams(params)
            if (event.target.value) next.set('source', event.target.value)
            else next.delete('source')
            setParams(next, { state })
          }}>
            <option value="">All sources</option>
            <option value="UI">Manual edits</option>
            <option value="CSV_IMPORT">CSV import</option>
          </select>
        </label>
      </div>
      {history.isPending && <p role="status">Loading history…</p>}
      {history.isError && <RequestError error={history.error} action={
        <button className="btn outlined sm"
          onClick={() => void (history.isFetchNextPageError ? history.fetchNextPage() : history.refetch())}>Retry history</button>
      } />}
      {items && (items.length ? <Timeline items={items} />
        : <p>{source ? 'No changes match this source.' : 'No history yet.'}</p>)}
      {history.hasNextPage && !history.isFetchNextPageError && (
        <button className="btn outlined" disabled={history.isFetching} onClick={() => void history.fetchNextPage()}>
          {history.isFetchingNextPage ? 'Loading older changes…' : 'Load older changes'}
        </button>
      )}
    </section>
  )
}
