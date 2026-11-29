import { NavLink, useLocation } from 'react-router'
import { framesDestination } from '../frameRoutes'
import { Icon } from './Icon'

export function Rail() {
  const { pathname, search, state } = useLocation()
  const frames = pathname === '/frames' ? { to: pathname + search, state } : framesDestination(state)
  return (
    <nav className="rail" aria-label="Inventory">
      <NavLink {...frames} className="nav"><Icon name="frame" />Frames</NavLink>
      <NavLink to="/imports" className="nav"><Icon name="upload" />Import CSV</NavLink>
    </nav>
  )
}
