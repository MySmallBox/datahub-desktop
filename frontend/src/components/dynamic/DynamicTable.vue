<template>
  <div class="dynamic-table" :class="{ 'fill-height': fillHeight }">
    <el-card v-if="!preview" class="query-card">
      <el-form label-width="84px" class="query-form" :style="{ gridTemplateColumns: searchGridColumns(props.layout.searchColumns) }">
        <template v-for="item in shownQueryItems" :key="item.fieldCode">
          <el-form-item :label="item.field.fieldName">
            <div class="query-control">
              <template v-if="item.queryOperator === 'BETWEEN'">
                <DynamicField
                  :type="item.field.fieldType" :field-code="item.fieldCode" :table-code="tableCode"
                  :config="parseConfig(item.field.config)"
                  :model-value="queryValues[item.fieldCode]?.[0]"
                  @update:model-value="(v: any) => setRange(item.fieldCode, 0, v)"
                />
                <span class="range-separator">~</span>
                <DynamicField
                  :type="item.field.fieldType" :field-code="item.fieldCode" :table-code="tableCode"
                  :config="parseConfig(item.field.config)"
                  :model-value="queryValues[item.fieldCode]?.[1]"
                  @update:model-value="(v: any) => setRange(item.fieldCode, 1, v)"
                />
              </template>
              <span v-else-if="['IS_NULL', 'IS_NOT_NULL'].includes(item.queryOperator)" class="query-hint">（无需输入值）</span>
              <RelationSelect
                v-else-if="item.field.fieldType === 'RELATION' && item.relationFieldCode"
                v-model="queryValues[item.fieldCode]"
                :table-code="tableCode"
                :field-code="item.fieldCode"
                :relation-field-code="item.relationFieldCode"
                :multiple="item.queryOperator === 'IN'"
                allow-create
                :placeholder="`搜索被关联字段 ${item.relationFieldCode}`"
              />
              <el-input
                v-else-if="item.queryOperator === 'IN'"
                v-model="queryValues[item.fieldCode]"
                placeholder="多值用逗号分隔"
                clearable
              />
              <DynamicField
                v-else
                :type="item.field.fieldType" :field-code="item.fieldCode" :table-code="tableCode"
                :config="parseConfig(item.field.config)"
                :model-value="queryValues[item.fieldCode]"
                @update:model-value="(v: any) => (queryValues[item.fieldCode] = v)"
              />
            </div>
          </el-form-item>
        </template>
        <el-form-item v-if="props.layout.keywordSearchEnabled === true" label="关键词">
          <div class="query-control">
            <el-input v-model="keyword" placeholder="全文关键词" clearable @keyup.enter="doQuery" />
          </div>
        </el-form-item>
        <el-form-item class="query-actions">
          <el-button type="primary" size="small" @click="doQuery">
            <el-icon><Search /></el-icon>&nbsp;查询
          </el-button>
          <el-button size="small" @click="doReset">重置</el-button>
          <el-button v-if="queryItems.length > 3" link type="primary" size="small" @click="expanded = !expanded">
            {{ expanded ? '收起' : '展开' }}
          </el-button>
        </el-form-item>
      </el-form>
      <slot name="filters" />
      <div v-if="activeHiddenConditions.length" class="hidden-query-conditions">
        <span>已应用未显示字段条件：</span>
        <el-tag v-for="condition in activeHiddenConditions"
               :key="`${condition.fieldCode}:${condition.op || 'EQ'}:${condition.relationFieldCode || ''}`" size="small">
          {{ condition.fieldCode }} {{ condition.op || 'EQ' }}{{ condition.relationFieldCode ? `（${condition.relationFieldCode}）` : '' }}
        </el-tag>
        <el-button link type="primary" size="small" @click="clearHiddenConditions">清除</el-button>
      </div>
    </el-card>

    <el-card class="table-card">
      <div class="toolbar">
        <div>
          <el-button v-for="b in topButtons" :key="b.key"
                     :type="btnType(b)" :plain="b.style === 'plain'" :link="b.style === 'link'"
                     :text="b.style === 'text'" :round="b.style === 'round'"
                     :disabled="preview || (readonly && (['create', 'update', 'delete', 'import'].includes(b.key) || b.action === 'IMPORT'))
                       || (createDisabled && (b.key === 'create' || b.action === 'CREATE'))
                       || (b.key === 'update' && selection.length !== 1)
                       || (b.action === 'EDIT' && selection.length !== 1)
                       || (b.action === 'DETAIL' && selection.length !== 1)
                       || (b.key === 'delete' && !selection.length)"
                     :title="createDisabled && (b.key === 'create' || b.action === 'CREATE') ? createDisabledReason : undefined"
                     @click="onTopClick(b)">
            <el-icon v-if="b.key === 'create'"><Plus /></el-icon>&nbsp;{{ b.label }}
          </el-button>
        </div>
        <el-popover trigger="click" width="200">
          <template #reference>
            <el-button circle title="列显示控制"><el-icon><Operation /></el-icon></el-button>
          </template>
          <el-checkbox v-for="item in layout.items" :key="columnKey(item)" v-model="item.visible"
                       :label="item.relationId ? `${item.tableName} · ${item.field.fieldName}` : item.field.fieldName"
                       style="display: block" />
        </el-popover>
      </div>

      <el-table
        class="data-table"
        :data="records"
        v-loading="loading"
        border
        stripe
        @selection-change="(v: any[]) => (selection = v)"
        @sort-change="onSortChange"
      >
        <el-table-column v-if="!preview" type="selection" width="45" />
        <el-table-column
          v-for="item in visibleColumns"
          :key="columnKey(item)"
          :prop="columnKey(item)"
          :label="item.field.fieldName"
          :width="item.width || undefined"
          :min-width="item.width ? undefined : 120"
          :align="item.align || 'left'"
          :fixed="item.fixed || undefined"
          :sortable="!item.relationId && item.sortable ? 'custom' : false"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <FileValue
              v-if="item.field.fieldType === 'IMAGE' || item.field.fieldType === 'FILE'"
              :value="rawValue(row, item)"
              :type="item.field.fieldType"
              :names="fileNames"
              compact
            />
            <span v-else class="text-cell" :title="displayValue(row, item)">{{ displayValue(row, item) }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="rowButtons.length && !hideActions" label="操作" :width="rowButtons.length * 70 + 20" fixed="right">
          <template #default="{ row }">
            <el-button v-for="b in rowButtons" :key="b.key" size="small"
                       :type="btnType(b)" :plain="b.style === 'plain'" :link="b.style === 'link'"
                       :text="b.style === 'text'" :round="b.style === 'round'"
                       :disabled="preview || (readonly && b.key !== 'detail' && b.action !== 'DETAIL')
                         || (createDisabled && b.action === 'CREATE') || !condEnabled(row, b)"
                       @click="onRowClick(b, row)">{{ b.label }}</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-if="!preview"
        class="table-pagination"
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :page-sizes="[10, 20, 50, 100]"
        layout="total, sizes, prev, pager, next, jumper"
        @current-change="load"
        @size-change="doQuery"
      />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted, watch } from 'vue'
