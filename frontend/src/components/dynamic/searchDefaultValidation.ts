export function searchDefaultField(query: any, relationFields: any[] = []) {
  if (query?.field?.fieldType !== 'RELATION') return query?.field
  return relationFields.find((field: any) => field.fieldCode === query.relationFieldCode) || null
}

export function searchDefaultValues(query: any): string[] {
  if (!query || ['IS_NULL', 'IS_NOT_NULL'].includes(query.queryOperator)) return []
  if (['DATE', 'DATETIME'].includes(query.field?.fieldType)
    && ['BETWEEN', 'EQ'].includes(query.queryOperator)
    && query.defaultPreset && query.defaultPreset !== 'FIXED') return []
  if (query.queryOperator === 'BETWEEN') {
    return (query.defaultRange || []).map((value: any) => String(value ?? '').trim()).filter(Boolean)
  }
  if (query.queryOperator === 'IN') {
    if (query.field?.fieldType === 'ENUM') return (query.defaultDictValues || []).map(String)
    if (query.field?.fieldType === 'RELATION') return (query.defaultRelationValues || []).map(String)
    return String(query.defaultRaw || '').split(/[,，]/).map(value => value.trim()).filter(Boolean)
  }
  const value = String(query.defaultRaw ?? '').trim()
  return value ? [value] : []
}

function configOf(field: any) {
  try { return JSON.parse(field?.config || '{}') } catch { return {} }
}

function configNumber(value: any): number | null {
  if (value == null || value === '') return null
  const number = Number(value)
  return Number.isFinite(number) ? number : null
}

function validDate(year: number, month: number, day: number) {
  const date = new Date(0)
  date.setUTCFullYear(year, month - 1, day)
  date.setUTCHours(0, 0, 0, 0)
  return date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day
}

function validDateText(value: string, dateOnly: boolean) {
  const match = value.match(dateOnly
    ? /^(\d{4})-(\d{2})-(\d{2})$/
    : /^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2}):(\d{2})$/)
  if (!match) return false
  if (!validDate(Number(match[1]), Number(match[2]), Number(match[3]))) return false
  return dateOnly || (Number(match[4]) < 24 && Number(match[5]) < 60 && Number(match[6]) < 60)
}

function serialError(field: any, value: string) {
  const rule = field?.serial || {}
  const prefix = String(rule.prefix || '')
  const digits = Number(rule.seqDigits || 4)
  if (!value.startsWith(prefix)) return `${field.fieldName} 单号前缀必须为 ${prefix || '空'}`
  let rest = value.slice(prefix.length)
  const format = String(rule.dateFormat ?? 'yyyyMMdd')
  const patterns: Record<string, RegExp> = {
    '': /^/,
    yyyy: /^(\d{4})/,
    yyyyMM: /^(\d{4})(\d{2})/,
    yyyyMMdd: /^(\d{4})(\d{2})(\d{2})/
  }
  const match = rest.match(patterns[format])
  if (!match) return `${field.fieldName} 单号日期格式必须为 ${format || '无日期'}`
  if (format === 'yyyyMMdd' && !validDate(Number(match[1]), Number(match[2]), Number(match[3]))) {
    return `${field.fieldName} 单号日期无效`
  }
  if (format === 'yyyyMM' && (Number(match[2]) < 1 || Number(match[2]) > 12)) return `${field.fieldName} 单号月份无效`
  rest = rest.slice(match[0].length)
  if (!new RegExp(`^\\d{${digits}}$`).test(rest)) return `${field.fieldName} 流水号必须为 ${digits} 位数字`
  return null
}

export function validateSearchDefaultValue(field: any, input: any): string | null {
  if (field == null || input == null || String(input).trim() === '') return null
  const value = String(input).trim()
  const config = configOf(field)
  const name = field.fieldName || field.fieldCode || '字段'
  if (field.fieldType === 'SERIAL') return serialError(field, value)
  if (field.fieldType === 'NUMBER') {
    if (!/^[+-]?(?:\d+(?:\.\d*)?|\.\d+)$/.test(value)) return `${name} 必须是数值`
    const scale = Number(config.scale || 0)
    const [, fraction = ''] = value.replace(/^[+-]/, '').split('.')
    const significantFraction = fraction.replace(/0+$/, '')
    if (scale === 0 && significantFraction) return `${name} 必须是整数`
    if (fraction.length > scale) return `${name} 小数位数不能超过 ${scale} 位`
    if (config.allowNegative === false && Number(value) < 0) return `${name} 不允许负数`
    const min = configNumber(config.min)
    const max = configNumber(config.max)
    if (min != null && Number(value) < min) return `${name} 不能小于 ${config.min}`
    if (max != null && Number(value) > max) return `${name} 不能大于 ${config.max}`
    return null
  }
  if (field.fieldType === 'TEXT' || field.fieldType === 'TEXTAREA') {
    const maxLength = Number(config.maxLength || (field.fieldType === 'TEXT' ? 255 : 2000))
    if (value.length > maxLength) return `${name} 长度不能超过 ${maxLength} 个字符`
    if (config.regex) {
      try {
        if (!new RegExp(config.regex).test(value)) return config.regexMessage || `${name} 格式不正确`
      } catch {
        return `${name} 的正则配置无效`
      }
    }
  }
  if (field.fieldType === 'DATE' && !validDateText(value, true)) return `${name} 格式必须为 yyyy-MM-dd`
  if (field.fieldType === 'DATETIME' && !validDateText(value, false)) return `${name} 格式必须为 yyyy-MM-dd HH:mm:ss`
  if (field.fieldType === 'TIME' && !/^(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d$/.test(value)) return `${name} 格式必须为 HH:mm:ss`
  return null
}

export function validateSearchDefault(query: any, relationFields: any[] = []) {
  const values = searchDefaultValues(query)
  if (!values.length) return null
  const field = searchDefaultField(query, relationFields)
  if (field == null) return query?.field?.fieldType === 'RELATION' ? '请选择关联搜索字段' : null
  for (const value of values) {
    const error = validateSearchDefaultValue(field, value)
    if (error) return error
  }
  return null
}
