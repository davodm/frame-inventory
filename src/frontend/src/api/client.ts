import { isInteger, parse, stringify } from 'lossless-json'

export type Int64 = number | bigint

export interface FieldError {
  field: string
  code: string
  message: string
}

interface ErrorDetails {
  status: number | null
  title: string
  detail: string
  fieldErrors?: FieldError[]
  code?: string
  requestId?: string
}

export class ApiError extends Error {
  readonly status: number | null
  readonly title: string
  readonly detail: string
  readonly fieldErrors: readonly FieldError[]
  readonly code?: string
  readonly requestId?: string

  constructor(details: ErrorDetails, options?: ErrorOptions) {
    super(details.detail, options)
    this.name = 'ApiError'
    this.status = details.status
    this.title = details.title
    this.detail = details.detail
    this.fieldErrors = details.fieldErrors ?? []
    this.code = details.code
    this.requestId = details.requestId
  }
}

type RequestOptions = { signal?: AbortSignal } & (
  | { method?: 'GET' }
  | { method: 'POST'; actor: string; body: object }
  | { method: 'PUT'; actor: string; body: object; ifMatch: string }
)

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function nonblankString(value: unknown): string | undefined {
  return typeof value === 'string' && value.trim() ? value : undefined
}

function isFieldError(value: unknown): value is FieldError {
  return isRecord(value) && typeof value.field === 'string'
    && typeof value.code === 'string' && typeof value.message === 'string'
}

function readProblem(response: Response, text: string): ApiError {
  const contentType = response.headers.get('Content-Type')?.split(';')[0].trim().toLowerCase()
  let problem: unknown
  if (contentType === 'application/problem+json') {
    try {
      problem = JSON.parse(text)
    } catch {
      // A proxy or an interrupted response can leave an unreadable problem body.
    }
  }

  const body = isRecord(problem) ? problem : {}
  return new ApiError({
    status: response.status,
    title: nonblankString(body.title) ?? (response.statusText || 'Request failed'),
    detail: nonblankString(body.detail) ?? 'The server could not complete the request.',
    fieldErrors: Array.isArray(body.errors) ? body.errors.filter(isFieldError) : [],
    code: nonblankString(body.code),
    requestId: nonblankString(body.traceId),
  })
}

function parseNumber(token: string): Int64 {
  const value = Number(token)
  return isInteger(token) && !Number.isSafeInteger(value) ? BigInt(token) : value
}

function checkNumber(_key: string, value: unknown): unknown {
  if (typeof value === 'number' && Number.isInteger(value) && !Number.isSafeInteger(value)) {
    throw new RangeError('Use bigint to send integers outside the safe JavaScript range.')
  }
  return value
}

export async function request<T>(
  path: `/api/${string}`,
  options: RequestOptions = {},
): Promise<{ data: T; headers: Headers }> {
  const headers = new Headers({ Accept: 'application/json, application/problem+json' })
  let body: BodyInit | undefined
  if (options.method === 'POST' || options.method === 'PUT') {
    headers.set('X-User', options.actor)
    if (options.body instanceof FormData) {
      body = options.body
    } else {
      headers.set('Content-Type', 'application/json')
      body = stringify(options.body, checkNumber)
    }
  }
  if (options.method === 'PUT') {
    headers.set('If-Match', options.ifMatch)
  }

  let response: Response
  let text: string
  try {
    response = await fetch(path, { method: options.method, headers, body, signal: options.signal })
    text = await response.text()
  } catch (cause) {
    if (options.signal?.aborted || (cause instanceof Error && cause.name === 'AbortError')) {
      throw cause
    }
    throw new ApiError({
      status: null,
      title: 'Connection error',
      detail: 'Could not reach the frame inventory service. Try again.',
    }, { cause })
  }

  if (!response.ok) {
    throw readProblem(response, text)
  }

  try {
    return { data: parse(text, undefined, { parseNumber }) as T, headers: response.headers }
  } catch (cause) {
    throw new ApiError({
      status: response.status,
      title: 'Invalid server response',
      detail: 'The frame inventory service returned an unreadable response.',
    }, { cause })
  }
}