import DynamicField from './DynamicField.vue'
import FileValue from './FileValue.vue'
import RelationSelect from './RelationSelect.vue'
import { restoreQuery, unrepresentedConditions, normalizeInValues, searchGridColumns, keywordSearchQuery, type QueryCondition } from './queryState'
import { resolveDefaultQueryValue } from './timeQueryDefaults'
import { dataApi, fileApi } from '@/api/meta'

const props = defineProps<{
  tableCode: string
  layout: any
  readonly?: boolean
  hideActions?: boolean
  extraConditions?: any[]
  queryLoader?: (request: any) => Promise<any>
  createDisabled?: boolean
  createDisabledReason?: string
  preview?: boolean
  previewRecords?: any[]
  fillHeight?: boolean
}>()
const emit = defineEmits(['create', 'edit', 'detail', 'delete', 'import', 'export', 'custom'])

const records = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)
const selection = ref<any[]>([])
const keyword = ref('')
const expanded = ref(false)
watch(() => props.layout.defaultSearchExpanded, value => {
  expanded.value = value === true
}, { immediate: true })
const queryValues = reactive<Record<string, any>>({})
const hiddenConditions = ref<QueryCondition[]>([])
const sorts = ref<any[]>([])
const fileNames = reactive<Record<string, string>>({})
let fileRequestVersion = 0

const queryItems = computed(() =>
  (props.layout.items || []).filter((i: any) => i.isQuery)
    .sort((a: any, b: any) => a.querySortNo - b.querySortNo))
const shownQueryItems = computed(() => expanded.value ? queryItems.value : queryItems.value.slice(0, 3))
const activeHiddenConditions = computed(() => unrepresentedConditions(hiddenConditions.value, queryItems.value))
const visibleColumns = computed(() =>
  (props.layout.items || []).filter((i: any) => i.visible).sort((a: any, b: any) => a.sortNo - b.sortNo))
const topButtons = computed(() => (props.layout.buttonConfig?.top || []).filter((b: any) => b.enabled !== false))
const rowButtons = computed(() => (props.layout.buttonConfig?.row || []).filter((b: any) => b.enabled !== false))

function btnType(b: any) {
  return b.color && b.color !== 'default' ? b.color : undefined
}

