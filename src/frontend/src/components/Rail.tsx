import { NavLink } from 'react-router'
import { Icon } from './Icon'

export function Rail() {
  return (
    <nav className="rail" aria-label="Inventory">
      <NavLink to="/frames" className="nav"><Icon name="frame" />Frames</NavLink>
      <NavLink to="/imports" className="nav"><Icon name="upload" />Import CSV</NavLink>
    </nav>
  )
}
