import type { Int64 } from '../api/client'
import type { DisplayType, Frame, FrameEnvironment, PricingGrade, ReplaceFrameRequest, SizeClass } from '../api/frames'

export function frameFormValues(frame?: Frame) {
  const input = (value: string | Int64 | boolean | null | undefined) => value == null ? '' : String(value)
  return {
    description: input(frame?.description),
    'location.siteName': input(frame?.location.siteName),
    'location.siteNo': input(frame?.location.siteNo),
    'location.inventorySiteNo': input(frame?.location.inventorySiteNo),
    'location.panelNumber': input(frame?.location.panelNumber),
    'location.environment': input(frame?.location.environment),
    'location.address': input(frame?.location.address),
    'location.region': input(frame?.location.region),
    'location.town': input(frame?.location.town),
    'location.postcode': input(frame?.location.postcode),
    'location.countryCode': input(frame?.location.countryCode),
    'location.coordinates.latitude': input(frame?.location.coordinates?.latitude),
    'location.coordinates.longitude': input(frame?.location.coordinates?.longitude),
    'location.distanceToClosestSchool': input(frame?.location.distanceToClosestSchool),
    'format.formatCode': input(frame?.format.formatCode),
    'format.displayType': input(frame?.format.displayType),
    'format.illuminationTypeId': input(frame?.format.illuminationTypeId),
    'format.numberOfSlots': input(frame?.format.numberOfSlots),
    'format.sizeCode': input(frame?.format.sizeCode),
    'format.aspectRatioCode': input(frame?.format.aspectRatioCode),
    'format.pixelHeight': input(frame?.format.pixelHeight),
    'format.pixelWidth': input(frame?.format.pixelWidth),
    'format.sizeClass': input(frame?.format.sizeClass),
    'commercial.impactWeight': input(frame?.commercial.impactWeight),
    'commercial.productionRateCard': input(frame?.commercial.productionRateCard),
    'commercial.pricingGrade': input(frame?.commercial.pricingGrade),
    'commercial.premium': input(frame?.commercial.premium),
    statusReason: input(frame?.statusReason),
  }
}

export type FormValues = ReturnType<typeof frameFormValues>
export type FieldName = keyof FormValues
export type FormErrors = Partial<Record<FieldName, string>>

export function requiresStatusReason(status: Frame['status']): boolean {
  return status === 'PENDING' || status === 'MAINTENANCE' || status === 'BLOCKED'
}

export function prepareFrameWrite(values: FormValues, frame?: Frame) {
  const errors: FormErrors = {}
  const text = (key: FieldName, original?: string | null) => values[key] || (original === '' ? '' : null)
  const selection = <T extends string>(key: FieldName) => (values[key] || null) as T | null

  function number(key: FieldName, min?: number, max?: number, integer = false): number | null {
    const raw = values[key].trim()
    if (!raw) return null
    const value = Number(raw)
    if (!/^[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:e[+-]?\d+)?$/i.test(raw) || !Number.isFinite(value)
      || (integer && !/^[+-]?\d+$/.test(raw))) {
      errors[key] = integer ? 'Enter a whole number.' : 'Enter a number.'
      return null
    }
    if ((min !== undefined && value < min) || (max !== undefined && value > max)) {
      errors[key] = `Enter a value from ${min} to ${max}.`
      return null
    }
    return value
  }

  function inventorySiteNo(): Int64 | null {
    const key = 'location.inventorySiteNo'
    const raw = values[key].trim()
    if (!raw) return null
    if (/^[+-]?\d+$/.test(raw)) {
      const exact = BigInt(raw)
      if (exact >= -9223372036854775808n && exact <= 9223372036854775807n) {
        const value = Number(exact)
        return Number.isSafeInteger(value) ? value : exact
      }
    }
    errors[key] = 'Enter a whole number in the supported 64-bit range.'
    return null
  }

  const latitude = 'location.coordinates.latitude'
  const longitude = 'location.coordinates.longitude'
  const lat = number(latitude, -90, 90)
  const lon = number(longitude, -180, 180)
  if (values[latitude].trim() && !values[longitude].trim()) errors[longitude] = 'Enter a longitude with the latitude.'
  if (values[longitude].trim() && !values[latitude].trim()) errors[latitude] = 'Enter a latitude with the longitude.'

  const status = frame?.status ?? 'DRAFT'
  const statusReason = text('statusReason', frame?.statusReason)
  if (requiresStatusReason(status) && !statusReason?.trim()) errors.statusReason = 'Enter a reason for this status.'

  const body: ReplaceFrameRequest = {
    description: text('description', frame?.description),
    status,
    statusReason,
    location: {
      siteName: text('location.siteName', frame?.location.siteName),
      siteNo: text('location.siteNo', frame?.location.siteNo),
      inventorySiteNo: inventorySiteNo(),
      panelNumber: text('location.panelNumber', frame?.location.panelNumber),
      environment: selection<FrameEnvironment>('location.environment'),
      address: text('location.address', frame?.location.address),
      region: text('location.region', frame?.location.region),
      town: text('location.town', frame?.location.town),
      postcode: text('location.postcode', frame?.location.postcode),
      countryCode: text('location.countryCode', frame?.location.countryCode),
      coordinates: lat === null || lon === null ? null : { latitude: lat, longitude: lon },
      distanceToClosestSchool: number('location.distanceToClosestSchool', 0, 2_147_483_647, true),
    },
    format: {
      formatCode: text('format.formatCode', frame?.format.formatCode),
      displayType: selection<DisplayType>('format.displayType'),
      illuminationTypeId: number('format.illuminationTypeId', 1, 3, true) as 1 | 2 | 3 | null,
      numberOfSlots: number('format.numberOfSlots', 0, 32_767, true),
      sizeCode: text('format.sizeCode', frame?.format.sizeCode),
      aspectRatioCode: text('format.aspectRatioCode', frame?.format.aspectRatioCode),
      pixelHeight: number('format.pixelHeight', 0, 2_147_483_647, true),
      pixelWidth: number('format.pixelWidth', 0, 2_147_483_647, true),
      sizeClass: selection<SizeClass>('format.sizeClass'),
    },
    commercial: {
      impactWeight: number('commercial.impactWeight', -99_999_999.9999, 99_999_999.9999),
      productionRateCard: number('commercial.productionRateCard', -9_999_999_999.99, 9_999_999_999.99),
      pricingGrade: selection<PricingGrade>('commercial.pricingGrade'),
      premium: values['commercial.premium'] ? values['commercial.premium'] === 'true' : null,
    },
    externalReferences: frame?.externalReferences ?? [],
  }
  return { body, errors }
}
