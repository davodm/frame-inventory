export function framePath(frameId: string): string {
  return `/frames/${encodeURIComponent(frameId)}`
}

export function framesDestination(state: unknown): { to: string; state?: unknown } {
  if (state && typeof state === 'object' && 'framesUrl' in state
    && typeof state.framesUrl === 'string'
    && (state.framesUrl === '/frames' || state.framesUrl.startsWith('/frames?'))) {
    return { to: state.framesUrl, state: 'framesState' in state ? state.framesState : undefined }
  }
  return { to: '/frames' }
}
