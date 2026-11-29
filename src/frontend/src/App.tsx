import { Link, Navigate, Route, Routes, matchRoutes, useLocation } from 'react-router'
import { AppShell } from './components/AppShell'
import { PageHead } from './components/PageHead'
import type { Breadcrumb } from './components/Topbar'
import { framePath, framesDestination } from './frameRoutes'
import { FramesPage } from './pages/FramesPage'
import { FrameDetailPage } from './pages/FrameDetailPage'
import { FrameFormPage } from './pages/FrameFormPage'
import { ImportPage } from './pages/ImportPage'

const pages = [
  { path: '/frames', title: 'Frames', element: <FramesPage /> },
  { path: '/frames/new', title: 'New frame', element: <FrameFormPage /> },
  { path: '/frames/:frameId', title: 'Frame details', element: <FrameDetailPage /> },
  { path: '/frames/:frameId/edit', title: 'Edit frame', element: <FrameFormPage /> },
  { path: '/frames/:frameId/history', title: 'History', element: <FrameDetailPage history /> },
  { path: '/imports', title: 'Import CSV', element: <ImportPage /> },
]

function breadcrumbs(pathname: string, state: unknown): Breadcrumb[] {
  if (pathname === '/') return [{ label: 'Frames' }]
  const match = matchRoutes(pages, pathname)?.[0]
  if (!match) return [{ label: 'Page not found' }]

  const { route, params: { frameId } } = match
  const current = { label: route.title }
  if (!route.path.startsWith('/frames/')) return [current]

  const frames = { label: 'Frames', ...framesDestination(state) }
  if (!frameId) return [frames, current]
  const label = `Frame ${frameId}`
  return route.path === '/frames/:frameId'
    ? [frames, { label }]
    : [frames, { label, to: framePath(frameId), state }, current]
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
  const { pathname, state } = useLocation()
  return (
    <Routes>
      <Route element={<AppShell crumbs={breadcrumbs(pathname, state)} />}>
        <Route index element={<Navigate to="/frames" replace />} />
        {pages.map(({ path, element }) => <Route key={path} path={path} element={element} />)}
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  )
}
