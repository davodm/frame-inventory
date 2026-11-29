import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { stringify } from 'lossless-json'
import { useId, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import { Link, useLocation, useNavigate, useOutletContext, useParams } from 'react-router'
import { ApiError } from '../api/client'
import { createFrame, replaceFrame } from '../api/frames'
import type { Frame, FrameOptions, ReplaceFrameRequest } from '../api/frames'
import type { AppShellContext } from '../components/AppShell'
import { FrameNotFound } from '../components/FrameNotFound'
import { Icon } from '../components/Icon'
import { PageHead } from '../components/PageHead'
import { RequestError } from '../components/RequestError'
import { StatusChip } from '../components/StatusChip'
import { optionLabel } from '../framePresentation'
import { frameDetailQuery, frameHistoryKey, frameOptionsQuery, frameSearchKey } from '../frameQueries'
import { framePath, framesDestination } from '../frameRoutes'
import { frameFormValues, prepareFrameWrite, requiresStatusReason } from './frameFormValues'
import type { FieldName, FormErrors } from './frameFormValues'

interface Field {
  name: FieldName
  label: string
  choices?: readonly { value: string; label: string }[]
  suggestions?: readonly string[]
  multiline?: boolean
  maxLength?: number
  inputMode?: 'numeric' | 'decimal'
  required?: boolean
}

interface EditFrame {
  frame: Frame
  etag: string
}

function sections(options: FrameOptions | undefined, status: Frame['status']): { title: string; fields: Field[] }[] {
  const enumerate = (values: readonly string[] = []) => values.map((value) => ({ value, label: optionLabel(value) }))
  return [
    { title: 'Identity', fields: [
      { name: 'description', label: 'Description', multiline: true, maxLength: 500 },
    ] },
    { title: 'Site and position', fields: [
      { name: 'location.siteName', label: 'Site name', maxLength: 128 },
      { name: 'location.siteNo', label: 'Site number', maxLength: 32 },
      { name: 'location.inventorySiteNo', label: 'Inventory site number', inputMode: 'numeric' },
      { name: 'location.panelNumber', label: 'Panel number', maxLength: 4 },
      { name: 'location.environment', label: 'Environment', choices: enumerate(options?.environments) },
    ] },
    { title: 'Location', fields: [
      { name: 'location.address', label: 'Address', maxLength: 255 },
      { name: 'location.town', label: 'Town', suggestions: options?.towns.map(({ town }) => town), maxLength: 128 },
      { name: 'location.region', label: 'Region', suggestions: options?.regions, maxLength: 64 },
      { name: 'location.postcode', label: 'Postcode', maxLength: 16 },
      { name: 'location.countryCode', label: 'Country code', maxLength: 2 },
      { name: 'location.coordinates.latitude', label: 'Latitude', inputMode: 'decimal' },
      { name: 'location.coordinates.longitude', label: 'Longitude', inputMode: 'decimal' },
      { name: 'location.distanceToClosestSchool', label: 'Distance to closest school (m)', inputMode: 'numeric' },
    ] },
    { title: 'Format', fields: [
      { name: 'format.formatCode', label: 'Format code',
        choices: options?.formats.map(({ formatCode }) => ({ value: formatCode, label: formatCode })) ?? [] },
      { name: 'format.displayType', label: 'Display type', choices: enumerate(options?.displayTypes) },
      { name: 'format.illuminationTypeId', label: 'Illumination code', choices: enumerate(['1', '2', '3']) },
      { name: 'format.numberOfSlots', label: 'Slots', inputMode: 'numeric' },
      { name: 'format.sizeCode', label: 'Size code', maxLength: 16 },
      { name: 'format.aspectRatioCode', label: 'Aspect ratio code', maxLength: 64 },
      { name: 'format.pixelHeight', label: 'Pixel height', inputMode: 'numeric' },
      { name: 'format.pixelWidth', label: 'Pixel width', inputMode: 'numeric' },
      { name: 'format.sizeClass', label: 'Size class', choices: enumerate(options?.sizeClasses) },
    ] },
    { title: 'Commercials', fields: [
      { name: 'commercial.impactWeight', label: 'Impact weight', inputMode: 'decimal' },
      { name: 'commercial.productionRateCard', label: 'Production rate card', inputMode: 'decimal' },
      { name: 'commercial.pricingGrade', label: 'Pricing grade', choices: enumerate(options?.pricingGrades) },
      { name: 'commercial.premium', label: 'Premium', choices: [{ value: 'true', label: 'Yes' }, { value: 'false', label: 'No' }] },
    ] },
    { title: 'Status', fields: [
      { name: 'statusReason', label: 'Status reason', multiline: true, maxLength: 500, required: requiresStatusReason(status) },
    ] },
  ]
}

function FrameField({ field, value, error, change, blur }: {
  field: Field; value: string; error?: string; change: (value: string) => void; blur: () => void
}) {
  const id = useId()
  const props = { id, name: field.name, value, required: field.required, onBlur: blur, 'aria-invalid': !!error,
    'aria-describedby': error ? `${id}-error` : undefined }
  let control: ReactNode
  if (field.choices) {
    control = <select {...props} onChange={(event) => change(event.target.value)}>
      <option value="">Not set</option>
      {value && !field.choices.some((choice) => choice.value === value) && <option value={value}>{value}</option>}
      {field.choices.map((choice) => <option key={choice.value} value={choice.value}>{choice.label}</option>)}
    </select>
  } else if (field.multiline) {
    control = <textarea {...props} maxLength={field.maxLength} onChange={(event) => change(event.target.value)} />
  } else {
    control = <input {...props} type="text" inputMode={field.inputMode} maxLength={field.maxLength}
      list={field.suggestions?.length ? `${id}-suggestions` : undefined}
      onChange={(event) => change(event.target.value)} />
  }
  return (
    <div className={`field${field.multiline ? ' field-wide' : ''}`}>
      <label htmlFor={id}>{field.label}</label>
      {control}
      {field.suggestions && <datalist id={`${id}-suggestions`}>
        {[...new Set(field.suggestions)].map((item) => <option key={item} value={item} />)}
      </datalist>}
      {error && <span className="err" id={`${id}-error`} role="alert">{error}</span>}
    </div>
  )
}

function snapshot(edit?: EditFrame) {
  const original = frameFormValues(edit?.frame)
  return { edit, original, body: prepareFrameWrite(original, edit?.frame).body }
}

function FrameEditor({ original, reload }: { original?: EditFrame; reload?: () => Promise<EditFrame> }) {
  const { actingUser } = useOutletContext<AppShellContext>()
  const { state } = useLocation()
  const client = useQueryClient()
  const navigate = useNavigate()
  const options = useQuery(frameOptionsQuery)
  const [baseline, setBaseline] = useState(() => snapshot(original))
  const [values, setValues] = useState(baseline.original)
  const [errors, setErrors] = useState<FormErrors>({})
  const [touched, setTouched] = useState<Partial<Record<FieldName, boolean>>>({})
  const [formError, setFormError] = useState<unknown>()
  const [saveConflict, setSaveConflict] = useState(false)
  const [confirmReload, setConfirmReload] = useState(false)
  const reloadFrame = useMutation({ mutationFn: reload })
  const edit = baseline.edit
  const frameId = edit ? String(edit.frame.frameId) : undefined
  const cancel = frameId ? { to: framePath(frameId), state } : framesDestination(state)
  const prepared = prepareFrameWrite(values, edit?.frame)
  const dirty = stringify(prepared.body) !== stringify(baseline.body)
    || (Object.keys(prepared.errors).length > 0
      && Object.keys(prepared.errors).some((key) => values[key as FieldName] !== baseline.original[key as FieldName]))
  const newer = original && edit && original.frame.version > edit.frame.version ? original : undefined
  const status = edit?.frame.status ?? 'DRAFT'

  const save = useMutation({
    mutationFn: async (body: ReplaceFrameRequest) => edit
      ? { frame: await replaceFrame(String(edit.frame.frameId), body, actingUser, edit.etag), etag: null }
      : createFrame({ ...body, status: 'DRAFT' }, actingUser),
    onSuccess: (result) => {
      const id = String(result.frame.frameId)
      const detailKey = frameDetailQuery(id).queryKey
      if (result.etag) client.setQueryData(detailKey, { frame: result.frame, etag: result.etag })
      void client.invalidateQueries({ queryKey: detailKey })
      void client.invalidateQueries({ queryKey: [...frameHistoryKey, id] })
      void client.invalidateQueries({ queryKey: frameSearchKey })
      void client.invalidateQueries({ queryKey: frameOptionsQuery.queryKey })
    },
  })
  const conflict = saveConflict || (newer !== undefined && dirty && !save.isPending)

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (save.isPending || conflict || (edit && !dirty)) return
    setFormError(undefined)
    setErrors(prepared.errors)
    if (Object.keys(prepared.errors).length) return

    save.mutate(prepared.body, {
      onSuccess: ({ frame, etag }) => {
        const id = String(frame.frameId)
        const key = frameDetailQuery(id).queryKey
        const cached = client.getQueryData(frameDetailQuery(id).queryKey)
        if (!etag && (!cached || cached.frame.version < frame.version)) client.setQueryData(key, { frame, etag: null })
        void navigate(framePath(id), { replace: true, state })
      },
      onError: (error) => {
        if (edit && error instanceof ApiError && error.status === 412) {
          setSaveConflict(true)
          return
        }
        if (error instanceof ApiError && error.fieldErrors.length) {
          const mapped: FormErrors = {}
          const unmapped: string[] = []
          for (const issue of error.fieldErrors) {
            if (Object.hasOwn(values, issue.field)) mapped[issue.field as FieldName] ??= issue.message
            else if (issue.field === 'location.coordinates') {
              mapped['location.coordinates.latitude'] ??= issue.message
              mapped['location.coordinates.longitude'] ??= issue.message
            } else unmapped.push(issue.message)
          }
          setErrors(mapped)
          if (unmapped.length) setFormError(new Error(unmapped.join(' ')))
        } else setFormError(error)
      },
    })
  }

  function adopt(latest: EditFrame) {
    const next = snapshot(latest)
    setBaseline(next)
    setValues(next.original)
    setSaveConflict(false)
    setConfirmReload(false)
    setErrors({})
    setTouched({})
    setFormError(undefined)
  }

  function discardAndReload() {
    reloadFrame.mutate(undefined, { onSuccess: adopt })
  }

  if (newer && !dirty && !save.isPending && !reloadFrame.isPending) {
    adopt(newer)
  }

  return (
    <form className="frame-form page-body" noValidate onSubmit={submit}>
      {options.isPending && <p role="status">Loading form choices…</p>}
      {options.isError && <RequestError error={options.error}
        action={<button className="btn outlined sm" type="button" onClick={() => void options.refetch()}>Retry form choices</button>} />}
      {formError !== undefined && <RequestError error={formError} />}
      {conflict && frameId && (
        <div className="banner error-banner" role="alert">
          <Icon name="warn" />
          <div>
            <strong>This frame changed while you were editing it.</strong>
            <p>Your input is still here. Review the current frame before starting a new edit.</p>
            <div className="form-actions">
              <Link className="btn outlined sm" to={framePath(frameId)} target="_blank" rel="noopener">View current frame</Link>
              <button className="btn outlined sm" type="button" onClick={() => setConfirmReload(true)}>Reload latest</button>
            </div>
            {confirmReload && <>
              <p>Reloading will discard the changes on this page.</p>
              <div className="form-actions">
                <button className="btn outlined sm" type="button" disabled={reloadFrame.isPending}
                  onClick={() => setConfirmReload(false)}>Keep editing</button>
                <button className="btn primary sm" type="button" disabled={reloadFrame.isPending} onClick={discardAndReload}>
                  {reloadFrame.isPending ? 'Reloading…' : 'Discard changes and reload'}
                </button>
              </div>
            </>}
            {reloadFrame.isError && <p>{reloadFrame.error.message}</p>}
          </div>
        </div>
      )}
      {sections(options.data, status).map(({ title, fields }) => (
        <fieldset className="surface section-block edit-section" key={title} disabled={save.isPending || reloadFrame.isPending}>
          <legend>{title}</legend>
          <div className="edit-fields">
            {title === 'Identity' && <label className="field">Frame ID
              <input className="input" readOnly value={frameId ?? 'Assigned on save'} />
            </label>}
            {title === 'Status' && <div><StatusChip status={status} /></div>}
            {fields.map((field) => {
              const coordinate = field.name.startsWith('location.coordinates.')
              const validated = touched[field.name] || (coordinate && (
                touched['location.coordinates.latitude'] || touched['location.coordinates.longitude']
              ))
              return <FrameField key={field.name} field={field} value={values[field.name]}
                error={errors[field.name] ?? (validated ? prepared.errors[field.name] : undefined)}
                blur={() => setTouched((previous) => ({ ...previous, [field.name]: true }))}
                change={(value) => {
                  setValues((previous) => ({ ...previous, [field.name]: value }))
                  setErrors((previous) => ({
                    ...previous,
                    [field.name]: undefined,
                    ...(coordinate ? { 'location.coordinates.latitude': undefined, 'location.coordinates.longitude': undefined } : {}),
                  }))
                }} />
            })}
          </div>
        </fieldset>
      ))}
      <div className="sticky-bar form-actions">
        <Link className="btn ghost" {...cancel}>Cancel</Link>
        <button className="btn primary" type="submit" disabled={save.isPending || conflict || (!!edit && !dirty)}>
          {save.isPending ? 'Saving…' : edit ? 'Save changes' : 'Create draft'}
        </button>
      </div>
    </form>
  )
}

