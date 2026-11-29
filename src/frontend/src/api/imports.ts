import { request } from './client'
import type { Int64 } from './client'

export type ImportStatus = 'PENDING' | 'RUNNING' | 'SUCCEEDED' | 'COMPLETED_WITH_ERRORS' | 'FAILED'

export interface ImportIssue {
  line: Int64 | null
  frameId: Int64 | null
  severity: 'ERROR' | 'WARNING'
  field: string | null
  code: string
  message: string
}

export interface ImportJob {
  id: Int64
  fileName: string
  status: ImportStatus
  requestedAt: string
  startedAt: string | null
  completedAt: string | null
  totalRows: number
  createdRows: number
  updatedRows: number
  unchangedRows: number
  invalidRows: number
  warningCount: number
  summary: string | null
  issues: ImportIssue[]
  issuesTruncated: boolean
}

export async function submitImport(file: File, actor: string, signal?: AbortSignal) {
  const body = new FormData()
  body.append('file', file)
  const { data, headers } = await request<ImportJob>('/api/imports', { method: 'POST', body, actor, signal })
  return { job: data, location: headers.get('Location') }
}

export async function getImport(jobId: string, signal?: AbortSignal) {
  const { data } = await request<ImportJob>(`/api/imports/${encodeURIComponent(jobId)}`, { signal })
  return data
}
