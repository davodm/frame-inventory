// @vitest-environment jsdom

import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation, useOutletContext } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import { createFrame } from './api/frames'
import { AppShell } from './components/AppShell'
import type { AppShellContext } from './components/AppShell'
import type { Frame, FrameHistoryItem, FrameOptions, FrameSearchResponse } from './api/frames'
import type { ImportJob } from './api/imports'
import { frameDetailQuery } from './frameQueries'

const frameId = '3000000000'
const updatedAt = '2026-06-15T12:00:00Z'
const frame: Frame = {
  frameId: Number(frameId), description: 'Station concourse panel', status: 'LIVE', statusReason: null,
  createdAt: updatedAt, updatedAt, version: 1, linkedFrameIds: [],
  location: {
    siteNo: '0007', inventorySiteNo: 7, siteName: 'Victoria station', address: null, region: 'London',
    countryCode: 'GB', town: 'London', postcode: 'SW1V 1JU', environment: 'RAIL', coordinates: null,
    distanceToClosestSchool: 0, panelNumber: '01',
  },
  format: {
    formatCode: 'D6', sizeGroupCode: 'SIX', displayType: 'DIGITAL', illuminationTypeId: null,
    numberOfSlots: null, sizeCode: null, aspectRatioCode: null, pixelHeight: null, pixelWidth: null, sizeClass: null,
  },
  commercial: { impactWeight: null, productionRateCard: null, pricingGrade: null, premium: false },
  externalReferences: [{ system: 'BROADSIGN', type: 'DISPLAY_UNIT', value: '000123' }],
}
const options: FrameOptions = {
  statuses: ['DRAFT', 'LIVE', 'PENDING', 'MAINTENANCE', 'BLOCKED'],
  displayTypes: ['CLASSIC', 'DIGITAL'], environments: ['RAIL', 'ROADSIDE'], sizeClasses: ['SMALL'],
  pricingGrades: ['CORE'], regions: ['London'], towns: [{ region: 'London', town: 'London' }],
  formats: [{ formatCode: 'D6', sizeGroupCode: 'SIX' }],
}
const searchResult: FrameSearchResponse = {
  items: [{
    frameId: frame.frameId, description: frame.description, status: frame.status, siteName: frame.location.siteName,
    address: null, town: 'London', region: 'London', postcode: 'SW1V 1JU', environment: 'RAIL', type: 'DIGITAL',
    formatCode: 'D6', distanceToClosestSchool: 0, updatedAt, version: 1,
  }],
  total: 51, limit: 50, nextCursor: 'next/+cursor', facets: {
    region: { London: 51 }, environment: { RAIL: 51 }, type: { DIGITAL: 51 }, status: { LIVE: 51, DRAFT: 0 },
  },
}
const api = vi.fn<typeof fetch>()
const etag = '"frame-3000000000-v1"'
const change: FrameHistoryItem = {
  id: 1, frameId: Number(frameId), frameVersion: 1, type: 'UPDATED', source: 'CSV_IMPORT',
  actor: 'Demo operator', changedAt: updatedAt, importJobId: 3,
  fieldChanges: [{ field: 'location.siteName', label: 'Site name', from: 'Original site', to: 'Victoria station' }],
}
const importReport: ImportJob = {
  id: 3, fileName: 'inventory.csv', status: 'COMPLETED_WITH_ERRORS', requestedAt: updatedAt, startedAt: updatedAt,
  completedAt: updatedAt, totalRows: 100, createdRows: 40, updatedRows: 15, unchangedRows: 42, invalidRows: 3,
  warningCount: 2, summary: 'Some rows need attention.', issuesTruncated: true,
  issues: [
    { line: 15, frameId: 20, severity: 'ERROR', field: 'postcode', code: 'INVALID', message: 'Postcode is too long.' },
    { line: 16, frameId: 21, severity: 'WARNING', field: 'status', code: 'WARNING', message: 'Check the status.' },
  ],
}