function condEnabled(row: any, b: any): boolean {
  const ew = b.enableWhen
  if (!ew || !ew.fieldCode) return true
  const v = row[ew.fieldCode]
  const target = ew.value
  switch (ew.op) {
    case 'IS_NULL': return v === null || v === undefined || v === ''
    case 'IS_NOT_NULL': return v !== null && v !== undefined && v !== ''
    case 'EQ': return String(v ?? '') === String(target ?? '')
    case 'NE': return String(v ?? '') !== String(target ?? '')
    case 'GT': return Number(v) > Number(target)
    case 'GE': return Number(v) >= Number(target)
    case 'LT': return Number(v) < Number(target)
    case 'LE': return Number(v) <= Number(target)
    default: return true
  }
}

function onTopClick(b: any) {
  if (props.preview || (props.createDisabled && (b.key === 'create' || b.action === 'CREATE'))) return
  if (b.key.startsWith('c:')) {
    const payload: any = { button: b, row: ['EDIT', 'DETAIL'].includes(b.action) ? selection.value[0] : undefined }
    if (b.action === 'EXPORT') payload.query = buildRequest()
    emit('custom', payload)
    return
  }
  if (b.key === 'create') emit('create')
  else if (b.key === 'update') { if (selection.value.length === 1) emit('edit', selection.value[0]) }
  else if (b.key === 'delete') { if (selection.value.length) emit('delete', selection.value) }
  else if (b.key === 'import') emit('import')
  else if (b.key === 'export') emit('export', buildRequest())
}

function onRowClick(b: any, row: any) {
  if (props.preview || (props.createDisabled && b.action === 'CREATE')) return
  if (b.key.startsWith('c:')) { emit('custom', { button: b, row }); return }
  if (b.key === 'detail') emit('detail', row)
  else if (b.key === 'edit') emit('edit', row)
  else if (b.key === 'delete') emit('delete', [row])
}

function parseConfig(json?: string) {
  try { return JSON.parse(json || '{}') } catch { return {} }
}

function setRange(code: string, idx: number, v: any) {
  if (!queryValues[code]) queryValues[code] = [null, null]
  queryValues[code][idx] = v
}

function columnKey(item: any): string {
  return item.relationId ? `${item.relationId}:${item.fieldCode}` : item.fieldCode
}

function rawValue(row: any, item: any): any {
  return item.relationId ? row._related?.[columnKey(item)]?.value : row[item.fieldCode]
}

function displayValue(row: any, item: any): string {
  const type = item.field.fieldType
  const v = rawValue(row, item)
  if (item.relationId) return row._related?.[columnKey(item)]?.displayValue ?? (v ?? '')
  if (type === 'RELATION' || type === 'ENUM') {
    return row._display?.[item.fieldCode] ?? (v ?? '')
  }
  if (type === 'IMAGE' || type === 'FILE') {
    const ids = fileIds(v)
    return ids.length ? ids.length + ' 个文件' : ''
  }
  return v ?? ''
}

function fileIds(value: any): string[] {
  if (!value) return []
  try {
    const parsed = JSON.parse(String(value))
    return Array.isArray(parsed) ? parsed.filter(Boolean).map(String) : []
  } catch {
    return []
  }
}

async function loadFileNames(rows: any[]) {
  const version = ++fileRequestVersion
  const fields: any[] = visibleColumns.value
    .filter((item: any) => ['IMAGE', 'FILE'].includes(item.field.fieldType))
  const ids = new Set<string>(rows.flatMap((row: any) =>
    fields.flatMap((item: any) => fileIds(rawValue(row, item)))))
  await Promise.all([...ids].filter(id => !(id in fileNames)).map(async id => {
    try {
      const info = await fileApi.info(id)
      if (version === fileRequestVersion) fileNames[id] = info.fileName
    } catch {
      if (version === fileRequestVersion) fileNames[id] = ''
    }
  }))
}

function buildRequest(): any {
  const conditions: any[] = [...(props.extraConditions || [])]
  conditions.push(...activeHiddenConditions.value.map(condition => ({ ...condition })))
  for (const item of queryItems.value) {
    const op = item.queryOperator || 'EQ'
    const relation = item.field.fieldType === 'RELATION' && item.relationFieldCode
      ? { relationFieldCode: item.relationFieldCode } : {}
    const value = queryValues[item.fieldCode]
    if (['IS_NULL', 'IS_NOT_NULL'].includes(op)) {
      conditions.push({ fieldCode: item.fieldCode, op, ...relation })
      continue
    }
    if (value === null || value === undefined || value === '') continue
    if (op === 'BETWEEN') {
      if (Array.isArray(value) && (value[0] || value[1])) {
        conditions.push({ fieldCode: item.fieldCode, op, value: [value[0] ?? '', value[1] ?? ''], ...relation })
      }
      continue
    }
    if (op === 'IN') {
      const arr = normalizeInValues(value)
      if (arr.length) conditions.push({ fieldCode: item.fieldCode, op, value: arr, ...relation })
      continue
    }
    conditions.push({ fieldCode: item.fieldCode, op, value, ...relation })
  }
  return {
    conditions,
    ...keywordSearchQuery(props.layout.keywordSearchEnabled, keyword.value, props.layout.keywordFields),
    sorts: sorts.value.length ? sorts.value : (props.layout.defaultSort || []),
    relationColumns: visibleColumns.value.filter((item: any) => item.relationId)
      .map((item: any) => ({ relationId: item.relationId, fieldCode: item.fieldCode })),
    page: page.value,
    size: size.value
  }
}

