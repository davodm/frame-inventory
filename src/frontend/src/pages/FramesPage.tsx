import { useQuery } from '@tanstack/react-query'
import { useEffect, useEffectEvent, useId, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router'
import { ApiError } from '../api/client'
import { searchFrames } from '../api/frames'
import type { FrameSearchItem } from '../api/frames'
import { Icon } from '../components/Icon'
import { PageHead } from '../components/PageHead'
import { RequestError } from '../components/RequestError'
import { StatusChip } from '../components/StatusChip'
import { displayValue, formatLondonTime, optionLabel } from '../framePresentation'
import { frameOptionsQuery, frameSearchKey } from '../frameQueries'
import { framePath } from '../frameRoutes'
import { distanceKeys, filterKeys, pageSizes, previousPages, readPage, searchParamsForApi } from './frameSearchParams'

const filterLabels = { region: 'Region', environment: 'Environment', status: 'Status', type: 'Display type' }
const distanceLabels = { minSchoolDistance: 'Minimum distance', maxSchoolDistance: 'Maximum distance' }
type FilterKey = typeof filterKeys[number]

function filterLabel(key: FilterKey, value: string) {
  return key === 'region' ? value : optionLabel(value)
}

function SchoolDistance({ params, apply }: {
  params: URLSearchParams
  apply: (min: string, max: string) => void
}) {
  const [error, setError] = useState('')
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const min = String(form.get('minSchoolDistance'))
    const max = String(form.get('maxSchoolDistance'))
    if (min && max && Number(min) > Number(max)) {
      setError('Maximum distance must be at least the minimum.')
      return
    }
    setError('')
    apply(min ? String(Number(min)) : '', max ? String(Number(max)) : '')
  }

  return (
    <form className="fg" onSubmit={submit}>
      <h2>Distance to closest school (m)</h2>
      <div className="range distance-fields">
        {distanceKeys.map((key) => (
          <label className="field" key={key}>
            {distanceLabels[key]}
            <input name={key} type="number" min="0" max="2147483647" step="1" defaultValue={params.get(key) ?? ''} />
          </label>
        ))}
      </div>
      {error && <p role="alert">{error}</p>}
      <button className="btn outlined sm" type="submit">Apply distance</button>
    </form>
  )
}

function FrameRow({ frame, listState }: { frame: FrameSearchItem; listState: unknown }) {
  return (
    <tr>
      <td><Link className="id" to={framePath(String(frame.frameId))} state={listState}>{String(frame.frameId)}</Link></td>
      <td>{displayValue(frame.description)}</td>
      <td>{displayValue(frame.siteName)}</td>
      <td><div className="stack">
        <span>{displayValue(frame.town)}</span>
        {frame.region && <span className="sub">{frame.region}</span>}
      </div></td>
      <td><div className="stack">
        <span>{frame.type ? optionLabel(frame.type) : 'Not set'}</span>
        {frame.formatCode && <span className="sub">{frame.formatCode}</span>}
      </div></td>
      <td>{frame.distanceToClosestSchool === null ? 'Not set' : `${frame.distanceToClosestSchool} m`}</td>
      <td><StatusChip status={frame.status} /></td>
      <td><time dateTime={frame.updatedAt}>{formatLondonTime(frame.updatedAt)}</time></td>
    </tr>
  )
}

