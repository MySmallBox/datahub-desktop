<template>
  <div v-loading="loading" class="data-list-page">
    <el-alert v-if="table && table.status !== 1" type="warning" :closable="false"
              title="该数据表已禁用，仅可查看数据" style="margin-bottom: 12px" />
    <DynamicTable
      v-if="listLayout"
      ref="tableRef"
      :table-code="code"
      :layout="listLayout"
      :readonly="table?.status !== 1"
      fill-height
      @create="openForm()"
      @edit="openForm($event)"
      @detail="openDetail"
      @delete="onDelete"
      @import="onImport()"
      @export="onExport()"
      @custom="onCustom"
    >
      <template #filters>
        <div class="saved-filters">
          <el-button size="small" @click="filterDialogVisible = true">保存当前筛选</el-button>
          <el-select
            v-model="activeFilterId"
            clearable
            placeholder="应用已保存筛选"
            style="width: 220px"
            @change="applySavedFilter"
          >
            <el-option v-for="item in savedFilters" :key="item.id" :label="item.name" :value="item.id"
                       @click.capture="reapplySavedFilter(item.id)" />
          </el-select>
          <el-button size="small" type="danger" plain :disabled="!activeFilterId" @click="deleteSavedFilter">删除</el-button>
        </div>
      </template>
    </DynamicTable>

    <el-dialog v-model="filterDialogVisible" title="保存当前筛选" width="420px">
      <el-form label-width="80px">
        <el-form-item label="方案名称" required>
          <el-input v-model="filterName" maxlength="50" placeholder="例如：本月未完成合同" @keyup.enter="saveCurrentFilter" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="filterDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingFilter" @click="saveCurrentFilter">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="formVisible" :title="dialogTitle" :width="activeForm?.columns >= 3 ? '960px' : '760px'" destroy-on-close>
      <DynamicForm
        v-if="activeForm"
        ref="formRef"
        :table-code="code"
        :layout="activeForm"
        :scene="editingId ? 'edit' : 'create'"
        :initial="editingRecord"
        :initial-display="editingDisplay"
      />
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveRecord">保存</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="detailVisible" :title="'数据详情：' + (table?.tableName || '')" size="1040px" destroy-on-close>
      <DataDetailContent
        v-if="detailRecord"
        :fields="fields"
        :table-code="code"
        :layout="detailLayout"
        :record="detailRecord"
        :sections="detailRelations"
        :file-names="detailFileNames"
      />
    </el-drawer>
    <el-dialog v-model="batchVisible" title="批量新增" width="960px">
      <BatchForm
        v-if="activeForm"
        :table-code="code"
        :layout="activeForm"
        @cancel="batchVisible = false"
        @saved="onBatchSaved"
      />
    </el-dialog>

    <el-dialog v-model="exportVisible" title="导出数据" width="520px">
      <el-form label-width="90px">
        <el-form-item label="导出范围">
          <el-radio-group v-model="exportScope">
            <el-radio value="current">当前查询结果</el-radio>
            <el-radio value="all">全部数据</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="导出模板">
          <el-select v-model="exportTemplateCode" :disabled="exportTemplateLocked" style="width: 100%" placeholder="选择导出模板">
            <el-option v-for="item in exportTemplates" :key="item.templateCode"
                       :label="`${item.templateName}${item.isDefault ? '（默认）' : ''}`"
                       :value="item.templateCode" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="exportVisible = false">取消</el-button>
        <el-button type="primary" :loading="exporting" @click="doExport">导出 Excel</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="importVisible" title="导入数据" width="640px">
      <el-form label-width="90px">
        <el-form-item label="导入模板">
          <el-select v-model="importTemplateCode" :disabled="importTemplateLocked" style="width: 100%" placeholder="选择导入模板">
            <el-option v-for="item in importTemplates" :key="item.templateCode"
                       :label="`${item.templateName}${item.isDefault ? '（默认）' : ''}`"
                       :value="item.templateCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="下载模板">
          <el-link type="primary" :href="templateUrl" target="_blank">下载当前导入模板</el-link>
        </el-form-item>
        <el-form-item label="Excel 文件">
          <input type="file" accept=".xlsx,.xls" @change="onFilePicked" />
        </el-form-item>
        <el-form-item label="导入策略">
          <el-radio-group v-model="importStrategy">
            <el-radio value="ALL">全部成功才提交（默认）</el-radio>
            <el-radio value="PARTIAL">允许部分成功（500条一批）</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template v-if="importResult">
        <el-divider />
        <el-descriptions :column="3" border>
          <el-descriptions-item label="总记录数">{{ importResult.total }}</el-descriptions-item>
          <el-descriptions-item label="成功">
            <span style="color: #67c23a">{{ importResult.success }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="失败">
            <span style="color: #f56c6c">{{ importResult.failed }}</span>
          </el-descriptions-item>
        </el-descriptions>
        <el-table v-if="importResult.errors?.length" :data="importResult.errors" border size="small" max-height="240" style="margin-top: 10px">
          <el-table-column prop="row" label="行号" width="80" />
          <el-table-column prop="message" label="失败原因" />
        </el-table>
        <el-button v-if="importResult.failedRows?.length" size="small" style="margin-top: 10px" @click="downloadErrors">
          下载错误数据
        </el-button>
      </template>
      <template #footer>
        <el-button @click="importVisible = false">关闭</el-button>
        <el-button type="primary" :loading="importing" :disabled="!importFile" @click="doImport">开始导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import DynamicTable from '@/components/dynamic/DynamicTable.vue'
import DynamicForm from '@/components/dynamic/DynamicForm.vue'
import BatchForm from '@/components/dynamic/BatchForm.vue'
import DataDetailContent from '@/components/dynamic/DataDetailContent.vue'
import { tableApi, layoutApi, dataApi, fileApi, excelApi, downloadBlob } from '@/api/meta'
import { getApiBase, getToken } from '@/api/http'

const route = useRoute()
const code = computed(() => route.params.code as string)
const loading = ref(false)
const saving = ref(false)
const table = ref<any>(null)
const fields = ref<any[]>([])
const listLayout = ref<any>(null)
const activeForm = ref<any>(null)
const importTemplates = ref<any[]>([])
const exportTemplates = ref<any[]>([])
const dialogTitle = ref('新增数据')
const detailLayout = ref<any>(null)
const tableRef = ref()
const formRef = ref()

const formVisible = ref(false)
const batchVisible = ref(false)
const editingId = ref<string | null>(null)
const editingRecord = ref<any>(null)
const editingDisplay = ref<any>(null)
const detailVisible = ref(false)
const detailRecord = ref<any>(null)
const detailRelations = ref<any[]>([])
const detailFileNames = ref<Record<string, string>>({})
const savedFilters = ref<any[]>([])
const activeFilterId = ref<string>('')
const filterDialogVisible = ref(false)
const filterName = ref('')
const savingFilter = ref(false)

async function load() {
  loading.value = true
  try {
    const [detail, list, templates, filters] = await Promise.all([
      tableApi.detail(code.value),
      layoutApi.getList(code.value),
      excelApi.listTemplates(code.value),
      dataApi.filters(code.value)
    ])
    table.value = detail.table
    fields.value = (detail.fields || []).map((f: any) => f.field)
    listLayout.value = list
    savedFilters.value = filters
    activeFilterId.value = ''
    importTemplates.value = templates.filter((item: any) => item.templateType === 'IMPORT')
    exportTemplates.value = templates.filter((item: any) => item.templateType === 'EXPORT')
    importTemplateCode.value = importTemplates.value.find((item: any) => item.isDefault)?.templateCode || 'DEFAULT'
    exportTemplateCode.value = exportTemplates.value.find((item: any) => item.isDefault)?.templateCode || 'DEFAULT'
  } finally {
    loading.value = false
  }
}

function fileIds(v: any): string[] {
  if (!v) return []
  try {
    const parsed = JSON.parse(String(v))
    return Array.isArray(parsed) ? parsed.filter(Boolean).map(String) : []
  } catch {
    return []
  }
}

function collectDetailFileIds(nodes: any[], record: any, fieldTypes: Map<string, string>, ids: Set<string>) {
  for (const node of nodes || []) {
    if (node.type === 'BASIC_DATA') {
      for (const item of node.items || []) {
        if (item.kind === 'FIELD' && ['IMAGE', 'FILE'].includes(fieldTypes.get(item.fieldCode) || '')) {
          fileIds(record[item.fieldCode]).forEach(id => ids.add(id))
        }
      }
    }
    if (node.type === 'CONTAINER') collectDetailFileIds(node.children || [], record, fieldTypes, ids)
    if (node.type === 'TABS') {
      for (const tab of node.tabs || []) collectDetailFileIds(tab.nodes || [], record, fieldTypes, ids)
    }
  }
}

async function openForm(row?: any, formCode = 'DEFAULT', title?: string) {
  const layout = await layoutApi.getForm(code.value, formCode)
  if (!row && layout.createMode === 'BATCH') {
    activeForm.value = layout
    batchVisible.value = true
    return
  }
  activeForm.value = layout
  editingId.value = row?.id || null
  editingRecord.value = row ? { ...row } : null
  editingDisplay.value = row?._display || null
  dialogTitle.value = title || (row ? '修改数据' : '新增数据')
  formVisible.value = true
}

function onCustom(payload: { button: any; row?: any }) {
  const b = payload.button
  switch (b.action) {
    case 'CREATE':
      openForm(undefined, b.formCode || 'DEFAULT', b.label)
      break
    case 'EDIT':
      openForm(payload.row, b.formCode || 'DEFAULT', b.label)
      break
    case 'DETAIL':
      openDetail(payload.row, b.detailCode || 'DEFAULT')
      break
    case 'IMPORT':
      onImport(b.templateCode)
      break
    case 'EXPORT':
      onExport(b.templateCode)
      break
  }
}

function onBatchSaved() {
  batchVisible.value = false
  tableRef.value?.reload()
}

async function saveRecord() {
  const ok = await formRef.value?.validate()
  if (!ok) return
  const values = formRef.value.getValues()
  saving.value = true
  try {
    if (editingId.value) {
      await dataApi.update(code.value, editingId.value, values)
      ElMessage.success('修改成功')
    } else {
      await dataApi.create(code.value, values)
      ElMessage.success('新增成功')
    }
    formVisible.value = false
    tableRef.value?.reload()
  } finally {
    saving.value = false
  }
}

async function openDetail(row: any, detailCode = 'DEFAULT') {
  const [record, latestLayout] = await Promise.all([
    dataApi.get(code.value, row.id),
    layoutApi.getDetail(code.value, detailCode)
  ])
  detailLayout.value = latestLayout
  const relationDetail = await dataApi.relations(code.value, row.id, latestLayout?.detailCode || detailCode)
  detailRecord.value = record
  detailRelations.value = relationDetail.sections || []
  detailFileNames.value = {}
  const ids = new Set<string>()
  const fieldTypes = new Map(fields.value.map(field => [field.fieldCode, field.fieldType]))
  collectDetailFileIds(detailLayout.value?.structure || [], detailRecord.value, fieldTypes, ids)
  for (const section of detailRelations.value) {
    for (const item of section.displayItems || []) {
      if (['IMAGE', 'FILE'].includes(item.fieldType)) fileIds(item.value).forEach(id => ids.add(id))
    }
    for (const relationRow of section.rows || []) {
      for (const column of section.columns || []) {
        if (['IMAGE', 'FILE'].includes(column.fieldType)) {
          fileIds(relationRow.values?.[column.key]).forEach(id => ids.add(id))
        }
      }
    }
  }
  await Promise.all([...ids].map(async id => {
    try {
      const info = await fileApi.info(id)
      detailFileNames.value[id] = info.fileName
    } catch { /* 文件缺失时回退显示 ID */ }
  }))
  detailVisible.value = true
}

async function onDelete(rows: any[]) {
  await ElMessageBox.confirm(`确认删除选中的 ${rows.length} 条数据？（逻辑删除，可在回收站恢复）`, '删除确认', { type: 'warning' })
  const res = await dataApi.batchRemove(code.value, rows.map(r => r.id))
  if (res.failures?.length) {
    ElMessage.warning(`成功 ${res.success} 条，失败 ${res.failures.length} 条：${res.failures[0].message}`)
  } else {
    ElMessage.success(`已删除 ${res.success} 条`)
  }
  tableRef.value?.reload()
}

function onImport(templateCode?: string) {
  importResult.value = null
  importFile.value = null
  importTemplateLocked.value = Boolean(templateCode)
  importTemplateCode.value = templateCode || importTemplates.value.find((item: any) => item.isDefault)?.templateCode || 'DEFAULT'
  importVisible.value = true
}

function onExport(templateCode?: string) {
  exportTemplateLocked.value = Boolean(templateCode)
  exportTemplateCode.value = templateCode || exportTemplates.value.find((item: any) => item.isDefault)?.templateCode || 'DEFAULT'
  exportVisible.value = true
}

const exportVisible = ref(false)
const exporting = ref(false)
const exportScope = ref('current')
const exportTemplateCode = ref('DEFAULT')
const exportTemplateLocked = ref(false)
const importVisible = ref(false)
const importing = ref(false)
const importFile = ref<File | null>(null)
const importStrategy = ref('ALL')
const importTemplateCode = ref('DEFAULT')
const importTemplateLocked = ref(false)
const importResult = ref<any>(null)
const templateUrl = computed(() => {
  const url = getApiBase() + excelApi.templateUrl(code.value, importTemplateCode.value)
  return url + (url.includes('?') ? '&' : '?') + 'X-Auth-Token=' + encodeURIComponent(getToken())
})

function onFilePicked(e: Event) {
  const input = e.target as HTMLInputElement
  importFile.value = input.files?.[0] || null
}

async function doExport() {
  exporting.value = true
  try {
    const blob = await excelApi.exportData(code.value, {
      scope: exportScope.value,
      templateCode: exportTemplateCode.value,
      query: exportScope.value === 'current' ? tableRef.value?.buildRequest() : undefined
    })
    downloadBlob(blob, `${table.value?.tableName || code.value}.xlsx`)
    ElMessage.success('导出成功')
    exportVisible.value = false
  } finally {
    exporting.value = false
  }
}

async function doImport() {
  if (!importFile.value) return
  importing.value = true
  try {
    importResult.value = await excelApi.importData(
      code.value, importFile.value, importStrategy.value, importTemplateCode.value)
    if (importResult.value.success > 0) {
      ElMessage.success(`成功导入 ${importResult.value.success} 条`)
      tableRef.value?.reload()
    }
  } finally {
    importing.value = false
  }
}

async function downloadErrors() {
  const r = importResult.value
  const headers = ['行号', ...(r.headers || []), '失败原因']
  const rows = (r.failedRows || []).map((fr: any) => [
    fr.row,
    ...(r.headers || []).map((h: string) => fr.cells?.[h] ?? ''),
    fr.message
  ])
  const blob = await excelApi.errorFile({ headers, rows })
  downloadBlob(blob, '导入错误数据.xlsx')
}

async function saveCurrentFilter() {
  if (!filterName.value.trim()) {
    ElMessage.warning('请填写方案名称')
    return
  }
  const request = tableRef.value?.buildRequest()
  if (!request) return
  const query = {
    conditions: request.conditions || [],
    keyword: request.keyword,
    sorts: request.sorts || []
  }
  savingFilter.value = true
  try {
    await dataApi.saveFilter(code.value, filterName.value.trim(), query)
    savedFilters.value = await dataApi.filters(code.value)
    activeFilterId.value = savedFilters.value.find((item: any) => item.name === filterName.value.trim())?.id || ''
    filterDialogVisible.value = false
    filterName.value = ''
    ElMessage.success('筛选方案已保存')
  } finally {
    savingFilter.value = false
  }
}

function applySavedFilter(id: string) {
  const filter = id ? savedFilters.value.find((item: any) => item.id === id) : null
  tableRef.value?.applyRequest(filter?.query || {})
}

function reapplySavedFilter(id: string) {
  if (activeFilterId.value === id) applySavedFilter(id)
}

async function deleteSavedFilter() {
  if (!activeFilterId.value) return
  await ElMessageBox.confirm('确认删除当前筛选方案？', '删除筛选', { type: 'warning' })
  await dataApi.deleteFilter(code.value, activeFilterId.value)
  savedFilters.value = await dataApi.filters(code.value)
  activeFilterId.value = ''
  tableRef.value?.applyRequest({})
  ElMessage.success('筛选方案已删除')
}

watch(code, () => {
  listLayout.value = null
  load()
})
onMounted(load)
</script>

<style scoped>
.data-list-page { display: flex; flex-direction: column; height: 100%; min-height: 0; }
.saved-filters { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; padding: 10px 0 12px; border-top: 1px solid var(--el-border-color-lighter); }
.saved-filters :deep(.el-button) { margin-left: 0; }
.data-list-page > :deep(.dynamic-table) { flex: 1; min-height: 0; }
:deep(.el-drawer__header) { padding: 14px 18px; margin-bottom: 0; }
:deep(.el-drawer__body) { box-sizing: border-box; flex: 1; min-height: 0; padding: 14px 18px; overflow: hidden; }
</style>
