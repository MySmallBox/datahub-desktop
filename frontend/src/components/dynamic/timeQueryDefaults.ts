export type TimeUnit = 'DAY' | 'WEEK' | 'MONTH' | 'YEAR'
export type TimePreset = 'THIS_WEEK' | 'CURRENT_MONTH' | 'CURRENT_YEAR' | 'TODAY' | 'RELATIVE'

export type TimeQueryDefault = {
  preset: TimePreset
  amount?: number
  unit?: TimeUnit
}

const TIME_UNITS: TimeUnit[] = ['DAY', 'WEEK', 'MONTH', 'YEAR']

export function isTimeQueryDefault(value: any): value is TimeQueryDefault {
  return value && typeof value === 'object' && !Array.isArray(value)
    && typeof value.preset === 'string'
    && ['THIS_WEEK', 'CURRENT_MONTH', 'CURRENT_YEAR', 'TODAY', 'RELATIVE'].includes(value.preset)
}

export function resolveTimeQueryDefault(fieldType: string, value: any, now = new Date(), operator = 'EQ'): any {
  if (!['DATE', 'DATETIME'].includes(fieldType) || !isTimeQueryDefault(value)) return undefined
  const range = value.preset !== 'TODAY' && value.preset !== 'RELATIVE'
    ? calendarRange(value.preset, now)
    : null
  if (range) return range.map((date, index) => formatTime(fieldType, date, index === 1))
  if (value.preset === 'TODAY') return formatTime(fieldType, startOfDay(now))
  if (value.preset !== 'RELATIVE') return undefined

  const amount = Number.isInteger(value.amount) && value.amount! > 0 ? value.amount! : 1
  const unit = TIME_UNITS.includes(value.unit as TimeUnit) ? value.unit! : 'DAY'
  const past = shift(now, amount, unit)
  return operator === 'BETWEEN'
    ? [formatTime(fieldType, past), formatTime(fieldType, now)]
    : formatTime(fieldType, past)
}

export function resolveDefaultQueryValue(item: any, now = new Date()): any {
  if (!item?.defaultQueryValue) return undefined
  let value: any = item.defaultQueryValue
  if (typeof value === 'string') {
    try {
      value = JSON.parse(value)
    } catch {
      return value
    }
  }
  if (['DATE', 'DATETIME'].includes(item.field?.fieldType) && isTimeQueryDefault(value)) {
    const resolved = resolveTimeQueryDefault(item.field.fieldType, value, now, item.queryOperator)
    if (item.queryOperator === 'BETWEEN') return Array.isArray(resolved) ? resolved : undefined
    if (item.queryOperator === 'EQ') return resolved != null && !Array.isArray(resolved) ? resolved : undefined
    return undefined
  }
  return value
}

function calendarRange(preset: TimePreset, now: Date): Date[] | null {
  const start = startOfDay(now)
  if (preset === 'THIS_WEEK') {
    const offset = (start.getDay() + 6) % 7
    return [addDays(start, -offset), addDays(start, 6 - offset)]
  }
  if (preset === 'CURRENT_MONTH') {
    const first = new Date(start.getFullYear(), start.getMonth(), 1)
    return [first, new Date(start.getFullYear(), start.getMonth() + 1, 0)]
  }
  if (preset === 'CURRENT_YEAR') {
    return [new Date(start.getFullYear(), 0, 1), new Date(start.getFullYear(), 11, 31)]
  }
  return null
}

function shift(date: Date, amount: number, unit: TimeUnit): Date {
  if (unit === 'DAY') return addDays(date, -amount)
  if (unit === 'WEEK') return addDays(date, -amount * 7)
  const result = new Date(date)
  const day = result.getDate()
  result.setDate(1)
  result.setMonth(result.getMonth() - amount * (unit === 'YEAR' ? 12 : 1))
  const lastDay = new Date(result.getFullYear(), result.getMonth() + 1, 0).getDate()
  result.setDate(Math.min(day, lastDay))
  return result
}

function addDays(date: Date, amount: number): Date {
  const result = new Date(date)
  result.setDate(result.getDate() + amount)
  return result
}

function startOfDay(date: Date): Date {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate())
}

function formatTime(fieldType: string, date: Date, endOfRange = false): string {
  const day = `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
  if (fieldType === 'DATE') return day
  const time = endOfRange ? '23:59:59' : `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
  return `${day} ${time}`
}

function pad(value: number): string {
  return String(value).padStart(2, '0')
}
