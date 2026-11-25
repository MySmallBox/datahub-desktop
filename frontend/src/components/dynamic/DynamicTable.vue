<template>
  <div>
    <el-card v-if="queryItems.length" class="query-card">
      <el-form inline>
        <template v-for="item in shownQueryItems" :key="item.fieldCode">
          <el-form-item :label="item.field.fieldName">
            <template v-if="item.queryOperator === 'BETWEEN'">
              <DynamicField
                :type="item.field.fieldType" :field-code="item.fieldCode" :table-code="tableCode"
                :config="parseConfig(item.field.config)"
                :model-value="queryValues[item.fieldCode]?.[0]"
                @update:model-value="(v: any) => setRange(item.fieldCode, 0, v)"
                style="width: 150px"
              />
              <span style="margin: 0 6px">~</span>
              <DynamicField
                :type="item.field.fieldType" :field-code="item.fieldCode" :table-code="tableCode"
                :config="parseConfig(item.field.config)"
                :model-value="queryValues[item.fieldCode]?.[1]"
                @update:model-value="(v: any) => setRange(item.fieldCode, 1, v)"
                style="width: 150px"
              />
            </template>
            <el-input
              v-else-if="item.queryOperator === 'IN'"
              v-model="queryValues[item.fieldCode]"
              placeholder="多值用逗号分隔"
              style="width: 200px"
              clearable
            />
            <span v-else-if="['IS_NULL', 'IS_NOT_NULL'].includes(item.queryOperator)" style="color: #909399">（无需输入值）</span>
            <DynamicField
              v-else
              :type="item.field.fieldType" :field-code="item.fieldCode" :table-code="tableCode"
              :config="parseConfig(item.field.config)"
              :model-value="queryValues[item.fieldCode]"
              @update:model-value="(v: any) => (queryValues[item.fieldCode] = v)"
              style="width: 200px"
            />
          </el-form-item>
        </template>
        <el-form-item label="关键词">
          <el-input v-model="keyword" placeholder="全文关键词" clearable style="width: 180px" @keyup.enter="doQuery" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="doQuery">
            <el-icon><Search /></el-icon>&nbsp;查询
          </el-button>
          <el-button @click="doReset">重置</el-button>
          <el-button v-if="queryItems.length > 3" link type="primary" @click="expanded = !expanded">
            {{ expanded ? '收起' : '展开' }}
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card style="margin-top: 12px">
      <div class="toolbar">
        <div>
          <template v-for="b in topButtons" :key="b.key">
            <el-button v-if="b.key === 'create'" type="primary" :disabled="readonly" @click="$emit('create')">
              <el-icon><Plus /></el-icon>&nbsp;{{ b.label }}
            </el-button>
            <el-button v-else-if="b.key === 'update'" :disabled="readonly || selection.length !== 1" @click="$emit('edit', selection[0])">{{ b.label }}</el-button>
            <el-button v-else-if="b.key === 'delete'" type="danger" :disabled="readonly || !selection.length" @click="$emit('delete', selection)">{{ b.label }}</el-button>
            <el-button v-else-if="b.key === 'import'" :disabled="readonly" @click="$emit('import')">{{ b.label }}</el-button>
            <el-button v-else-if="b.key === 'export'" @click="$emit('export', buildRequest())">{{ b.label }}</el-button>
          </template>
        </div>
        <el-popover trigger="click" width="200">
          <template #reference>
            <el-button circle title="列显示控制"><el-icon><Operation /></el-icon></el-button>
          </template>
          <el-checkbox v-for="item in layout.items" :key="item.fieldCode" v-model="item.visible" :label="item.field.fieldName" style="display: block" />
        </el-popover>
      </div>

      <el-table
        :data="records"
        v-loading="loading"
        border
        stripe
        style="margin-top: 12px"
        @selection-change="(v: any[]) => (selection = v)"
        @sort-change="onSortChange"
      >
        <el-table-column type="selection" width="45" />
        <el-table-column
          v-for="item in visibleColumns"
          :key="item.fieldCode"
          :prop="item.fieldCode"
          :label="item.field.fieldName"
          :width="item.width || undefined"
          :min-width="item.width ? undefined : 120"
          :align="item.align || 'left'"
          :fixed="item.fixed || undefined"
          :sortable="item.sortable ? 'custom' : false"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <span>{{ displayValue(row, item) }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="rowButtons.length && !hideActions" label="操作" :width="rowButtons.length * 60 + 20" fixed="right">
          <template #default="{ row }">
            <template v-for="b in rowButtons" :key="b.key">
              <el-button v-if="b.key === 'detail'" size="small" type="primary" link @click="$emit('detail', row)">{{ b.label }}</el-button>
              <el-button v-else-if="b.key === 'edit'" size="small" type="primary" link :disabled="readonly" @click="$emit('edit', row)">{{ b.label }}</el-button>
              <el-button v-else-if="b.key === 'delete'" size="small" type="danger" link :disabled="readonly" @click="$emit('delete', [row])">{{ b.label }}</el-button>
            </template>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        style="margin-top: 12px; justify-content: flex-end"
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next, jumper"
        @current-change="load"
        @size-change="doQuery"
      />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import DynamicField from './DynamicField.vue'
import { dataApi } from '@/api/meta'

const props = defineProps<{
  tableCode: string
  layout: any
  readonly?: boolean
  hideActions?: boolean
  extraConditions?: any[]
}>()
defineEmits(['create', 'edit', 'detail', 'delete', 'import', 'export'])

const records = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)
const selection = ref<any[]>([])
const keyword = ref('')
const expanded = ref(false)
const queryValues = reactive<Record<string, any>>({})
const sorts = ref<any[]>([])

