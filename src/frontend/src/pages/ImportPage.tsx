import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useId, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useOutletContext, useSearchParams } from 'react-router'
import { ApiError } from '../api/client'
import { getImport, submitImport } from '../api/imports'
import type { ImportIssue, ImportJob, ImportStatus } from '../api/imports'
import type { AppShellContext } from '../components/AppShell'
import { Icon } from '../components/Icon'
import { PageHead } from '../components/PageHead'
import { RequestError } from '../components/RequestError'
import { displayValue, formatLondonTime } from '../framePresentation'
import { frameDetailKey, frameHistoryKey, frameOptionsQuery, frameSearchKey } from '../frameQueries'
import { readRecentImports, rememberImport } from './recentImports'

const maxFileBytes = 10 * 1024 * 1024
const jobLabels = {
  PENDING: { label: 'Queued', tone: 'neutral' },
  RUNNING: { label: 'Processing', tone: 'primary' },
  SUCCEEDED: { label: 'Completed', tone: 'success' },
  COMPLETED_WITH_ERRORS: { label: 'Completed with errors', tone: 'warning' },
  FAILED: { label: 'Failed', tone: 'error' },
} satisfies Record<ImportStatus, { label: string; tone: string }>

function processing(status: ImportStatus) {
  return status === 'PENDING' || status === 'RUNNING'
}

function jobQueryKey(jobId: string) {
  return ['import-job', jobId] as const
}

function Issues({ issues, label }: { issues: ImportIssue[]; label: string }) {
  return (
    <div className="table-scroll surface" tabIndex={0} role="region" aria-label={label}>
      <table className="tbl">
        <thead><tr>
          <th scope="col">CSV row</th><th scope="col">Frame ID</th><th scope="col">Field</th><th scope="col">Message</th>
        </tr></thead>
        <tbody>{issues.map((issue, index) => (
          <tr key={`${issue.line}:${issue.code}:${index}`}>
            <td>{displayValue(issue.line)}</td>
            <td>{displayValue(issue.frameId)}</td>
            <td>{displayValue(issue.field)}</td>
            <td>{issue.message}</td>
          </tr>
        ))}</tbody>
      </table>
    </div>
  )
}

function ImportReport({ job }: { job: ImportJob }) {
  const { label, tone } = jobLabels[job.status]
  const errors = job.issues.filter((issue) => issue.severity === 'ERROR')
  const warnings = job.issues.filter((issue) => issue.severity === 'WARNING')
  const counts = [
    ['Created', job.createdRows], ['Updated', job.updatedRows],
    ['Unchanged', job.unchangedRows], ['Invalid', job.invalidRows],
  ] as const

  return (
    <section className="surface section-block import-report" aria-label="Import report">
      <div className="history-controls">
        <div>
          <h2>Import report</h2>
          <p>{job.fileName} · <time dateTime={job.requestedAt}>{formatLondonTime(job.requestedAt)}</time></p>
        </div>
        <span className={`chip ${tone}`} role="status">{label}</span>
      </div>
      {processing(job.status) ? <p>The CSV is being processed. This report updates automatically.</p> : (
        <>
          {job.summary && <p>{job.summary}</p>}
          <p>Total CSV rows: {job.totalRows.toLocaleString('en-GB')}</p>
          <dl className="import-counts">
            {counts.map(([name, count]) => <div key={name}><dt>{name}</dt><dd>{count.toLocaleString('en-GB')}</dd></div>)}
          </dl>
          {job.issuesTruncated && <p className="banner">The report shows up to 100 issues. The counts include all processed rows.</p>}
          <section>
            <h3>Rows to fix</h3>
            {errors.length ? <Issues issues={errors} label="Rows to fix" />
              : <p>{job.invalidRows ? 'No row error details are available in this report.' : 'No invalid rows reported.'}</p>}
          </section>
          <section>
            <h3>Warnings ({job.warningCount.toLocaleString('en-GB')})</h3>
            {warnings.length ? <Issues issues={warnings} label="Warnings" />
              : <p>{job.warningCount ? 'No warning details are available in this report.' : 'No warnings reported.'}</p>}
          </section>
        </>
      )}
    </section>
  )
}

