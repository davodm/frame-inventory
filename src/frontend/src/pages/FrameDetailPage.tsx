import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import { ApiError } from '../api/client'
import { getFrameHistory } from '../api/frames'
import type { Frame } from '../api/frames'
import { FrameNotFound } from '../components/FrameNotFound'
import { Icon } from '../components/Icon'
import { KVGrid } from '../components/KVGrid'
import { PageHead } from '../components/PageHead'
import { RequestError } from '../components/RequestError'
import { StatusChip } from '../components/StatusChip'
import { Timeline } from '../components/Timeline'
import { displayValue, optionLabel } from '../framePresentation'
import { frameDetailQuery, frameHistoryKey } from '../frameQueries'
import { framePath } from '../frameRoutes'
import { FrameHistory } from './FrameHistory'

function DetailCard({ title, entries }: { title: string; entries: Array<[string, ReactNode]> }) {
  return (
    <section className="surface section-block">
      <h2>{title}</h2>
      <KVGrid entries={entries.map(([label, value]) => ({ label, value }))} />
    </section>
  )
}

function RecentActivity({ frameId }: { frameId: string }) {
  const recent = useQuery({
    queryKey: [...frameHistoryKey, frameId, 'recent'],
    queryFn: ({ signal }) => getFrameHistory(frameId, { limit: 3 }, signal),
  })
  return (
    <section className="surface section-block">
      <h2>Recent activity</h2>
      {recent.isPending && <p role="status">Loading recent activity…</p>}
      {recent.isError && <RequestError error={recent.error}
        action={<button className="btn outlined sm" onClick={() => void recent.refetch()}>Retry activity</button>} />}
      {recent.data && (recent.data.items.length ? <Timeline items={recent.data.items} /> : <p>No activity yet.</p>)}
    </section>
  )
}

function FrameOverview({ frame, frameId, state }: { frame: Frame; frameId: string; state: unknown }) {
  const { location, format, commercial } = frame
  const externalId = (type: string) => displayValue(frame.externalReferences.find((reference) => reference.type === type)?.value)
  const enumValue = (value: string | null) => value ? optionLabel(value) : 'Not set'
  return (
    <div className="detail-cards">
      <DetailCard title="Site and position" entries={[
        ['Site name', displayValue(location.siteName)],
        ['Site number', displayValue(location.siteNo)],
        ['Inventory site number', displayValue(location.inventorySiteNo)],
        ['Panel number', displayValue(location.panelNumber)],
        ['Environment', enumValue(location.environment)],
      ]} />
      <DetailCard title="Location" entries={[
        ['Address', displayValue(location.address)],
        ['Town', displayValue(location.town)],
        ['Region', displayValue(location.region)],
        ['Postcode', displayValue(location.postcode)],
        ['Country code', displayValue(location.countryCode)],
        ['Latitude', displayValue(location.coordinates?.latitude)],
        ['Longitude', displayValue(location.coordinates?.longitude)],
        ['Distance to closest school', location.distanceToClosestSchool === null
          ? 'Not set' : `${location.distanceToClosestSchool} m`],
      ]} />
      <DetailCard title="Format" entries={[
        ['Format code', displayValue(format.formatCode)],
        ['Size group', displayValue(format.sizeGroupCode)],
        ['Display type', enumValue(format.displayType)],
        ['Illumination code', displayValue(format.illuminationTypeId)],
        ['Slots', displayValue(format.numberOfSlots)],
        ['Size code', displayValue(format.sizeCode)],
        ['Aspect ratio code', displayValue(format.aspectRatioCode)],
        ['Pixel height', displayValue(format.pixelHeight)],
        ['Pixel width', displayValue(format.pixelWidth)],
        ['Size class', enumValue(format.sizeClass)],
      ]} />
      <DetailCard title="Commercials" entries={[
        ['Impact weight', displayValue(commercial.impactWeight)],
        ['Production rate card', displayValue(commercial.productionRateCard)],
        ['Pricing grade', enumValue(commercial.pricingGrade)],
        ['Premium', displayValue(commercial.premium)],
      ]} />
      <DetailCard title="System IDs" entries={[
        ['Pricing entity ID', externalId('PRICE_ENTITY')],
        ['Broadsign display unit ID', externalId('DISPLAY_UNIT')],
        ['Broadsign frame ID', externalId('FRAME')],
        ['Broadsign domain ID', externalId('DOMAIN')],
        ['Linked frames', frame.linkedFrameIds.length ? (
          <span className="linked-frames">
            {frame.linkedFrameIds.map(String).map((id) => <Link key={id} to={framePath(id)} state={state}>{id}</Link>)}
          </span>
        ) : 'Not set'],
      ]} />
      <RecentActivity frameId={frameId} />
    </div>
  )
}

export function FrameDetailPage({ history = false }: { history?: boolean }) {
  const { frameId = '' } = useParams()
  const { state } = useLocation()
  const query = useQuery(frameDetailQuery(frameId))
  const frame = query.data?.frame
  const path = framePath(frameId)
  const notFound = query.error instanceof ApiError && query.error.status === 404

  return (
    <>
      <PageHead title={`Frame ${frameId}`}
        meta={frame && <>
          <span className="frame-heading-meta">{displayValue(frame.location.siteName)} <StatusChip status={frame.status} /></span>
          {frame.description && <p className="frame-description">{frame.description}</p>}
        </>}
        actions={frame && !notFound && <Link className="btn primary" to={`${path}/edit`} state={state}><Icon name="pencil" />Edit frame</Link>}
        tabs={frame && !notFound ? [
          { label: 'Overview', to: path, state },
          { label: 'History', to: `${path}/history`, state },
        ] : undefined} />
      <div className="page-body">
        {query.isPending && <p className="surface empty" role="status">Loading frame…</p>}
        {notFound && <FrameNotFound frameId={frameId} state={state} />}
        {query.isError && !notFound && <RequestError error={query.error}
          action={<button className="btn outlined sm" onClick={() => void query.refetch()}>Retry frame</button>} />}
        {frame && !notFound && (history
          ? <FrameHistory frameId={frameId} />
          : <FrameOverview frame={frame} frameId={frameId} state={state} />)}
      </div>
    </>
  )
}
