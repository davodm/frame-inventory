// @vitest-environment jsdom

import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation, useOutletContext } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import { createFrame } from './api/frames'
import { AppShell } from './components/AppShell'
import type { AppShellContext } from './components/AppShell'

beforeEach(() => window.localStorage.clear())
afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

function CurrentPath() {
  return <output aria-label="Current path">{useLocation().pathname}</output>
}

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
      <CurrentPath />
    </MemoryRouter>,
  )
}

describe('app routes', () => {
  it.each([
    ['/frames', 'Frames', 'Frames'],
    ['/frames/new', 'New frame', 'Frames'],
    ['/frames/9007199254740993', 'Frame 9007199254740993', 'Frames'],
    ['/frames/3000000000/edit', 'Edit frame', 'Frames'],
    ['/frames/3000000000/history', 'History', 'Frames'],
    ['/imports', 'Import CSV', 'Import CSV'],
  ])('opens %s with its breadcrumbs and active rail link', (path, heading, section) => {
    renderAt(path)

    expect(screen.getByRole('heading', { name: heading, level: 1 })).toBeTruthy()
    const rail = screen.getByRole('navigation', { name: 'Inventory' })
    expect(within(rail).getByRole('link', { name: section }).getAttribute('aria-current')).toBe('page')
    const breadcrumbs = screen.getByRole('navigation', { name: 'Breadcrumb' })
    expect(within(breadcrumbs).getByText(heading).getAttribute('aria-current')).toBe('page')
  })

  it('redirects the root and follows the new frame and rail links', () => {
    renderAt('/')

    expect(screen.getByLabelText('Current path').textContent).toBe('/frames')
    fireEvent.click(screen.getByRole('link', { name: 'New frame' }))
    expect(screen.getByRole('heading', { name: 'New frame' })).toBeTruthy()
    fireEvent.click(screen.getByRole('link', { name: 'Import CSV' }))
    expect(screen.getByLabelText('Current path').textContent).toBe('/imports')
  })

  it('links frame actions and the parent breadcrumb using the same frame ID', () => {
    const framePath = '/frames/9007199254740993'
    renderAt(framePath)

    expect(screen.getByRole('link', { name: 'Edit frame' }).getAttribute('href')).toBe(`${framePath}/edit`)
    fireEvent.click(screen.getByRole('link', { name: 'History' }))
    expect(screen.getByLabelText('Current path').textContent).toBe(`${framePath}/history`)
    fireEvent.click(screen.getByRole('link', { name: 'Frame 9007199254740993' }))
    expect(screen.getByLabelText('Current path').textContent).toBe(framePath)
  })

  it('shows a not-found page with a link back to frames', () => {
    renderAt('/missing')

    expect(screen.getByRole('heading', { name: 'Page not found' })).toBeTruthy()
    fireEvent.click(screen.getByRole('link', { name: 'Go to frames' }))
    expect(screen.getByLabelText('Current path').textContent).toBe('/frames')
  })
})

describe('audit attribution', () => {
  it('defaults to Guest and restores the saved name on remount', () => {
    const { unmount } = renderAt('/frames')
    const trigger = screen.getByRole('button', { name: 'Acting as Guest' })
    fireEvent.click(trigger)
    const name = screen.getByRole('textbox', { name: 'Acting name' })
    expect(document.activeElement).toBe(name)

    fireEvent.change(name, { target: { value: '  Demo operator  ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save name' }))
    expect(document.activeElement).toBe(trigger)
    expect(screen.getByRole('button', { name: 'Acting as Demo operator' })).toBeTruthy()

    unmount()
    renderAt('/imports')
    expect(screen.getByRole('button', { name: 'Acting as Demo operator' })).toBeTruthy()
  })

  it.each(['   ', 'a'.repeat(101), '李'])('keeps Guest active after saving an invalid name', (value) => {
    renderAt('/frames')
    const trigger = screen.getByRole('button', { name: 'Acting as Guest' })
    fireEvent.click(trigger)
    const name = screen.getByRole('textbox', { name: 'Acting name' })
    fireEvent.change(name, { target: { value } })
    fireEvent.click(screen.getByRole('button', { name: 'Save name' }))

    expect(screen.getByRole('alert').textContent).toBeTruthy()
    expect(name.getAttribute('aria-invalid')).toBe('true')
    expect(screen.getByRole('button', { name: 'Acting as Guest' })).toBe(trigger)
    fireEvent.keyDown(name, { key: 'Escape' })
    expect(screen.queryByRole('textbox', { name: 'Acting name' })).toBeNull()
    expect(document.activeElement).toBe(trigger)
  })

  it('provides the saved actor to a route making a write', () => {
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValueOnce(Response.json({ frameId: 3000000000 }))
    vi.stubGlobal('fetch', fetchMock)

    function WriteProbe() {
      const { actingUser } = useOutletContext<AppShellContext>()
      return <button onClick={() => { void createFrame({ status: 'DRAFT' }, actingUser) }}>Submit draft</button>
    }

    render(
      <MemoryRouter>
        <Routes>
          <Route element={<AppShell crumbs={[{ label: 'Frames' }]} />}>
            <Route index element={<WriteProbe />} />
          </Route>
        </Routes>
      </MemoryRouter>,
    )

    fireEvent.click(screen.getByRole('button', { name: 'Acting as Guest' }))
    fireEvent.change(screen.getByRole('textbox', { name: 'Acting name' }), { target: { value: 'Zoë' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save name' }))
    fireEvent.click(screen.getByRole('button', { name: 'Submit draft' }))

    const [path, options] = fetchMock.mock.calls[0]
    expect(path).toBe('/api/frames')
    expect(new Headers(options?.headers).get('X-User')).toBe('Zoë')
  })
})
