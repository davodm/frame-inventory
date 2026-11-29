import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, request } from './client'
import { createFrame, getFrame, getFrameHistory, getFrameOptions, replaceFrame, searchFrames } from './frames'
import { getImport, submitImport } from './imports'

const fetchMock = vi.fn<typeof fetch>()

beforeEach(() => {
  fetchMock.mockReset()
  vi.stubGlobal('fetch', fetchMock)
})

afterEach(() => vi.unstubAllGlobals())

describe('API errors', () => {
  it('preserves ProblemDetail fields and uses the actual HTTP status', async () => {
    const fieldError = { field: 'location.coordinates', code: 'REQUIRED', message: 'Enter both coordinates.' }
    fetchMock.mockResolvedValueOnce(Response.json({
      status: 400,
      title: 'Invalid frame',
      detail: 'Correct the highlighted fields.',
      code: 'VALIDATION_FAILED',
      traceId: 'trace-123',
      errors: [fieldError, null, { field: 42 }],
    }, { status: 422, headers: { 'Content-Type': 'application/problem+json; charset=utf-8' } }))

    const error: unknown = await request('/api/frames').catch((cause: unknown) => cause)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({
      status: 422,
      title: 'Invalid frame',
      detail: 'Correct the highlighted fields.',
      message: 'Correct the highlighted fields.',
      code: 'VALIDATION_FAILED',
      requestId: 'trace-123',
      fieldErrors: [fieldError],
    })
  })

  it.each([
    ['a malformed problem body', '{', 'application/problem+json'],
    ['an HTML response', '<html>Proxy details</html>', 'text/html'],
  ])('uses a safe fallback for %s', async (_description, body, contentType) => {
    fetchMock.mockResolvedValueOnce(new Response(body, {
      status: 502,
      headers: { 'Content-Type': contentType },
    }))

    await expect(request('/api/frames')).rejects.toMatchObject({
      status: 502,
      title: 'Request failed',
      detail: 'The server could not complete the request.',
      fieldErrors: [],
      requestId: undefined,
    })
  })

  it('reports unreadable success responses', async () => {
    fetchMock.mockResolvedValueOnce(new Response('<html>', { status: 200 }))

    await expect(request('/api/frames')).rejects.toMatchObject({
      status: 200,
      title: 'Invalid server response',
    })
  })

  it('reports a network failure without an HTTP status', async () => {
    fetchMock.mockRejectedValueOnce(new TypeError('Failed to fetch'))

    await expect(request('/api/frames')).rejects.toMatchObject({
      status: null,
      title: 'Connection error',
      detail: 'Could not reach the frame inventory service. Try again.',
    })
  })

  it('forwards the signal and preserves cancellation', async () => {
    const controller = new AbortController()
    controller.abort()
    fetchMock.mockRejectedValueOnce(controller.signal.reason)

    await expect(searchFrames({}, controller.signal)).rejects.toBe(controller.signal.reason)
    expect(fetchMock).toHaveBeenCalledWith('/api/frames', expect.objectContaining({ signal: controller.signal }))
  })
})