async function load() {
  loading.value = true
  try {
    const res = props.queryLoader
      ? await props.queryLoader(buildRequest())
      : await dataApi.query(props.tableCode, buildRequest())
    records.value = res.records
    total.value = res.total
    void loadFileNames(records.value)
  } finally {
    loading.value = false
  }
}

function doQuery() {
  page.value = 1
  load()
}

function doReset() {
  Object.keys(queryValues).forEach(k => delete queryValues[k])
  hiddenConditions.value = []
  keyword.value = ''
  sorts.value = []
  doQuery()
}

function clearHiddenConditions() {
  hiddenConditions.value = []
  doQuery()
}

function applyRequest(request: any) {
  const restored = restoreQuery(request, queryItems.value, props.layout.keywordSearchEnabled === true)
  Object.keys(queryValues).forEach(k => delete queryValues[k])
  Object.assign(queryValues, restored.values)
  hiddenConditions.value = restored.hiddenConditions
  keyword.value = restored.keyword
  sorts.value = restored.sorts
  expanded.value = (request?.conditions || []).length > 3
  page.value = 1
  load()
}

function onSortChange({ prop, order }: any) {
  sorts.value = order ? [{ fieldCode: prop, dir: order === 'ascending' ? 'ASC' : 'DESC' }] : []
  load()
}

function applyDefaultQueryValues() {
  for (const item of queryItems.value) {
    const value = resolveDefaultQueryValue(item)
    if (value !== undefined) queryValues[item.fieldCode] = value
  }
}

onMounted(() => {
  size.value = props.layout.pageSize || 10
  if (props.preview) {
    records.value = props.previewRecords || []
    total.value = records.value.length
    return
  }
  applyDefaultQueryValues()
  load()
})

defineExpose({ reload: load, buildRequest, applyRequest })
</script>

<style scoped>
.toolbar { display: flex; justify-content: space-between; align-items: center; }
.query-card :deep(.el-card__body) { padding: 12px 12px 0; }
.query-form { display: grid; column-gap: 12px; }
.query-form :deep(.el-form-item) { display: flex; width: 100%; min-width: 0; margin: 0 0 12px; align-items: flex-start; }
.query-form :deep(.el-form-item__label) { height: 28px; line-height: 28px; white-space: nowrap; }
.query-form :deep(.el-form-item__content) { flex: 1; min-width: 0; }
.query-form :deep(.query-actions) { grid-column: auto / -1; justify-content: flex-end; margin-bottom: 0; }
.query-form :deep(.query-actions .el-form-item__content) { flex: none; }
.query-control { display: flex; width: 100%; min-width: 0; align-items: center; gap: 6px; }
.query-control > * { flex: 1; min-width: 0; }
.query-control .range-separator { flex: none; color: #909399; }
.query-hint { color: #909399; line-height: 28px; }
.hidden-query-conditions { display: flex; align-items: center; flex-wrap: wrap; gap: 6px; margin-bottom: 12px; color: #909399; font-size: 12px; }
.query-card :deep(.el-input__wrapper), .query-card :deep(.el-select__wrapper) { height: 28px; min-height: 28px; }
.table-card { margin-top: 12px; }
.data-table { margin-top: 12px; }
.data-table :deep(.cell) { white-space: nowrap; }
.data-table :deep(.el-table__cell) { padding-top: 4px; padding-bottom: 4px; }
.text-cell { display: block; width: 100%; overflow: hidden; line-height: 30px; text-overflow: ellipsis; white-space: nowrap; }
.table-pagination { display: flex; justify-content: flex-end; margin-top: 12px; }
.dynamic-table.fill-height { display: flex; flex-direction: column; height: 100%; min-height: 0; overflow: hidden; }
.fill-height > .query-card { flex: none; }
.fill-height > .table-card { display: flex; flex: 1; flex-direction: column; min-height: 0; overflow: hidden; }
.fill-height > .table-card :deep(.el-card__body) { display: flex; flex: 1; flex-direction: column; min-height: 0; overflow: hidden; }
.fill-height .toolbar { flex: none; }
.fill-height .data-table { flex: 1; min-height: 0; margin-top: 10px; overflow: auto; }
.fill-height .table-pagination { flex: none; margin-top: 10px; }
</style>