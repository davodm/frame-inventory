import { Link, Navigate, Route, Routes, matchRoutes, useLocation, useParams } from 'react-router'
import { AppShell } from './components/AppShell'
import { Icon } from './components/Icon'
import { PageHead } from './components/PageHead'
import type { Breadcrumb } from './components/Topbar'

const pages = [
  { path: '/frames', title: 'Frames', message: 'Frame search and filters will appear here.' },
  { path: '/frames/new', title: 'New frame', message: 'The draft form will appear here.' },
  { path: '/frames/:frameId', title: 'Frame details', message: 'The frame details will appear here.' },
  { path: '/frames/:frameId/edit', title: 'Edit frame', message: 'The edit form will appear here.' },
  { path: '/frames/:frameId/history', title: 'History', message: 'Frame changes will appear here.' },
  { path: '/imports', title: 'Import CSV', message: 'The CSV upload form and results will appear here.' },
]

function framePath(frameId: string): string {
  return `/frames/${encodeURIComponent(frameId)}`
}

function breadcrumbs(pathname: string): Breadcrumb[] {
  if (pathname === '/') return [{ label: 'Frames' }]
  const match = matchRoutes(pages, pathname)?.[0]
  if (!match) return [{ label: 'Page not found' }]

  const { route, params: { frameId } } = match
  const current = { label: route.title }
  if (!route.path.startsWith('/frames/')) return [current]

  const frames = { label: 'Frames', to: '/frames' }
  if (!frameId) return [frames, current]
  const label = `Frame ${frameId}`
  return route.path === '/frames/:frameId'
    ? [frames, { label }]
    : [frames, { label, to: framePath(frameId) }, current]
}

function PlaceholderPage({ page }: { page: (typeof pages)[number] }) {
  const { frameId } = useParams()
  const detail = frameId !== undefined && page.path === '/frames/:frameId'
  let actions
  if (page.path === '/frames') {
    actions = <Link className="btn primary" to="/frames/new"><Icon name="plus" />New frame</Link>
  } else if (detail) {
    actions = (
      <>
        <Link className="btn outlined" to={`${framePath(frameId)}/history`}><Icon name="history" />History</Link>
        <Link className="btn primary" to={`${framePath(frameId)}/edit`}><Icon name="pencil" />Edit frame</Link>
      </>
    )
  }
  return (
    <>
      <PageHead title={detail ? `Frame ${frameId}` : page.title} actions={actions} />
      <div className="page-body">
        <p className="surface empty">{page.message}</p>
      </div>
    </>
  )
}

function NotFoundPage() {
  return (
    <PageHead
      title="Page not found"
      actions={<Link className="btn outlined" to="/frames">Go to frames</Link>}
    />
  )
}

export default function App() {
  const { pathname } = useLocation()
  return (
    <Routes>
      <Route element={<AppShell crumbs={breadcrumbs(pathname)} />}>
        <Route index element={<Navigate to="/frames" replace />} />
        {pages.map((page) => <Route key={page.path} path={page.path} element={<PlaceholderPage page={page} />} />)}
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  )
}
