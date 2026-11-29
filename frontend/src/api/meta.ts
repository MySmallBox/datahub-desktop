import { get, post, put, del, http } from './http'

export interface FieldMeta {
  id: string
  fieldCode: string
  fieldName: string
  fieldType: string
  description?: string
  isRequired: number
  isUnique: number
  isSystem: number
  status: number
  sortNo: number
  defaultValue?: string
  config?: string
}

export interface RelationMeta {
  targetTableCode: string
  targetFieldCode: string
  displayFieldCodes: string[]
  searchFieldCodes: string[]
  onDelete: string
}

export interface TableMeta {
  id: string
  tableName: string
  tableCode: string
  physicalName: string
  description?: string
  status: number
}

export const tableApi = {
  list: () => get<TableMeta[]>('/api/tables'),
  detail: (code: string) => get<any>(`/api/tables/${code}`),
  create: (data: any) => post<any>('/api/tables', data),
  update: (code: string, data: any) => put<void>(`/api/tables/${code}`, data),
  remove: (code: string, confirm = false) => del<any>(`/api/tables/${code}`, { confirm }),
  addField: (code: string, data: any) => post<any>(`/api/tables/${code}/fields`, data),
  updateField: (code: string, fieldCode: string, data: any) => put<any>(`/api/tables/${code}/fields/${fieldCode}`, data),
  removeField: (code: string, fieldCode: string, confirm = false) => del<any>(`/api/tables/${code}/fields/${fieldCode}`, { confirm }),
  indexes: (code: string) => get<any[]>(`/api/tables/${code}/indexes`),
  createIndex: (code: string, data: any) => post<any>(`/api/tables/${code}/indexes`, data),
  removeIndex: (code: string, indexId: string) => del<void>(`/api/tables/${code}/indexes/${indexId}`),
  relations: (code: string) => get<any[]>(`/api/tables/${code}/relations`),
  createRelation: (code: string, data: any) => post<any>(`/api/tables/${code}/relations`, data),
  updateRelationOwnerField: (code: string, relationId: string, data: any) =>
    put<any>(`/api/tables/${code}/relations/${relationId}/owner-field`, data),
  removeRelation: (code: string, relationId: string) => del<void>(`/api/tables/${code}/relations/${relationId}`)
}

export const dataApi = {
  query: (code: string, req: any) => post<any>(`/api/data/${code}/query`, req),
  get: (code: string, id: string) => get<any>(`/api/data/${code}/${id}`),
  relations: (code: string, id: string, detailCode = 'DEFAULT') =>
    get<any>(`/api/data/${code}/${id}/relations`, { detailCode }),
  filters: (code: string, listCode = 'DEFAULT') =>
    get<any[]>(`/api/data/${code}/filters`, { listCode }),
  saveFilter: (code: string, name: string, query: any, listCode = 'DEFAULT') =>
    post<void>(`/api/data/${code}/filters?listCode=${encodeURIComponent(listCode)}`, { name, ...query }),
  deleteFilter: (code: string, id: string) =>
    del<void>(`/api/data/${code}/filters/${id}`),
  queryRelation: (code: string, id: string, relationId: string, req: any) =>
    post<any>(`/api/data/${code}/${id}/relations/${relationId}/query`, req),
  relationCreateContext: (code: string, id: string, relationId: string) =>
    get<any>(`/api/data/${code}/${id}/relations/${relationId}/create-context`),
  createRelationRecord: (code: string, id: string, relationId: string, values: any) =>
    post<any>(`/api/data/${code}/${id}/relations/${relationId}/create`, values),
  importRelationRecord: (code: string, id: string, relationId: string, file: File, strategy: string, templateCode?: string) => {
    const form = new FormData()
    form.append('file', file)
    const query = new URLSearchParams({ strategy })
    if (templateCode) query.set('templateCode', templateCode)
    return http.post(`/api/data/${code}/${id}/relations/${relationId}/import?${query.toString()}`, form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    }) as Promise<any>
  },
  create: (code: string, values: any) => post<any>(`/api/data/${code}`, values),
  update: (code: string, id: string, values: any) => put<void>(`/api/data/${code}/${id}`, values),
  remove: (code: string, id: string) => del<void>(`/api/data/${code}/${id}`),
  batchRemove: (code: string, ids: string[]) => post<any>(`/api/data/${code}/batch-delete`, { ids }),
  batchCreate: (code: string, rows: any[]) => post<any>(`/api/data/${code}/batch-create`, { rows }),
  recycle: (code: string, page = 1, size = 20) => get<any>(`/api/data/${code}/recycle`, { page, size }),
  restore: (code: string, id: string) => post<void>(`/api/data/${code}/recycle/${id}/restore`),
  purge: (code: string, id: string) => del<void>(`/api/data/${code}/recycle/${id}`),
  relationOptions: (code: string, fieldCode: string, keyword?: string, valueFieldCode?: string) =>
    get<any[]>(`/api/data/${code}/relation-options/${fieldCode}`, { keyword, limit: 20, valueFieldCode })
}