export function ImportPage() {
  const { actingUser } = useOutletContext<AppShellContext>()
  const client = useQueryClient()
  const [params, setParams] = useSearchParams()
  const requestedId = params.get('id')
  const jobId = requestedId && /^[1-9]\d*$/.test(requestedId) ? requestedId : ''
  const [recent, setRecent] = useState(readRecentImports)
  const [file, setFile] = useState<File>()
  const [selectionError, setSelectionError] = useState('')
  const picker = useRef<HTMLInputElement>(null)
  const fileId = useId()
  const query = useQuery({
    queryKey: jobQueryKey(jobId),
    queryFn: ({ signal }) => getImport(jobId, signal),
    enabled: !!jobId,
    refetchInterval: ({ state: { data, error } }) => {
      if (!data || !processing(data.status)) return false
      if (error instanceof ApiError && error.status !== null && error.status >= 400 && error.status < 500
        && error.status !== 429) return false
      return 1000
    },
  })
  const status = query.data?.status
  const notFound = query.error instanceof ApiError && query.error.status === 404
  const upload = useMutation({
    mutationFn: (file: File) => submitImport(file, actingUser),
    onSuccess: ({ job }) => {
      client.setQueryData(jobQueryKey(String(job.id)), job)
      setRecent(rememberImport(job, recent))
    },
  })

  useEffect(() => {
    if (!jobId || !status || processing(status)) return
    void client.invalidateQueries({ queryKey: frameSearchKey })
    void client.invalidateQueries({ queryKey: frameDetailKey })
    void client.invalidateQueries({ queryKey: frameHistoryKey })
    void client.invalidateQueries({ queryKey: frameOptionsQuery.queryKey })
  }, [client, jobId, status])

  function select(files: FileList | readonly File[]) {
    if (upload.isPending) return
    upload.reset()
    const selected = files[0]
    const error = files.length !== 1 ? 'Choose one CSV file.'
      : !selected.size ? 'The CSV file is empty.'
        : selected.size > maxFileBytes ? 'The CSV file must not exceed 10 MiB.' : ''
    setSelectionError(error)
    setFile(error ? undefined : selected)
    if (error && picker.current) picker.current.value = ''
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!file || upload.isPending) return
    upload.mutate(file, {
      onSuccess: ({ job }) => {
        const id = String(job.id)
        setFile(undefined)
        if (picker.current) picker.current.value = ''
        setParams({ id })
      },
    })
  }

  return (
    <>
      <PageHead title="Import CSV" />
      <div className="page-body import-page">
        <form className="surface section-block" onSubmit={submit}>
          <h2>Upload frames</h2>
          <div className="import-drop" onDragOver={(event) => event.preventDefault()} onDrop={(event) => {
            event.preventDefault()
            if (picker.current && !upload.isPending) picker.current.value = ''
            select(event.dataTransfer.files)
          }} role="group" aria-label="CSV drop area">
            <div className="field">
              <label htmlFor={fileId}>CSV file</label>
              <input id={fileId} ref={picker} type="file" accept=".csv,text/csv" disabled={upload.isPending}
                aria-describedby={`${fileId}-help`}
                onChange={(event) => { if (event.target.files) select(event.target.files) }} />
              <span className="help" id={`${fileId}-help`}>Choose a UTF-8 CSV or drop it here. Maximum 10 MiB.</span>
            </div>
          </div>
          {file && <p>Selected file · {file.name}</p>}
          {selectionError && <RequestError error={new Error(selectionError)} />}
          {upload.isError && (
            <RequestError error={upload.error} action={upload.error instanceof ApiError && upload.error.fieldErrors.length
              ? <ul>{upload.error.fieldErrors.map((issue, index) =>
                <li key={`${issue.field}:${issue.code}:${index}`}>{issue.field}: {issue.message}</li>)}</ul> : undefined} />
          )}
          <button className="btn primary" type="submit" disabled={!file || upload.isPending}>
            <Icon name="upload" />{upload.isPending ? 'Uploading…' : 'Upload CSV'}
          </button>
        </form>
        {requestedId !== null && !jobId && <p className="surface empty">Import job not found.</p>}
        {jobId && query.isPending && <p className="surface empty" role="status">Loading import report…</p>}
        {notFound && <p className="surface empty">Import job not found.</p>}
        {query.isError && !notFound && <RequestError error={query.error}
          action={<button className="btn outlined sm" onClick={() => void query.refetch()}>Retry report</button>} />}
        {query.data && !notFound && <ImportReport job={query.data} />}
        <section className="surface section-block">
          <h2>Recent imports</h2>
          {recent.length ? (
            <ul className="recent-imports">
              {recent.map(({ id, fileName, requestedAt }) => (
                <li key={id}>
                  <Link to={`/imports?id=${id}`}>{fileName}</Link>
                  <time dateTime={requestedAt}>{formatLondonTime(requestedAt)}</time>
                </li>
              ))}
            </ul>
          ) : <p>No imports from this browser yet.</p>}
        </section>
      </div>
    </>
  )
}
