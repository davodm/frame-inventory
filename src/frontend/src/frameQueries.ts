import { queryOptions } from '@tanstack/react-query'
import { getFrame, getFrameOptions } from './api/frames'

export const frameSearchKey = ['frame-search'] as const
export const frameDetailKey = ['frame-detail'] as const
export const frameHistoryKey = ['frame-history'] as const

export function frameDetailQuery(frameId: string) {
  return queryOptions({
    queryKey: [...frameDetailKey, frameId],
    queryFn: ({ signal }) => getFrame(frameId, signal),
  })
}

export const frameOptionsQuery = queryOptions({
  queryKey: ['frame-options'],
  queryFn: ({ signal }) => getFrameOptions(signal),
  staleTime: 60_000,
})