export const dictApi = {
  list: () => get<any[]>('/api/dictionaries'),
  create: (data: any) => post<any>('/api/dictionaries', data),
  update: (code: string, data: any) => put<void>(`/api/dictionaries/${code}`, data),
  remove: (code: string) => del<void>(`/api/dictionaries/${code}`),
  items: (code: string) => get<any[]>(`/api/dictionaries/${code}/items`),
  addItem: (code: string, data: any) => post<any>(`/api/dictionaries/${code}/items`, data),
  updateItem: (code: string, itemId: string, data: any) => put<void>(`/api/dictionaries/${code}/items/${itemId}`, data),
  removeItem: (code: string, itemId: string) => del<void>(`/api/dictionaries/${code}/items/${itemId}`),
  sortItems: (code: string, ids: string[]) => put<void>(`/api/dictionaries/${code}/items-sort`, ids)
}

export const layoutApi = {
  getForm: (code: string, formCode = 'DEFAULT') => get<any>(`/api/layouts/${code}/forms/${formCode}`),
  saveForm: (code: string, data: any, formCode = 'DEFAULT') => put<void>(`/api/layouts/${code}/forms/${formCode}`, data),
  listForms: (code: string) => get<any[]>(`/api/layouts/${code}/forms`),
  createForm: (code: string, data: any) => post<void>(`/api/layouts/${code}/forms`, data),
  deleteForm: (code: string, formCode: string) => del<void>(`/api/layouts/${code}/forms/${formCode}`),
  getList: (code: string, listCode = 'DEFAULT') => get<any>(`/api/layouts/${code}/lists/${listCode}`),
  saveList: (code: string, data: any, listCode = 'DEFAULT') => put<void>(`/api/layouts/${code}/lists/${listCode}`, data),
  listLists: (code: string) => get<any[]>(`/api/layouts/${code}/lists`),
  createList: (code: string, data: any) => post<void>(`/api/layouts/${code}/lists`, data),
  deleteList: (code: string, listCode: string) => del<void>(`/api/layouts/${code}/lists/${listCode}`),
  getDetail: (code: string, detailCode = 'DEFAULT') => get<any>(`/api/layouts/${code}/details/${detailCode}`),
  saveDetail: (code: string, data: any, detailCode = 'DEFAULT') =>
    put<void>(`/api/layouts/${code}/details/${detailCode}`, data),
  listDetails: (code: string) => get<any[]>(`/api/layouts/${code}/details`),
  createDetail: (code: string, data: any) => post<void>(`/api/layouts/${code}/details`, data),
  deleteDetail: (code: string, detailCode: string) => del<void>(`/api/layouts/${code}/details/${detailCode}`),
  buttons: (code: string, listCode = 'DEFAULT') => get<any[]>(`/api/layouts/${code}/buttons`, { listCode }),
  saveButtons: (code: string, buttons: any[], listCode = 'DEFAULT') =>
    http.put(`/api/layouts/${code}/buttons?listCode=${encodeURIComponent(listCode)}`, buttons) as Promise<void>
}