async function defaultApi(path: RequestInfo | URL): Promise<Response> {
  const url = new URL(String(path), 'http://test')
  if (url.pathname === '/api/meta/options') return Response.json(options)
  if (url.pathname === '/api/imports/3') return Response.json(importReport)
  if (url.pathname === '/api/frames') return Response.json(searchResult)
  if (url.pathname.endsWith('/history')) return Response.json({ items: [change], nextCursor: null })
  if (url.pathname.startsWith('/api/frames/')) {
    return Response.json({ ...frame, frameId: Number(url.pathname.split('/').at(-1)) }, { headers: { ETag: etag } })
  }
  throw new Error(`Unexpected request to ${url.pathname}`)
}

function problem(status: number, title: string, detail: string, errors: object[] = []) {
  return Response.json({ title, detail, errors }, { status, headers: { 'Content-Type': 'application/problem+json' } })
}

beforeEach(() => {
  window.localStorage.clear()
  api.mockReset()
  api.mockImplementation(defaultApi)
  vi.stubGlobal('fetch', api)
})
afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

function CurrentPath() {
  const { pathname, search } = useLocation()
  return <output aria-label="Current path">{pathname + search}</output>
}

function renderAt(path: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const view = render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <App />
        <CurrentPath />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return { ...view, client }
}

describe('app routes', () => {
  it.each([
    ['/frames', 'Frames', 'Frames', 'Frames'],
    ['/frames/new', 'New frame', 'New frame', 'Frames'],
    ['/frames/9007199254740993', 'Frame 9007199254740993', 'Frame 9007199254740993', 'Frames'],
    ['/frames/3000000000/edit', 'Edit frame', 'Edit frame', 'Frames'],
    ['/frames/3000000000/history', 'Frame 3000000000', 'History', 'Frames'],
    ['/imports', 'Import CSV', 'Import CSV', 'Import CSV'],
  ])('opens %s with its breadcrumbs and active rail link', (path, heading, crumb, section) => {
    renderAt(path)

    expect(screen.getByRole('heading', { name: heading, level: 1 })).toBeTruthy()
    const rail = screen.getByRole('navigation', { name: 'Inventory' })
    expect(within(rail).getByRole('link', { name: section }).getAttribute('aria-current')).toBe('page')
    const breadcrumbs = screen.getByRole('navigation', { name: 'Breadcrumb' })
    expect(within(breadcrumbs).getByText(crumb).getAttribute('aria-current')).toBe('page')
  })

  it('redirects the root and follows the new frame and rail links', () => {
    renderAt('/')

    expect(screen.getByLabelText('Current path').textContent).toBe('/frames')
    fireEvent.click(screen.getByRole('link', { name: 'New frame' }))
    expect(screen.getByRole('heading', { name: 'New frame' })).toBeTruthy()
    fireEvent.click(screen.getByRole('link', { name: 'Import CSV' }))
    expect(screen.getByLabelText('Current path').textContent).toBe('/imports')
  })

  it('links frame actions and the parent breadcrumb using the same frame ID', async () => {
    const framePath = '/frames/9007199254740993'
    renderAt(framePath)

    expect((await screen.findByRole('link', { name: 'Edit frame' })).getAttribute('href')).toBe(`${framePath}/edit`)
    fireEvent.click(screen.getByRole('link', { name: 'History' }))
    expect(screen.getByLabelText('Current path').textContent).toBe(`${framePath}/history`)
    fireEvent.click(screen.getByRole('link', { name: 'Frame 9007199254740993' }))
    expect(screen.getByLabelText('Current path').textContent).toBe(framePath)
  })

  it('shows a not-found page with a link back to frames', () => {
    renderAt('/missing')

    expect(screen.getByRole('heading', { name: 'Page not found' })).toBeTruthy()
    fireEvent.click(screen.getByRole('link', { name: 'Go to frames' }))
    expect(screen.getByLabelText('Current path').textContent).toBe('/frames')
  })
})

