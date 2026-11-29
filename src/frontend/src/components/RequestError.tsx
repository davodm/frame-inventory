import type { ReactNode } from 'react'
import { ApiError } from '../api/client'
import { Icon } from './Icon'

export function RequestError({ error, action }: { error: unknown; action?: ReactNode }) {
  return (
    <div className="banner error-banner" role="alert">
      <Icon name="warn" />
      <div>
        {error instanceof ApiError ? <><strong>{error.title}</strong><p>{error.detail}</p></>
          : <strong>{error instanceof Error ? error.message : 'Something went wrong.'}</strong>}
        {action}
      </div>
    </div>
  )
}
