import type { ImportJob } from '../api/imports'

interface RecentImport {
  id: string
  fileName: string
  requestedAt: string
}

const storageKey = 'frame-inventory.recentImports'
const limit = 10

export function readRecentImports(): RecentImport[] {
  try {
    const value: unknown = JSON.parse(localStorage.getItem(storageKey) ?? '[]')
    if (!Array.isArray(value)) return []
    return value.filter((item): item is RecentImport => item && typeof item === 'object'
      && typeof item.id === 'string' && /^[1-9]\d*$/.test(item.id)
      && typeof item.fileName === 'string' && typeof item.requestedAt === 'string'
      && Number.isFinite(Date.parse(item.requestedAt))).slice(0, limit)
  } catch {
    return []
  }
}

export function rememberImport(job: ImportJob, current: RecentImport[]): RecentImport[] {
  const entry = { id: String(job.id), fileName: job.fileName, requestedAt: job.requestedAt }
  const all = [entry, ...readRecentImports(), ...current]
  const next = all.filter((item, index) => all.findIndex(({ id }) => id === item.id) === index).slice(0, limit)
  try {
    localStorage.setItem(storageKey, JSON.stringify(next))
  } catch {
    // The report remains available in this session when storage is disabled.
  }
  return next
}
