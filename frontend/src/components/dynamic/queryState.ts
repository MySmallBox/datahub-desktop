export type QueryItem = {
  fieldCode: string
  queryOperator?: string
  relationFieldCode?: string | null
}

export type QueryCondition = {
  fieldCode: string
  op?: string
  value?: any
  relationFieldCode?: string
}

export function normalizeInValues(value: any): string[] {
  const values = Array.isArray(value) ? value : [value]
  return values.flatMap(item => String(item ?? '').split(/[,，]/))
    .map(item => item.trim()).filter(Boolean)
}

function matches(item: QueryItem, condition: QueryCondition) {
  return item.fieldCode === condition.fieldCode
    && (item.queryOperator || 'EQ') === (condition.op || 'EQ')
    && (item.relationFieldCode || null) === (condition.relationFieldCode || null)
}

export function restoreQuery(request: any, items: QueryItem[], keywordSearchEnabled = true) {
  const values: Record<string, any> = {}
  const hiddenConditions: QueryCondition[] = []
  for (const condition of request?.conditions || []) {
    if (!items.some(item => matches(item, condition))) {
      hiddenConditions.push({ ...condition })
      continue
    }
    const op = condition.op || 'EQ'
    if (op === 'BETWEEN') {
      values[condition.fieldCode] = Array.isArray(condition.value)
        ? [...condition.value]
        : [condition.value ?? '', '']
    } else if (op === 'IN') {
      values[condition.fieldCode] = condition.relationFieldCode
        ? normalizeInValues(condition.value)
        : Array.isArray(condition.value)
          ? condition.value.join(', ')
          : String(condition.value ?? '')
    } else {
      values[condition.fieldCode] = condition.value ?? true
    }
  }
  return {
    values,
    hiddenConditions,
    keyword: keywordSearchEnabled ? request?.keyword || '' : '',
    sorts: [...(request?.sorts || [])]
  }
}

export function keywordSearchQuery(enabled: any, keyword: any, fields: any) {
  if (enabled !== true) return {}
  return {
    keyword: keyword || undefined,
    keywordFields: fields?.length ? fields : undefined
  }
}

export function unrepresentedConditions(conditions: QueryCondition[], items: QueryItem[]) {
  return conditions.filter(condition => !items.some(item => matches(item, condition)))
}

export function normalizeSearchColumns(value: any): number {
  const columns = Number(value)
  return Number.isInteger(columns) && columns >= 1 && columns <= 4 ? columns : 2
}

export function searchGridColumns(value: any): string {
  return `repeat(${normalizeSearchColumns(value)}, minmax(0, 1fr))`
}

export function withQueryFieldRelation(item: any) {
  return { ...item.field, relation: item.relation || null, serial: item.serial || item.field?.serial || null }
}

export function buildDesignerQueryItem(field: any, operator: string) {
  const relation = field.fieldType === 'RELATION' ? field.relation : null
  return {
    fieldCode: field.fieldCode,
    field,
    queryOperator: operator,
    relationFieldCode: relation
      ? relation.displayFieldCodes?.[0] || relation.targetFieldCode || '' : null,
    defaultRaw: '',
    defaultRange: ['', ''],
    defaultDictValues: [],
    defaultRelationValues: [],
    defaultPreset: '',
    defaultAmount: 1,
    defaultUnit: 'DAY'
  }
}