function strongEtag(etag: string | null | undefined): etag is string {
  return !!etag && etag.startsWith('"') && etag.endsWith('"')
}

export function FrameFormPage() {
  const { frameId } = useParams()
  const { state } = useLocation()
  const query = useQuery({ ...frameDetailQuery(frameId ?? ''), enabled: !!frameId })
  const edit = query.data && strongEtag(query.data.etag) ? { frame: query.data.frame, etag: query.data.etag } : undefined

  async function reload(): Promise<EditFrame> {
    const response = await query.refetch({ throwOnError: true })
    if (!response.data || !strongEtag(response.data.etag)) throw new Error('The latest frame revision could not be loaded.')
    return { frame: response.data.frame, etag: response.data.etag }
  }

  const notFound = query.error instanceof ApiError && query.error.status === 404
  const waiting = !edit && query.isFetching
  return (
    <>
      <PageHead title={frameId ? 'Edit frame' : 'New frame'} />
      {(!frameId || edit) ? <FrameEditor key={frameId ?? 'new'} original={edit} reload={reload} /> : (
        <div className="page-body">
          {waiting ? <p className="surface empty" role="status">Loading frame…</p>
            : notFound ? <FrameNotFound frameId={frameId} state={state} />
              : <RequestError error={query.error ?? new Error('The frame revision could not be loaded.')}
                action={<button className="btn outlined sm" onClick={() => void query.refetch()}>Retry frame</button>} />}
        </div>
      )}
    </>
  )
}
