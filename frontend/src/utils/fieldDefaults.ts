export function nowStr(kind: string): string {
  const d = new Date()
  const p = (n: number) => String(n).padStart(2, '0')
  const date = `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
  const time = `${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
  if (kind === 'DATE') return date
  if (kind === 'TIME') return time
  return `${date} ${time}`
}

export function resolveCreateDefault(item: any): any {
  const dv = item.defaultValue ?? item.field?.defaultValue
  if (dv === null || dv === undefined || dv === '') return undefined
  const t = item.field?.fieldType
  if (dv === 'TODAY' && t === 'DATE') return nowStr('DATE')
  if (dv === 'NOW' && (t === 'DATETIME' || t === 'TIME')) return nowStr(t)
  return dv
}