describe('frame detail', () => {
  it('shows the overview, explicit missing values, and the first three events', async () => {
    renderAt(`/frames/${frameId}`)
    expect(await screen.findByRole('heading', { name: 'Commercials' })).toBeTruthy()
    expect(screen.getByText('000123')).toBeTruthy()
    expect(screen.getAllByText('Not set').length).toBeGreaterThan(0)
    expect(await screen.findByText('Demo operator')).toBeTruthy()
    expect(api.mock.calls.some(([path]) => path === `/api/frames/${frameId}/history?limit=3`)).toBe(true)
    expect(screen.getByRole('link', { name: 'Overview' }).getAttribute('aria-current')).toBe('page')
  })

  it('shows an unknown-frame state for a 404', async () => {
    api.mockImplementation(async (path) => String(path).endsWith('/404')
      ? problem(404, 'Frame not found', 'No frame has this ID.')
      : defaultApi(path))
    renderAt('/frames/404')
    expect(await screen.findByRole('heading', { name: 'Frame not found' })).toBeTruthy()
    expect(screen.queryByRole('link', { name: 'Edit frame' })).toBeNull()
  })
})

describe('frame form', () => {
  it('maps nested server validation errors to their fields and keeps the draft', async () => {
    api.mockImplementation(async (path, init) => init?.method === 'POST'
      ? problem(422, 'Validation failed', 'Check the fields.', [
          { field: 'location.siteName', code: 'INVALID_SITE', message: 'Check the site name.' },
        ])
      : defaultApi(path))
    renderAt('/frames/new')
    expect((screen.getByRole('textbox', { name: 'Frame ID' }) as HTMLInputElement).value).toBe('Assigned on save')
    const name = screen.getByRole('textbox', { name: 'Site name' }) as HTMLInputElement
    fireEvent.change(name, { target: { value: 'Victoria' } })
    fireEvent.click(screen.getByRole('button', { name: 'Create draft' }))
    expect(await screen.findByText('Check the site name.')).toBeTruthy()
    expect(name.getAttribute('aria-invalid')).toBe('true')
    expect(name.value).toBe('Victoria')
  })

  it('checks coordinate pairs and ranges before saving', async () => {
    renderAt('/frames/new')
    const latitude = screen.getByRole('textbox', { name: 'Latitude' })
    fireEvent.change(latitude, { target: { value: '91' } })
    fireEvent.blur(latitude)
    expect(screen.getByText('Enter a value from -90 to 90.')).toBeTruthy()
    expect(screen.getByText('Enter a longitude with the latitude.')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Create draft' }))
    expect(api.mock.calls.some(([, init]) => init?.method === 'POST')).toBe(false)
    fireEvent.change(latitude, { target: { value: '' } })
    expect(screen.queryByText('Enter a longitude with the latitude.')).toBeNull()
  })

  it('opens the authoritative detail after creating an incomplete draft', async () => {
    api.mockImplementation(async (path, init) => init?.method === 'POST'
      ? Response.json({ ...frame, status: 'DRAFT' }, { status: 201, headers: { ETag: etag } })
      : defaultApi(path))
    renderAt('/frames/new')
    fireEvent.click(screen.getByRole('button', { name: 'Create draft' }))
    expect(await screen.findByRole('heading', { name: `Frame ${frameId}` })).toBeTruthy()
    await waitFor(() => expect(api.mock.calls.some(([path, init]) => path === `/api/frames/${frameId}` && !init?.method)).toBe(true))
  })

  it('keeps input and the original edit validator when a concurrent write returns 412', async () => {
    api.mockImplementation(async (path, init) => init?.method === 'PUT'
      ? problem(412, 'Frame version conflict', 'Refresh the frame before trying again.')
      : defaultApi(path))
    renderAt(`/frames/${frameId}/edit`)
    const save = await screen.findByRole<HTMLButtonElement>('button', { name: 'Save changes' })
    expect(save.disabled).toBe(true)
    const description = screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Description' })
    fireEvent.change(description, { target: { value: 'My unsaved edit' } })
    fireEvent.click(save)

    expect(await screen.findByText('This frame changed while you were editing it.')).toBeTruthy()
    expect(description.value).toBe('My unsaved edit')
    expect(screen.getByRole('link', { name: 'View current frame' }).getAttribute('href')).toBe(`/frames/${frameId}`)
    const write = api.mock.calls.find(([, init]) => init?.method === 'PUT')?.[1]
    expect(new Headers(write?.headers).get('If-Match')).toBe(etag)
    expect(JSON.parse(String(write?.body)).externalReferences).toEqual(frame.externalReferences)

    fireEvent.click(screen.getByRole('button', { name: 'Reload latest' }))
    expect(description.value).toBe('My unsaved edit')
    fireEvent.click(screen.getByRole('button', { name: 'Discard changes and reload' }))
    await waitFor(() => expect(description.value).toBe(frame.description))
    expect(save.disabled).toBe(true)
  })

  const latestFrame = {
    ...frame, description: 'Updated elsewhere', version: 2,
    location: { ...frame.location, siteName: 'Updated site' },
  }
  const latestEtag = `"frame-${frameId}-v2"`
  const conflictMessage = 'This frame changed while you were editing it.'

  async function refetchLatestFrame(client: QueryClient) {
    api.mockImplementation(async (path, init) => {
      if (path !== `/api/frames/${frameId}`) return defaultApi(path)
      if (init?.method === 'PUT') return Response.json({ ...latestFrame, version: 3 })
      return Response.json(latestFrame, { headers: { ETag: latestEtag } })
    })
    await act(async () => {
      await client.invalidateQueries({ queryKey: frameDetailQuery(frameId).queryKey })
    })
  }

  it.each(['untouched', 'undone'])('adopts a newer frame and ETag when an edit is %s', async (state) => {
    const { client } = renderAt(`/frames/${frameId}/edit`)
    const description = await screen.findByRole<HTMLTextAreaElement>('textbox', { name: 'Description' })
    const save = screen.getByRole<HTMLButtonElement>('button', { name: 'Save changes' })
    if (state === 'undone') {
      fireEvent.change(description, { target: { value: 'Temporary edit' } })
      expect(save.disabled).toBe(false)
      fireEvent.change(description, { target: { value: frame.description } })
    }
    expect(save.disabled).toBe(true)

    await refetchLatestFrame(client)

    await waitFor(() => expect(description.value).toBe(latestFrame.description))
    expect(screen.queryByText(conflictMessage)).toBeNull()
    expect(save.disabled).toBe(true)
    fireEvent.change(description, { target: { value: 'My next edit' } })
    fireEvent.click(save)
    await screen.findByRole('heading', { name: `Frame ${frameId}` })
    const write = api.mock.calls.find(([, init]) => init?.method === 'PUT')?.[1]
    expect(new Headers(write?.headers).get('If-Match')).toBe(latestEtag)
    expect(JSON.parse(String(write?.body)).location.siteName).toBe(latestFrame.location.siteName)
  })

  it('preserves a dirty edit and shows the conflict banner until the edit is undone', async () => {
    const { client } = renderAt(`/frames/${frameId}/edit`)
    const description = await screen.findByRole<HTMLTextAreaElement>('textbox', { name: 'Description' })
    const save = screen.getByRole<HTMLButtonElement>('button', { name: 'Save changes' })
    fireEvent.change(description, { target: { value: 'My unsaved edit' } })

    await refetchLatestFrame(client)

    expect(await screen.findByText(conflictMessage)).toBeTruthy()
    expect(description.value).toBe('My unsaved edit')
    expect(save.disabled).toBe(true)

    fireEvent.change(description, { target: { value: frame.description } })
    expect(description.value).toBe(latestFrame.description)
    expect(screen.queryByText(conflictMessage)).toBeNull()
    expect(save.disabled).toBe(true)
  })

  it('shows the saved edit while fetching a fresh validator for reopening the form', async () => {
    const updated = { ...frame, description: 'Saved new description', version: 2 }
    const nextEtag = '"frame-3000000000-v2"'
    let wrote = false
    let finishRead: (() => void) | undefined
    const freshRead = new Promise<void>((resolve) => { finishRead = resolve })
    api.mockImplementation(async (path, init) => {
      if (init?.method === 'PUT') {
        wrote = true
        return Response.json(updated)
      }
      if (wrote && path === `/api/frames/${frameId}`) {
        await freshRead
        return Response.json(updated, { headers: { ETag: nextEtag } })
      }
      return defaultApi(path)
    })
    renderAt(`/frames/${frameId}/edit`)
    fireEvent.change(await screen.findByRole('textbox', { name: 'Description' }), {
      target: { value: updated.description },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))

    const editLink = await screen.findByRole('link', { name: 'Edit frame' })
    expect(screen.getByText(updated.description)).toBeTruthy()
    fireEvent.click(editLink)
    expect(await screen.findByText('Loading frame…')).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Save changes' })).toBeNull()
    finishRead?.()
    const description = await screen.findByRole<HTMLTextAreaElement>('textbox', { name: 'Description' })
    expect(description.value).toBe(updated.description)
    fireEvent.change(description, { target: { value: 'A second edit' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    expect(await screen.findByRole('heading', { name: `Frame ${frameId}` })).toBeTruthy()
    const writes = api.mock.calls.filter(([, init]) => init?.method === 'PUT')
    expect(new Headers(writes[1][1]?.headers).get('If-Match')).toBe(nextEtag)
  })
})

describe('frame history', () => {
  it('renders labelled diffs, London timestamps, and links import jobs', async () => {
    renderAt(`/frames/${frameId}/history`)
    const event = (await screen.findByText('Original site')).closest('li')
    expect(event).toBeTruthy()
    if (!event) throw new Error('Expected a history event')
    expect(within(event).getByText('Site name')).toBeTruthy()
    expect(within(event).getByText('Victoria station')).toBeTruthy()
    expect(within(event).getByText('updated the frame by CSV import')).toBeTruthy()
    expect(event.querySelector('time')?.textContent).toContain('13:00')
    const job = within(event).getByRole('link', { name: 'Import job 3' })
    expect(job.getAttribute('href')).toBe('/imports?id=3')
    fireEvent.click(job)
    expect(await screen.findByRole('heading', { name: 'Import report' })).toBeTruthy()
  })

  it('keeps an empty text audit value distinct from a missing value', async () => {
    api.mockImplementation(async (path) => String(path).includes('/history')
      ? Response.json({ items: [{ ...change, fieldChanges: [{ field: 'description', label: 'Description', from: null, to: '' }] }],
        nextCursor: null })
      : defaultApi(path))
    renderAt(`/frames/${frameId}/history`)
    const row = (await screen.findByText('Description')).closest<HTMLElement>('.diff-row')
    if (!row) throw new Error('Expected a labelled diff')
    expect(within(row).getByText('Not set')).toBeTruthy()
    expect(within(row).getByText('Empty text')).toBeTruthy()
  })

  it('requests the source in the URL and loads older events with its cursor', async () => {
    api.mockImplementation(async (path) => {
      const query = new URL(String(path), 'http://test')
      if (query.pathname.endsWith('/history') && query.searchParams.get('source') === 'UI') {
        return query.searchParams.has('cursor')
          ? Response.json({ items: [{ ...change, id: 2, source: 'UI', actor: 'Older operator' }], nextCursor: null })
          : Response.json({ items: [{ ...change, source: 'UI' }], nextCursor: 'older/+events' })
      }
      return defaultApi(path)
    })
    renderAt(`/frames/${frameId}/history`)
    fireEvent.change(await screen.findByRole('combobox', { name: 'Source' }), { target: { value: 'UI' } })
    expect(screen.getByLabelText('Current path').textContent).toBe(`/frames/${frameId}/history?source=UI`)
    fireEvent.click(await screen.findByRole('button', { name: 'Load older changes' }))
    expect(await screen.findByText('Older operator')).toBeTruthy()
    expect(api.mock.calls.some(([path]) => String(path).includes('source=UI&cursor=older%2F%2Bevents'))).toBe(true)
  })

  it('retries a failed history request and shows an empty filtered page', async () => {
    let completeFirstRequest: (response: Response) => void = () => { throw new Error('History request did not start') }
    const firstResponse = new Promise<Response>((resolve) => { completeFirstRequest = resolve })
    const historyPath = `/api/frames/${frameId}/history?source=UI`
    let response = firstResponse
    api.mockImplementation(async (path) => path === historyPath ? response : defaultApi(path))

    renderAt(`/frames/${frameId}/history?source=UI`)

    expect(await screen.findByText('Loading history…')).toBeTruthy()
    completeFirstRequest(problem(503, 'History is temporarily unavailable', 'Try again shortly.'))
    expect((await screen.findByRole('alert')).textContent).toContain('History is temporarily unavailable')

    response = Promise.resolve(Response.json({ items: [], nextCursor: null }))
    fireEvent.click(screen.getByRole('button', { name: 'Retry history' }))

    expect(await screen.findByText('No changes match this source.')).toBeTruthy()
    expect(screen.queryByRole('alert')).toBeNull()
  })
})

describe('CSV import', () => {
  it('renders the four report counts, rows to fix, warnings, and truncation', async () => {
    renderAt('/imports?id=3')
    const report = await screen.findByRole('region', { name: 'Import report' })
    expect(within(report).getByText('Completed with errors')).toBeTruthy()
    expect(within(report).getByText('Total CSV rows: 100')).toBeTruthy()
    for (const [label, count] of [['Created', '40'], ['Updated', '15'], ['Unchanged', '42'], ['Invalid', '3']]) {
      expect(within(report).getByText(label).nextElementSibling?.textContent).toBe(count)
    }
    const errors = within(report).getByRole('region', { name: 'Rows to fix' })
    expect(within(errors).getByRole('cell', { name: '15' })).toBeTruthy()
    expect(within(errors).getByText('Postcode is too long.')).toBeTruthy()
    const warnings = within(report).getByRole('region', { name: 'Warnings' })
    expect(within(warnings).getByText('Check the status.')).toBeTruthy()
    expect(within(report).getByRole('heading', { name: 'Warnings (2)' })).toBeTruthy()
    expect(within(report).getByText(/up to 100 issues/)).toBeTruthy()
    expect(screen.getByText('No imports from this browser yet.')).toBeTruthy()
  })

  it('rejects an oversized drop and accepts exactly 10 MiB, then polls to completion', async () => {
    const exact = new File(['csv'], 'inventory.csv', { type: 'text/csv' })
    const oversized = new File(['csv'], 'large.csv', { type: 'text/csv' })
    Object.defineProperty(exact, 'size', { value: 10_485_760 })
    Object.defineProperty(oversized, 'size', { value: 10_485_761 })
    let getCount = 0
    let accept: ((response: Response) => void) | undefined
    const running = { ...importReport, status: 'RUNNING', issues: [] }
    api.mockImplementation(async (path, init) => {
      if (path === '/api/imports' && init?.method === 'POST') return new Promise((resolve) => { accept = resolve })
      if (path === '/api/imports/3') {
        getCount++
        if (getCount === 1) return Response.json(running)
        if (getCount === 2) return problem(503, 'Import report temporarily unavailable', 'Try again shortly.')
      }
      return defaultApi(path)
    })
    const { unmount } = renderAt('/imports')
    const drop = screen.getByRole('group', { name: 'CSV drop area' })
    const upload = screen.getByRole<HTMLButtonElement>('button', { name: 'Upload CSV' })
    fireEvent.drop(drop, { dataTransfer: { files: [oversized] } })
    expect(screen.getByRole('alert').textContent).toContain('10 MiB')
    expect(upload.disabled).toBe(true)
    fireEvent.drop(drop, { dataTransfer: { files: [exact] } })
    fireEvent.click(upload)
    expect((await screen.findByRole<HTMLButtonElement>('button', { name: 'Uploading…' })).disabled).toBe(true)
    accept?.(Response.json({ ...running, status: 'PENDING' }, { status: 202 }))

    await waitFor(() => expect(screen.getByLabelText('Current path').textContent).toBe('/imports?id=3'))
    expect(await screen.findByText('Processing')).toBeTruthy()
    expect(await screen.findByText('Import report temporarily unavailable', {}, { timeout: 2500 })).toBeTruthy()
    expect(await screen.findByText('Completed with errors', {}, { timeout: 2500 })).toBeTruthy()
    expect(getCount).toBe(3)
    const write = api.mock.calls.find(([, init]) => init?.method === 'POST')?.[1]
    expect(new Headers(write?.headers).get('X-User')).toBe('Guest')
    expect(screen.getByRole('link', { name: 'inventory.csv' }).getAttribute('href')).toBe('/imports?id=3')
    unmount()
    renderAt('/imports')
    expect(screen.getByRole('link', { name: 'inventory.csv' })).toBeTruthy()
  })

  it('shows structured bad-file errors in the red banner', async () => {
    api.mockImplementation(async (path, init) => init?.method === 'POST'
      ? problem(422, 'CSV header is invalid', 'The CSV header does not match the supported import format.', [
          { field: 'frame_id', code: 'MISSING', message: 'The required header is missing.' },
        ])
      : defaultApi(path))
    renderAt('/imports')
    fireEvent.change(screen.getByLabelText('CSV file'), { target: { files: [new File(['bad'], 'bad.csv')] } })
    fireEvent.click(screen.getByRole('button', { name: 'Upload CSV' }))
    const alert = await screen.findByRole('alert')
    expect(alert.classList.contains('error-banner')).toBe(true)
    expect(alert.textContent).toContain('CSV header is invalid')
    expect(alert.textContent).toContain('frame_id: The required header is missing.')
  })
})

describe('frame search', () => {
  it('retries an unavailable search with the same filters and shows an empty result', async () => {
    const emptyResult: FrameSearchResponse = { ...searchResult, items: [], total: 0, nextCursor: null }
    const failedResponse = problem(503, 'Search is temporarily unavailable', 'Try again shortly.')
    let response = failedResponse
    api.mockImplementation(async (path) => {
      const url = new URL(String(path), 'http://test')
      return url.pathname === '/api/frames' && url.searchParams.get('region') === 'London'
        ? response
        : defaultApi(path)
    })

    renderAt('/frames?region=London')

    expect(screen.getByText('Loading frames…')).toBeTruthy()
    expect((await screen.findByRole('alert')).textContent).toContain('Search is temporarily unavailable')

    response = Response.json(emptyResult)
    fireEvent.click(screen.getByRole('button', { name: 'Retry search' }))

    expect(await screen.findByText('No frames match the search.')).toBeTruthy()
    expect(screen.getByLabelText('Current path').textContent).toBe('/frames?region=London')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('renders server rows and writes selected facets to the URL', async () => {
    renderAt('/frames')
    const link = await screen.findByRole('link', { name: frameId })
    expect(link.getAttribute('href')).toBe(`/frames/${frameId}`)
    expect(screen.getByText('Station concourse panel')).toBeTruthy()

    fireEvent.click(screen.getByRole('checkbox', { name: 'London' }))
    expect(screen.getByLabelText('Current path').textContent).toBe('/frames?region=London')
    await waitFor(() => expect(api.mock.calls.some(([path]) => String(path).includes('region=London'))).toBe(true))
    fireEvent.click(screen.getByRole('button', { name: 'Remove London' }))
    expect(screen.getByLabelText('Current path').textContent).toBe('/frames')
  })

  it('debounces search text before updating the URL', async () => {
    renderAt('/frames?status=LIVE')
    const input = screen.getByRole<HTMLInputElement>('searchbox', { name: 'Search frames' })
    fireEvent.change(input, { target: { value: 'station ' } })
    expect(screen.getByLabelText('Current path').textContent).toBe('/frames?status=LIVE')
    await waitFor(() => expect(screen.getByLabelText('Current path').textContent).toBe('/frames?status=LIVE&q=station'))
    expect(input.value).toBe('station ')
    fireEvent.change(input, { target: { value: input.value + 'panel' } })
    await waitFor(() => expect(screen.getByLabelText('Current path').textContent).toBe('/frames?status=LIVE&q=station+panel'))
  })

  it('uses the next cursor and recovers from expiry with filters intact', async () => {
    api.mockImplementation(async (path) => {
      if (String(path).includes('cursor=')) {
        return problem(400, 'Invalid query parameter', 'The cursor has expired.', [{ field: 'cursor', code: 'INVALID_PARAMETER', message: 'Expired' }])
      }
      return defaultApi(path)
    })
    renderAt('/frames?region=London')
    fireEvent.click(await screen.findByRole('button', { name: 'Next' }))
    expect(screen.getByLabelText('Current path').textContent).toBe('/frames?region=London&cursor=next%2F%2Bcursor&page=2')
    fireEvent.click(await screen.findByRole('button', { name: 'Return to page 1' }))
    expect(screen.getByLabelText('Current path').textContent).toBe('/frames?region=London')
  })
})

describe('audit attribution', () => {
  it('defaults to Guest and restores the saved name on remount', () => {
    const { unmount } = renderAt('/frames')
    const trigger = screen.getByRole('button', { name: 'Acting as Guest' })
    fireEvent.click(trigger)
    const name = screen.getByRole('textbox', { name: 'Acting name' })
    expect(document.activeElement).toBe(name)

    fireEvent.change(name, { target: { value: '  Demo operator  ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save name' }))
    expect(document.activeElement).toBe(trigger)
    expect(screen.getByRole('button', { name: 'Acting as Demo operator' })).toBeTruthy()

    unmount()
    renderAt('/imports')
    expect(screen.getByRole('button', { name: 'Acting as Demo operator' })).toBeTruthy()
  })

  it.each(['   ', 'a'.repeat(101), '李'])('keeps Guest active after saving an invalid name', (value) => {
    renderAt('/frames')
    const trigger = screen.getByRole('button', { name: 'Acting as Guest' })
    fireEvent.click(trigger)
    const name = screen.getByRole('textbox', { name: 'Acting name' })
    fireEvent.change(name, { target: { value } })
    fireEvent.click(screen.getByRole('button', { name: 'Save name' }))

    expect(screen.getByRole('alert').textContent).toBeTruthy()
    expect(name.getAttribute('aria-invalid')).toBe('true')
    expect(screen.getByRole('button', { name: 'Acting as Guest' })).toBe(trigger)
    fireEvent.keyDown(name, { key: 'Escape' })
    expect(screen.queryByRole('textbox', { name: 'Acting name' })).toBeNull()
    expect(document.activeElement).toBe(trigger)
  })

  it('provides the saved actor to a route making a write', () => {
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValueOnce(Response.json({ frameId: 3000000000 }))
    vi.stubGlobal('fetch', fetchMock)

    function WriteProbe() {
      const { actingUser } = useOutletContext<AppShellContext>()
      return <button onClick={() => { void createFrame({ status: 'DRAFT' }, actingUser) }}>Submit draft</button>
    }

    render(
      <MemoryRouter>
        <Routes>
          <Route element={<AppShell crumbs={[{ label: 'Frames' }]} />}>
            <Route index element={<WriteProbe />} />
          </Route>
        </Routes>
      </MemoryRouter>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Acting as Guest' }))
    fireEvent.change(screen.getByRole('textbox', { name: 'Acting name' }), { target: { value: 'Zoë' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save name' }))
    fireEvent.click(screen.getByRole('button', { name: 'Submit draft' }))

    const [path, options] = fetchMock.mock.calls[0]
    expect(path).toBe('/api/frames')
    expect(new Headers(options?.headers).get('X-User')).toBe('Zoë')
  })
})
