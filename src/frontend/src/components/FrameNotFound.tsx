import { Link } from 'react-router'
import { framesDestination } from '../frameRoutes'

export function FrameNotFound({ frameId, state }: { frameId: string; state: unknown }) {
  return (
    <div className="surface section-block">
      <h2>Frame not found</h2>
      <p>Frame {frameId} could not be found in the inventory.</p>
      <Link className="btn outlined" {...framesDestination(state)}>Go to frames</Link>
    </div>
  )
}