const queryItems = computed(() =>
  (props.layout.items || []).filter((i: any) => i.isQuery)
    .sort((a: any, b: any) => a.querySortNo - b.querySortNo))
const shownQueryItems = computed(() => expanded.value ? queryItems.value : queryItems.value.slice(0, 3))
const visibleColumns = computed(() =>
  (props.layout.items || []).filter((i: any) => i.visible).sort((a: any, b: any) => a.sortNo - b.sortNo))
const topButtons = computed(() => (props.layout.buttonConfig?.top || []).filter((b: any) => b.enabled !== false))
const rowButtons = computed(() => (props.layout.buttonConfig?.row || []).filter((b: any) => b.enabled !== false))

function parseConfig(json?: string) {
  try { return JSON.parse(json || '{}') } catch { return {} }
}

function setRange(code: string, idx: number, v: any) {
  if (!queryValues[code]) queryValues[code] = [null, null]
  queryValues[code][idx] = v
}

function displayValue(row: any, item: any): string {
  const type = item.field.fieldType
  const v = row[item.fieldCode]
  if (type === 'RELATION' || type === 'ENUM') {
    return row._display?.[item.fieldCode] ?? (v ?? '')
  }
  if (type === 'IMAGE' || type === 'FILE') {
    if (!v) return ''
    try { return JSON.parse(v).length + ' 个文件' } catch { return '1 个文件' }
  }
  return v ?? ''
}

function buildRequest(): any {
  const conditions: any[] = [...(props.extraConditions || [])]
  for (const item of queryItems.value) {
    const op = item.queryOperator || 'EQ'
    let value = queryValues[item.fieldCode]
    if (['IS_NULL', 'IS_NOT_NULL'].includes(op)) {
      conditions.push({ fieldCode: item.fieldCode, op })
      continue
    }
    if (value === null || value === undefined || value === '') continue
    if (op === 'BETWEEN') {
      if (Array.isArray(value) && (value[0] || value[1])) {
        conditions.push({ fieldCode: item.fieldCode, op, value: [value[0] ?? '', value[1] ?? ''] })
      }
      continue
    }
    if (op === 'IN') {
      const arr = String(value).split(/[,，]/).map(s => s.trim()).filter(Boolean)
      if (arr.length) conditions.push({ fieldCode: item.fieldCode, op, value: arr })
      continue
    }
    conditions.push({ fieldCode: item.fieldCode, op, value })
  }
  return {
    conditions,
    keyword: keyword.value || undefined,
    keywordFields: props.layout.keywordFields?.length ? props.layout.keywordFields : undefined,
    sorts: sorts.value.length ? sorts.value : (props.layout.defaultSort || []),
    page: page.value,
    size: size.value
  }
}

async function load() {
  loading.value = true
  try {
    const res = await dataApi.query(props.tableCode, buildRequest())
    records.value = res.records
    total.value = res.total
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
  keyword.value = ''
  sorts.value = []
  doQuery()
}

function onSortChange({ prop, order }: any) {
  sorts.value = order ? [{ fieldCode: prop, dir: order === 'ascending' ? 'ASC' : 'DESC' }] : []
  load()
}

function applyDefaultQueryValues() {
  for (const item of queryItems.value) {
    if (item.defaultQueryValue) {
      try {
        queryValues[item.fieldCode] = JSON.parse(item.defaultQueryValue)
      } catch {
        queryValues[item.fieldCode] = item.defaultQueryValue
      }
    }
  }
}

onMounted(() => {
  size.value = props.layout.pageSize || 20
  applyDefaultQueryValues()
  load()
})

defineExpose({ reload: load, buildRequest })
</script>

<style scoped>
.toolbar { display: flex; justify-content: space-between; align-items: center; }
.query-card :deep(.el-form-item) { margin-bottom: 8px; }
</style>