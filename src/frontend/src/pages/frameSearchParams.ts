import type { FrameSearchParams } from '../api/frames'

export const filterKeys = ['region', 'environment', 'status', 'type'] as const
export const distanceKeys = ['minSchoolDistance', 'maxSchoolDistance'] as const
export const pageSizes = [25, 50, 100]
type Page = { number: number; cursor: string | null }

export function readPage(params: URLSearchParams): Page {
  const cursor = params.get('cursor')
  const pageNumber = Number(params.get('page'))
  return {
    number: cursor && Number.isSafeInteger(pageNumber) && pageNumber > 1 ? pageNumber : 1,
    cursor,
  }
}

export function searchParamsForApi(params: URLSearchParams): FrameSearchParams {
  const limit = Number(params.get('limit'))
  const sort = params.get('sort')
  const distance = (key: typeof distanceKeys[number]) => {
    const raw = params.get(key)
    if (raw === null || !/^\d+$/.test(raw)) return undefined
    const number = Number(raw)
    return number <= 2_147_483_647 ? number : undefined
  }
  return {
    q: params.get('q') || undefined,
    region: params.getAll('region'),
    environment: params.getAll('environment') as FrameSearchParams['environment'],
    status: params.getAll('status') as FrameSearchParams['status'],
    type: params.getAll('type') as FrameSearchParams['type'],
    minSchoolDistance: distance('minSchoolDistance'),
    maxSchoolDistance: distance('maxSchoolDistance'),
    sort: sort === 'updatedAt:asc' || sort === 'updatedAt:desc'
      || sort === 'frameId:asc' || sort === 'frameId:desc' ? sort : undefined,
    cursor: params.get('cursor') || undefined,
    limit: pageSizes.includes(limit) ? limit : 50,
  }
}

export function previousPages(state: unknown): Page[] {
  if (!state || typeof state !== 'object' || !('previousPages' in state) || !Array.isArray(state.previousPages)) return []
  return state.previousPages.filter((page): page is Page => page !== null && typeof page === 'object'
    && Number.isSafeInteger(page.number) && (page.cursor === null || typeof page.cursor === 'string'))
}