export const menuApi = {
  tree: (enabledOnly = false) => get<any[]>('/api/menus/tree', { enabledOnly }),
  create: (data: any) => post<any>('/api/menus', data),
  update: (id: string, data: any) => put<void>(`/api/menus/${id}`, data),
  remove: (id: string) => del<void>(`/api/menus/${id}`),
  sort: (moves: any[]) => put<void>('/api/menus/sort', moves)
}

export const fileApi = {
  uploadUrl: '/api/files/upload',
  info: (id: string) => get<any>(`/api/files/${id}/info`),
  downloadUrl: (id: string) => `/api/files/${id}/download`,
  previewUrl: (id: string) => `/api/files/${id}/preview`,
  remove: (id: string) => del<void>(`/api/files/${id}`),
  byTable: (code: string) => get<any[]>(`/api/files/by-table/${code}`),
  list: (keyword: string | undefined, page = 1, size = 20) => get<any>('/api/files', { keyword, page, size })
}

export interface ExcelTemplateMeta {
  id: string
  templateCode: string
  templateName: string
  templateType: 'IMPORT' | 'EXPORT'
  isDefault: boolean
  fieldCount: number
}

export interface ExcelTemplateDetail extends ExcelTemplateMeta {
  fields: Array<{ fieldCode: string; header: string }>
}

export const excelApi = {
  templateUrl: (code: string, templateCode?: string) =>
    `/api/excel/${code}/template${templateCode ? `?templateCode=${encodeURIComponent(templateCode)}` : ''}`,
  listTemplates: (code: string) => get<ExcelTemplateMeta[]>(`/api/excel/${code}/templates`),
  getTemplate: (code: string, type: string, templateCode: string) =>
    get<ExcelTemplateDetail>(`/api/excel/${code}/templates/${type}/${templateCode}`),
  createTemplate: (code: string, type: string, data: any) =>
    post<void>(`/api/excel/${code}/templates/${type}`, data),
  saveTemplate: (code: string, type: string, templateCode: string, data: any) =>
    put<void>(`/api/excel/${code}/templates/${type}/${templateCode}`, data),
  setDefaultTemplate: (code: string, type: string, templateCode: string) =>
    put<void>(`/api/excel/${code}/templates/${type}/${templateCode}/default`),
  deleteTemplate: (code: string, type: string, templateCode: string) =>
    del<void>(`/api/excel/${code}/templates/${type}/${templateCode}`),
  exportData: (code: string, body: any) => http.post(`/api/excel/${code}/export`, body, { responseType: 'blob' }),
  importData: (code: string, file: File, strategy: string, templateCode?: string) => {
    const form = new FormData()
    form.append('file', file)
    const query = new URLSearchParams({ strategy })
    if (templateCode) query.set('templateCode', templateCode)
    return http.post(`/api/excel/${code}/import?${query.toString()}`, form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    }) as Promise<any>
  },
  errorFile: (body: any) => http.post('/api/excel/error-file', body, { responseType: 'blob' })
}

export function downloadBlob(blob: any, filename: string) {
  const url = URL.createObjectURL(blob instanceof Blob ? blob : new Blob([blob]))
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}

export const appPackageApi = {
  export: () => http.get('/api/app-packages/export', { responseType: 'blob' }),
  preview: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return http.post('/api/app-packages/preview', form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    }) as Promise<any>
  },
  import: (file: File, conflict: 'FAIL' | 'RENAME') => {
    const form = new FormData()
    form.append('file', file)
    return http.post(`/api/app-packages/import?conflict=${conflict}`, form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    }) as Promise<any>
  },
  templates: () => get<any[]>('/api/app-packages/templates'),
  install: (code: string, conflict: 'FAIL' | 'RENAME' = 'FAIL') =>
    post<any>(`/api/app-packages/templates/${encodeURIComponent(code)}/install?conflict=${conflict}`)
}

