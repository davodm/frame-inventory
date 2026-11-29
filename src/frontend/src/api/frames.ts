import { request } from './client'
import type { Int64 } from './client'

export type FrameStatus = 'DRAFT' | 'LIVE' | 'PENDING' | 'MAINTENANCE' | 'BLOCKED'
export type FrameEnvironment = 'ROADSIDE' | 'UNDERGROUND' | 'RAIL' | 'AIRPORT'
export type DisplayType = 'CLASSIC' | 'DIGITAL'
export type SizeClass = 'SMALL' | 'MEDIUM' | 'LARGE' | 'EXTRA_LARGE'
export type PricingGrade = 'CORE' | 'PREMIUM' | 'PLATINUM'
export type ChangeSource = 'UI' | 'CSV_IMPORT'

export type ExternalReference = {
  system: 'PRICING'
  type: 'PRICE_ENTITY'
  value: string
} | {
  system: 'BROADSIGN'
  type: 'DISPLAY_UNIT' | 'FRAME' | 'DOMAIN'
  value: string
}

export interface Coordinates {
  latitude: number
  longitude: number
}

export interface FrameLocation {
  siteNo: string | null
  inventorySiteNo: Int64 | null
  siteName: string | null
  address: string | null
  region: string | null
  countryCode: string | null
  town: string | null
  postcode: string | null
  coordinates: Coordinates | null
  environment: FrameEnvironment | null
  distanceToClosestSchool: number | null
  panelNumber: string | null
}

export interface FrameFormat {
  formatCode: string | null
  sizeGroupCode: string | null
  displayType: DisplayType | null
  illuminationTypeId: 1 | 2 | 3 | null
  numberOfSlots: number | null
  sizeCode: string | null
  aspectRatioCode: string | null
  pixelHeight: number | null
  pixelWidth: number | null
  sizeClass: SizeClass | null
}

export interface FrameCommercial {
  impactWeight: number | null
  productionRateCard: number | null
  pricingGrade: PricingGrade | null
  premium: boolean | null
}

export interface Frame {
  frameId: Int64
  description: string | null
  status: FrameStatus
  statusReason: string | null
  createdAt: string
  updatedAt: string
  version: Int64
  location: FrameLocation
  format: FrameFormat
  commercial: FrameCommercial
  externalReferences: ExternalReference[]
  linkedFrameIds: Int64[]
}

interface FrameWriteFields {
  description?: string | null
  statusReason?: string | null
}

export interface CreateFrameRequest extends FrameWriteFields {
  status: 'DRAFT'
  location?: Partial<FrameLocation> | null
  format?: Partial<Omit<FrameFormat, 'sizeGroupCode'>> | null
  commercial?: Partial<FrameCommercial> | null
  externalReferences?: readonly ExternalReference[] | null
}

export interface ReplaceFrameRequest extends FrameWriteFields {
  status: FrameStatus
  location: Partial<FrameLocation>
  format: Partial<Omit<FrameFormat, 'sizeGroupCode'>>
  commercial: Partial<FrameCommercial>
  externalReferences: readonly ExternalReference[]
}

export interface FrameSearchParams {
  q?: string
  environment?: readonly FrameEnvironment[]
  region?: readonly string[]
  status?: readonly FrameStatus[]
  type?: readonly DisplayType[]
  minSchoolDistance?: number
  maxSchoolDistance?: number
  sort?: 'updatedAt:asc' | 'updatedAt:desc' | 'frameId:asc' | 'frameId:desc'
  cursor?: string
  limit?: number
}

export interface FrameSearchItem {
  frameId: Int64
  description: string | null
  status: FrameStatus
  siteName: string | null
  address: string | null
  town: string | null
  region: string | null
  postcode: string | null
  environment: FrameEnvironment | null
  type: DisplayType | null
  formatCode: string | null
  distanceToClosestSchool: number | null
  updatedAt: string
  version: Int64
}

export interface FrameSearchResponse {
  items: FrameSearchItem[]
  total: Int64
  limit: number
  nextCursor: string | null
  facets: Record<'environment' | 'region' | 'status' | 'type', Record<string, Int64>>
}

export interface FrameHistoryParams {
  source?: ChangeSource
  cursor?: string
  limit?: number
}

export interface FrameHistoryItem {
  id: Int64
  frameId: Int64
  frameVersion: Int64
  type: 'CREATED' | 'UPDATED'
  source: ChangeSource
  actor: string
  changedAt: string
  importJobId: Int64 | null
  fieldChanges: Array<{
    field: string
    label: string
    from: string | null
    to: string | null
  }>
}

export interface FrameHistoryResponse {
  items: FrameHistoryItem[]
  nextCursor: string | null
}

export interface FrameOptions {
  statuses: FrameStatus[]
  displayTypes: DisplayType[]
  environments: FrameEnvironment[]
  sizeClasses: SizeClass[]
  pricingGrades: PricingGrade[]
  regions: string[]
  towns: Array<{ region: string | null; town: string }>
  formats: Array<{ formatCode: string; sizeGroupCode: string }>
}

function queryString(params: FrameSearchParams | FrameHistoryParams): string {
  const query = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (Array.isArray(value)) {
      for (const item of value) query.append(key, item)
    } else if (value !== undefined) {
      query.set(key, String(value))
    }
  }
  return query.size ? `?${query.toString()}` : ''
}

export async function searchFrames(params: FrameSearchParams = {}, signal?: AbortSignal) {
  const { data } = await request<FrameSearchResponse>(`/api/frames${queryString(params)}`, { signal })
  return data
}

export async function getFrame(frameId: string, signal?: AbortSignal) {
  const { data, headers } = await request<Frame>(`/api/frames/${encodeURIComponent(frameId)}`, { signal })
  return { frame: data, etag: headers.get('ETag') }
}

export async function createFrame(body: CreateFrameRequest, actor: string, signal?: AbortSignal) {
  const { data, headers } = await request<Frame>('/api/frames', { method: 'POST', body, actor, signal })
  return { frame: data, etag: headers.get('ETag'), location: headers.get('Location') }
}

export async function replaceFrame(
  frameId: string,
  body: ReplaceFrameRequest,
  actor: string,
  etag: string,
  signal?: AbortSignal,
) {
  const { data } = await request<Frame>(`/api/frames/${encodeURIComponent(frameId)}`, {
    method: 'PUT',
    body,
    actor,
    ifMatch: etag,
    signal,
  })
  return data
}

export async function getFrameHistory(frameId: string, params: FrameHistoryParams = {}, signal?: AbortSignal) {
  const { data } = await request<FrameHistoryResponse>(
    `/api/frames/${encodeURIComponent(frameId)}/history${queryString(params)}`,
    { signal },
  )
  return data
}

export async function getFrameOptions(signal?: AbortSignal) {
  const { data } = await request<FrameOptions>('/api/meta/options', { signal })
  return data
}
