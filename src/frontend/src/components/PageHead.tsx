import type { ReactNode } from 'react'
import { NavLink } from 'react-router'

interface PageHeadProps {
  title: ReactNode
  meta?: ReactNode
  actions?: ReactNode
  tabs?: readonly { to: string; label: string; count?: number; state?: unknown }[]
  children?: ReactNode
}

export function PageHead({ title, meta, actions, tabs, children }: PageHeadProps) {
  return (
    <header className="page-head">
      <div className="row">
        <div>
          <h1>{title}</h1>
          {meta && <div className="meta">{meta}</div>}
        </div>
        {actions && <div className="actions">{actions}</div>}
      </div>
      {tabs?.length ? (
        <nav className="tabs" aria-label="Frame sections">
          {tabs.map(({ to, label, count, state }) => (
            <NavLink className="tab" key={to} to={to} state={state} end>
              {label}
              {count !== undefined && <span className="count">{count}</span>}
            </NavLink>
          ))}
        </nav>
      ) : null}
      {children}
    </header>
  )
}