export const viewApi = {
  list: () => get<any[]>('/api/views'),
  detail: (code: string) => get<any>(`/api/views/${code}`),
  create: (data: any) => post<any>('/api/views', data),
  update: (code: string, data: any) => put<void>(`/api/views/${code}`, data),
  remove: (code: string) => del<void>(`/api/views/${code}`),
  execute: (sql: string, limit = 100) => post<any>('/api/views/execute', { sql, limit }),
  detectFields: (code: string) => post<any[]>(`/api/views/${code}/detect-fields`),
  saveFields: (code: string, items: any[]) => put<void>(`/api/views/${code}/fields`, items),
  query: (code: string, req: any) => post<any>(`/api/views/${code}/query`, req),
  saveMapping: (code: string, data: any) => put<void>(`/api/views/${code}/mapping`, data),
  writeUpdate: (code: string, pk: string, values: any) => put<void>(`/api/views/${code}/data/${pk}`, values),
  writeDelete: (code: string, pk: string) => del<void>(`/api/views/${code}/data/${pk}`)
}

export const reportApi = {
  list: () => get<any[]>('/api/reports'),
  detail: (code: string) => get<any>(`/api/reports/${code}`),
  create: (data: any) => post<any>('/api/reports', data),
  update: (code: string, data: any) => put<void>(`/api/reports/${code}`, data),
  remove: (code: string) => del<void>(`/api/reports/${code}`),
  data: (code: string) => get<any>(`/api/reports/${code}/data`)
}

export const FIELD_TYPES = [
  { value: 'TEXT', label: '单行文本' },
  { value: 'TEXTAREA', label: '多行文本' },
  { value: 'NUMBER', label: '数值' },
  { value: 'SERIAL', label: '单号' },
  { value: 'DATE', label: '日期' },
  { value: 'DATETIME', label: '日期时间' },
  { value: 'TIME', label: '时间' },
  { value: 'ENUM', label: '枚举' },
  { value: 'RELATION', label: '关联' },
  { value: 'IMAGE', label: '图片' },
  { value: 'FILE', label: '文件' }
]

export const QUERY_OPS = [
  { value: 'EQ', label: '等于' },
  { value: 'NE', label: '不等于' },
  { value: 'LIKE', label: '包含' },
  { value: 'GT', label: '大于' },
  { value: 'GE', label: '大于等于' },
  { value: 'LT', label: '小于' },
  { value: 'LE', label: '小于等于' },
  { value: 'BETWEEN', label: '区间' },
  { value: 'IN', label: '多值匹配' },
  { value: 'IS_NULL', label: '为空' },
  { value: 'IS_NOT_NULL', label: '不为空' }
]

export function opsForType(type: string): string[] {
  if (['NUMBER', 'DATE', 'DATETIME', 'TIME'].includes(type)) {
    return ['EQ', 'NE', 'GT', 'GE', 'LT', 'LE', 'BETWEEN', 'IN', 'IS_NULL', 'IS_NOT_NULL']
  }
  if (['IMAGE', 'FILE'].includes(type)) {
    return ['IS_NULL', 'IS_NOT_NULL']
  }
  if (type === 'RELATION') {
    return ['LIKE', 'EQ', 'NE', 'IN', 'IS_NULL', 'IS_NOT_NULL']
  }
  return ['EQ', 'NE', 'LIKE', 'IN', 'IS_NULL', 'IS_NOT_NULL']
}

export function fieldTypeLabel(type: string): string {
  return FIELD_TYPES.find(t => t.value === type)?.label || type
}