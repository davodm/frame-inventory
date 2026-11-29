import { useState } from 'react'
import { Outlet } from 'react-router'
import { readActingUser, saveActingUser } from '../actingUser'
import { Brand } from './Brand'
import { Rail } from './Rail'
import { Topbar } from './Topbar'
import type { Breadcrumb } from './Topbar'

export interface AppShellContext {
  actingUser: string
}

export function AppShell({ crumbs }: { crumbs: readonly Breadcrumb[] }) {
  const [actingUser, setActingUser] = useState(readActingUser)

  function updateActingUser(name: string) {
    setActingUser(name)
    saveActingUser(name)
  }

  return (
    <div className="app">
      <Brand />
      <Topbar crumbs={crumbs} actingUser={actingUser} onActingUserChange={updateActingUser} />
      <Rail />
      <main className="content">
        <Outlet context={{ actingUser } satisfies AppShellContext} />
      </main>
    </div>
  )
}
