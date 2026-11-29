import { Fragment, useEffect, useId, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Link } from 'react-router'
import { actingNameError } from '../actingUser'
import { Icon } from './Icon'

export interface Breadcrumb {
  label: string
  to?: string
  state?: unknown
}

interface TopbarProps {
  crumbs: readonly Breadcrumb[]
  actingUser: string
  onActingUserChange: (name: string) => void
}

export function Topbar({ crumbs, actingUser, onActingUserChange }: TopbarProps) {
  const inputId = useId()
  const formId = useId()
  const trigger = useRef<HTMLButtonElement>(null)
  const input = useRef<HTMLInputElement>(null)
  const [draft, setDraft] = useState<string | null>(null)
  const [error, setError] = useState<string>()
  const editing = draft !== null

  useEffect(() => {
    if (editing) input.current?.focus()
  }, [editing])

  function closeEditor() {
    setDraft(null)
    setError(undefined)
    trigger.current?.focus()
  }

  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (draft === null) return
    const name = draft.trim()
    const reason = actingNameError(name)
    if (reason) {
      setError(reason)
      input.current?.focus()
      return
    }
    onActingUserChange(name)
    closeEditor()
  }

  return (
    <header className="topbar">
      <nav className="crumbs" aria-label="Breadcrumb">
        {crumbs.map(({ label, to, state }, index) => (
          <Fragment key={to ?? label}>
            {index > 0 && <span className="sep" aria-hidden="true">/</span>}
            {to ? <Link to={to} state={state}>{label}</Link> : <span className="here" aria-current="page">{label}</span>}
          </Fragment>
        ))}
      </nav>
      <div className="spacer" />
      <div className="acting-user">
        <button
          className="user btn ghost"
          type="button"
          ref={trigger}
          aria-expanded={editing}
          aria-controls={editing ? formId : undefined}
          aria-label={`Acting as ${actingUser}`}
          onClick={() => editing ? closeEditor() : setDraft(actingUser)}
        >
          <span className="avatar" aria-hidden="true">{actingUser[0].toUpperCase()}</span>
          <span className="user-name">
            <span className="role">Acting as</span>
            <span className="who">{actingUser}</span>
          </span>
          <Icon name="pencil" />
        </button>
        {editing && (
          <form
            className="surface acting-user-form"
            id={formId}
            onSubmit={save}
            onKeyDown={(event) => {
              if (event.key === 'Escape') closeEditor()
            }}
          >
            <div className="field">
              <label htmlFor={inputId}>Acting name</label>
              <input
                type="text"
                id={inputId}
                ref={input}
                value={draft}
                onChange={(event) => { setDraft(event.target.value); setError(undefined) }}
                aria-invalid={error !== undefined}
                aria-describedby={error ? `${inputId}-error` : `${inputId}-help`}
              />
              {error ? <span className="err" id={`${inputId}-error`} role="alert">{error}</span>
                : <span className="help" id={`${inputId}-help`}>This name appears in frame history.</span>}
            </div>
            <div className="acting-user-actions">
              <button type="button" className="btn ghost sm" onClick={closeEditor}>Cancel</button>
              <button type="submit" className="btn primary sm">Save name</button>
            </div>
          </form>
        )}
      </div>
    </header>
  )
}