describe('API contracts', () => {
  it('encodes repeated search filters, zero bounds, and opaque cursors', async () => {
    const cursor = 'a+b/c='
    fetchMock.mockResolvedValueOnce(Response.json({ items: [], nextCursor: null }))
    await searchFrames({
      region: ['London', 'South East'],
      type: ['CLASSIC', 'DIGITAL'],
      status: ['DRAFT'],
      environment: ['RAIL'],
      minSchoolDistance: 0,
      cursor,
    })

    const [path, options] = fetchMock.mock.calls[0]
    const url = new URL(String(path), 'http://localhost')
    expect(url.pathname).toBe('/api/frames')
    expect(url.searchParams.getAll('region')).toEqual(['London', 'South East'])
    expect(url.searchParams.getAll('type')).toEqual(['CLASSIC', 'DIGITAL'])
    expect(url.searchParams.get('status')).toBe('DRAFT')
    expect(url.searchParams.get('environment')).toBe('RAIL')
    expect(url.searchParams.get('minSchoolDistance')).toBe('0')
    expect(url.searchParams.get('cursor')).toBe(cursor)
    expect(new Headers(options?.headers).has('X-User')).toBe(false)
  })

  it('round-trips a 64-bit site number as a JSON number and preserves the create validator', async () => {
    const frameId = '3000000000'
    const etag = '"frame-3000000000-v0"'
    const inventorySiteNo = 9223372036854775807n
    const body = `{"frameId":${frameId},"location":{"inventorySiteNo":${inventorySiteNo}},"version":0}`
    fetchMock
      .mockResolvedValueOnce(new Response(body, { headers: { ETag: etag } }))
      .mockResolvedValueOnce(new Response(body, {
        status: 201,
        headers: { ETag: etag, Location: `/api/frames/${frameId}` },
      }))

    const fetched = await getFrame(frameId)
    expect(fetched.etag).toBe(etag)
    expect(fetched.frame.frameId).toBe(3000000000)
    expect(fetched.frame.location.inventorySiteNo).toBe(inventorySiteNo)

    const created = await createFrame({
      status: 'DRAFT',
      location: { inventorySiteNo: fetched.frame.location.inventorySiteNo },
    }, 'Guest')
    const [, options] = fetchMock.mock.calls[1]
    const headers = new Headers(options?.headers)
    expect(options?.method).toBe('POST')
    expect(options?.body).toContain('"inventorySiteNo":9223372036854775807')
    expect(headers.get('Content-Type')).toBe('application/json')
    expect(headers.get('X-User')).toBe('Guest')
    expect(created).toMatchObject({ etag, location: `/api/frames/${frameId}` })
  })

  it('rejects a rounded numeric input before sending a write', async () => {
    await expect(createFrame({ status: 'DRAFT', location: {
      inventorySiteNo: Number.MAX_SAFE_INTEGER + 1,
    } }, 'Guest')).rejects.toBeInstanceOf(RangeError)
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('sends the strong edit validator and actor', async () => {
    const etag = '"frame-3000000000-v0"'
    fetchMock.mockResolvedValueOnce(Response.json({ frameId: 3000000000, version: 1 }))

    await expect(replaceFrame('3000000000', {
      status: 'DRAFT', location: {}, format: {}, commercial: {}, externalReferences: [],
    }, 'Demo operator', etag)).resolves.toMatchObject({ version: 1 })

    const [path, options] = fetchMock.mock.calls[0]
    const headers = new Headers(options?.headers)
    expect(path).toBe('/api/frames/3000000000')
    expect(options?.method).toBe('PUT')
    expect(headers.get('If-Match')).toBe(etag)
    expect(headers.get('X-User')).toBe('Demo operator')
  })

  it('uses the frame history and options endpoints', async () => {
    fetchMock
      .mockResolvedValueOnce(Response.json({ items: [], nextCursor: null }))
      .mockResolvedValueOnce(Response.json({ statuses: ['DRAFT'] }))

    await getFrameHistory('9007199254740993', { source: 'CSV_IMPORT', limit: 10, cursor: 'next+page' })
    await expect(getFrameOptions()).resolves.toMatchObject({ statuses: ['DRAFT'] })
    expect(fetchMock.mock.calls.map(([path]) => path)).toEqual([
      '/api/frames/9007199254740993/history?source=CSV_IMPORT&limit=10&cursor=next%2Bpage',
      '/api/meta/options',
    ])
  })

  it('uploads a multipart file and keeps its job location', async () => {
    const file = new File(['frame_id\n7'], 'inventory.csv', { type: 'text/csv' })
    fetchMock
      .mockResolvedValueOnce(Response.json({ id: 1, status: 'PENDING' }, {
        status: 202,
        headers: { Location: '/api/imports/1' },
      }))
      .mockResolvedValueOnce(Response.json({ id: 1, status: 'SUCCEEDED' }))

    const { job, location } = await submitImport(file, 'Import operator')
    const [path, options] = fetchMock.mock.calls[0]
    const headers = new Headers(options?.headers)
    expect(path).toBe('/api/imports')
    expect(options?.method).toBe('POST')
    expect(options?.body).toBeInstanceOf(FormData)
    expect((options?.body as FormData).get('file')).toBe(file)
    expect(headers.has('Content-Type')).toBe(false)
    expect(headers.get('X-User')).toBe('Import operator')
    expect(location).toBe('/api/imports/1')
    await expect(getImport(String(job.id))).resolves.toMatchObject({ status: 'SUCCEEDED' })
    expect(fetchMock.mock.calls[1][0]).toBe('/api/imports/1')
  })
})