export function FramesPage() {
  const [params, setParams] = useSearchParams()
  const { pathname, search, state } = useLocation()
  const filterId = useId()
  const term = params.get('q') ?? ''
  const [draft, setDraft] = useState({ term, value: term })
  const searchText = draft.term === term || draft.value.trim() === term ? draft.value : term
  if (draft.term !== term) setDraft({ term, value: searchText })
  const apiParams = searchParamsForApi(params)
  const page = readPage(params)
  const trail = previousPages(state)
  const listState = { framesUrl: pathname + search, framesState: state }
  const options = useQuery(frameOptionsQuery)
  const query = useQuery({
    queryKey: [...frameSearchKey, apiParams],
    queryFn: ({ signal }) => searchFrames(apiParams, signal),
  })
  const result = query.data
  const total = result?.total
  const frameCount = total === undefined ? undefined
    : `${total.toLocaleString('en-GB')} ${total === 1 || total === 1n ? 'frame' : 'frames'}`
  const cursorExpired = !!page.cursor && query.error instanceof ApiError
    && query.error.status === 400 && query.error.fieldErrors.some(({ field }) => field === 'cursor')
  const optionLists = {
    region: options.data?.regions ?? [],
    environment: options.data?.environments ?? [],
    status: options.data?.statuses ?? [],
    type: options.data?.displayTypes ?? [],
  }

  function changeCriteria(update: (next: URLSearchParams) => void, replace = false) {
    const next = new URLSearchParams(params)
    update(next)
    next.delete('cursor')
    next.delete('page')
    setParams(next, { replace })
  }

  const applySearchText = useEffectEvent((value: string) => {
    changeCriteria((next) => {
      if (value) next.set('q', value)
      else next.delete('q')
    }, true)
  })

  useEffect(() => {
    const next = searchText.trim()
    if (next === term) return
    const timer = window.setTimeout(() => applySearchText(next), 300)
    return () => window.clearTimeout(timer)
  }, [searchText, term])

  function toggle(key: FilterKey, value: string) {
    changeCriteria((next) => {
      const selected = next.getAll(key)
      next.delete(key)
      for (const item of selected.includes(value) ? selected.filter((item) => item !== value) : [...selected, value]) {
        next.append(key, item)
      }
    })
  }

  function goTo(target: typeof page, previous: typeof trail) {
    const next = new URLSearchParams(params)
    if (target.cursor) {
      next.set('cursor', target.cursor)
      next.set('page', String(target.number))
    } else {
      next.delete('cursor')
      next.delete('page')
    }
    setParams(next, { state: { previousPages: previous } })
  }

  function clearFilters() {
    setDraft({ term, value: '' })
    changeCriteria((next) => {
      for (const key of ['q', ...filterKeys, ...distanceKeys]) next.delete(key)
    })
  }

  const activeFilters = filterKeys.flatMap((key) => params.getAll(key).map((value) => ({
    id: `${key}:${value}`, label: filterLabel(key, value), remove: () => toggle(key, value),
  })))
  const activeDistances = distanceKeys.flatMap((key) => {
    const value = apiParams[key]
    return value === undefined ? [] : [{
      id: key, label: `${distanceLabels[key]}: ${value} m`, remove: () => changeCriteria((next) => next.delete(key)),
    }]
  })
  const chips = [...activeFilters, ...activeDistances]
  const previous = trail.at(-1) ?? { number: 1, cursor: null }

  return (
    <>
      <PageHead title="Frames" meta={frameCount}
        actions={<Link to="/frames/new" state={listState} className="btn primary"><Icon name="plus" />New frame</Link>} />
      <div className="frames-layout">
        <aside className="filters" aria-label="Frame filters">
          <label className="field fg">
            Search frames
            <input className="input" type="search" value={searchText} maxLength={200}
              onChange={(event) => setDraft({ term, value: event.target.value })} />
          </label>
          {filterKeys.map((key) => {
            const facet = result?.facets[key]
            const selected = params.getAll(key)
            const values = [...new Set([...optionLists[key], ...Object.keys(facet ?? {}), ...selected])]
              .sort((a, b) => filterLabel(key, a).localeCompare(filterLabel(key, b), 'en-GB'))
            if (!values.length) return null
            return (
              <fieldset className="fg" key={key}>
                <legend>{filterLabels[key]}</legend>
                {values.map((value, index) => {
                  const id = `${filterId}-${key}-${index}`
                  return <label className="opt" key={value}>
                    <input type="checkbox" checked={selected.includes(value)} onChange={() => toggle(key, value)}
                      aria-describedby={facet ? id : undefined} />
                    {filterLabel(key, value)}
                    {facet && <span className="count" id={id} aria-hidden="true">{String(facet[value] ?? 0)}</span>}
                  </label>
                })}
              </fieldset>
            )
          })}
          <SchoolDistance key={distanceKeys.map((key) => params.get(key)).join(':')} params={params} apply={(min, max) => {
            changeCriteria((next) => {
              for (const [key, value] of [[distanceKeys[0], min], [distanceKeys[1], max]]) {
                if (value) next.set(key, value)
                else next.delete(key)
              }
            })
          }} />
        </aside>
        <section className="page-body frame-results" aria-label="Search results" aria-busy={query.isFetching}>
          {(chips.length > 0 || term) && (
            <div className="filter-chips">
              {chips.map(({ id, label, remove }) => (
                <button className="chip removable" key={id} type="button" aria-label={`Remove ${label}`} onClick={remove}>
                  {label}<span className="x"><Icon name="x" /></span>
                </button>
              ))}
              <button className="btn ghost sm" type="button" onClick={clearFilters}>Clear all</button>
            </div>
          )}
          {query.isPending && <p className="surface empty" role="status">Loading frames…</p>}
          {query.isError && (
            <RequestError error={query.error} action={cursorExpired
              ? <button className="btn outlined sm" onClick={() => goTo({ number: 1, cursor: null }, [])}>Return to page 1</button>
              : <button className="btn outlined sm" onClick={() => void query.refetch()}>Retry search</button>} />
          )}
          {result && !query.isError && (
            <div className="surface">
              {result.items.length ? (
                <div className="table-scroll" tabIndex={0} role="region" aria-label="Frame results table">
                  <table className="tbl">
                    <thead><tr>
                      {['Frame ID', 'Description', 'Site name', 'Location', 'Format', 'School distance', 'Status', 'Updated']
                        .map((label) => <th scope="col" key={label}>{label}</th>)}
                    </tr></thead>
                    <tbody>{result.items.map((frame) => <FrameRow key={String(frame.frameId)} frame={frame} listState={listState} />)}</tbody>
                  </table>
                </div>
              ) : <p className="empty">{term || chips.length ? 'No frames match the search.' : 'No frames in the inventory yet.'}</p>}
              <nav className="table-pagination" aria-label="Search pages">
                <span>Page {page.number}</span>
                <label>Rows per page
                  <select className="input" value={apiParams.limit} onChange={(event) => changeCriteria((next) => next.set('limit', event.target.value))}>
                    {pageSizes.map((size) => <option key={size} value={size}>{size}</option>)}
                  </select>
                </label>
                {page.cursor && (
                  <button className="btn outlined sm" onClick={() => goTo(previous, trail.slice(0, -1))}>
                    {page.number > 2 && !trail.length ? 'Page 1' : 'Previous'}
                  </button>
                )}
                <button className="btn outlined sm" disabled={!result.nextCursor}
                  onClick={() => goTo({ number: page.number + 1, cursor: result.nextCursor }, [...trail, page])}>Next</button>
              </nav>
            </div>
          )}
        </section>
      </div>
    </>
  )
}
