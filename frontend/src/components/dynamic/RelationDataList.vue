<template>
  <div class="relation-data-list" :class="{ 'fill-height': fillHeight }">
    <DynamicTable
      :key="reloadKey"
      :table-code="targetCode"
      :layout="section.listLayout"
      :readonly="preview"
      :create-disabled="createContext?.canCreate === false"
      :create-disabled-reason="createContext?.reason"
      :preview="preview"
      :preview-records="previewRecords"
      :query-loader="preview ? undefined : queryRelation"
      :fill-height="fillHeight"
      @create="openCreate()"
      @edit="openEdit($event)"
      @detail="openDetail"
      @delete="onDelete"
      @custom="onCustom"
      @export="onExport"
      @import="onImport"
    />

    <el-dialog v-model="formVisible" :title="dialogTitle" :width="activeForm?.columns >= 3 ? '960px' : '760px'" destroy-on-close>
      <DynamicForm
        v-if="activeForm"
        ref="formRef"
        :table-code="targetCode"
        :layout="activeForm"
        :scene="editingId ? 'edit' : 'create'"
        :initial="editingId ? editingRecord : createContext?.initial"
        :initial-display="editingId ? editingDisplay : createContext?.initialDisplay"
        :locked-fields="editingId ? [] : createContext?.lockedFields"
      />
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveRecord">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="batchVisible" :title="dialogTitle" width="960px" destroy-on-close>
      <BatchForm
        v-if="activeForm"
        :table-code="targetCode"
        :layout="activeForm"
        :initial="createContext?.initial"
        :initial-display="createContext?.initialDisplay"
        :locked-fields="createContext?.lockedFields"
        :create-row="createRow"
        @cancel="batchVisible = false"
        @saved="afterSaved"
      />
    </el-dialog>

    <el-drawer v-model="detailVisible" :title="`数据详情：${detailName}`" size="1040px" destroy-on-close>
      <DataDetailContent
        v-if="detailRecord"
        :fields="detailFields"
        :table-code="targetCode"
        :layout="detailLayout"
        :record="detailRecord"
        :sections="detailRelations"
      />
    </el-drawer>

    <input ref="importInput" type="file" accept=".xlsx,.xls" hidden @change="onFilePicked" />
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import DynamicTable from './DynamicTable.vue'
import DynamicForm from './DynamicForm.vue'
import BatchForm from './BatchForm.vue'
import DataDetailContent from './DataDetailContent.vue'
import { dataApi, layoutApi, tableApi, excelApi, downloadBlob } from '@/api/meta'

const props = defineProps<{
  section: any
  currentTableCode: string
  currentRecordId: string
  preview?: boolean
  previewRow?: any
  fillHeight?: boolean
}>()

const targetCode = computed(() => props.section.relatedTableCode || props.section.childTableCode)
const relationId = computed(() => props.section.id)
const reloadKey = ref(0)
const createContext = ref<any>(null)
const formVisible = ref(false)
const batchVisible = ref(false)
const saving = ref(false)
const activeForm = ref<any>(null)
const editingId = ref<string | null>(null)
const editingRecord = ref<any>(null)
const editingDisplay = ref<any>(null)
const dialogTitle = ref('新增数据')
const formRef = ref()
const detailVisible = ref(false)
const detailRecord = ref<any>(null)
const detailFields = ref<any[]>([])
const detailLayout = ref<any>(null)
const detailRelations = ref<any[]>([])
const detailName = ref('')
const importInput = ref<HTMLInputElement>()
const importTemplateCode = ref<string | undefined>()

const previewRecords = computed(() => {
  if (!props.preview) return []
  const row: Record<string, any> = { ...(props.previewRow || {}), id: props.previewRow?.id || 'preview' }
  for (const item of props.section.listLayout?.items || []) {
    if (!item.visible || row[item.fieldCode] !== undefined) continue
    row[item.fieldCode] = sampleValue(item.field)
  }
  return [{ ...row, _display: { ...row } }]
})

function sampleValue(field: any) {
  if (field.fieldType === 'NUMBER') return 128
  if (field.fieldType === 'DATE') return '2026-11-27'
  if (field.fieldType === 'DATETIME') return '2026-11-27 10:30:00'
  if (field.fieldType === 'TIME') return '09:00:00'
  if (field.fieldType === 'IMAGE' || field.fieldType === 'FILE') return ''
  if (field.fieldType === 'TEXTAREA') return '示例文本'
  return '示例内容'
}

async function loadCreateContext() {
  if (props.preview) return
  createContext.value = await dataApi.relationCreateContext(
    props.currentTableCode, props.currentRecordId, relationId.value)
}

async function openCreate(button?: any) {
  if (props.preview) return
  const [context, layout] = await Promise.all([
    dataApi.relationCreateContext(props.currentTableCode, props.currentRecordId, relationId.value),
    layoutApi.getForm(targetCode.value, button?.formCode || 'DEFAULT')
  ])
  createContext.value = context
  if (!context.canCreate) {
    ElMessage.warning(context.reason || '当前关联上下文不允许新增')
    return
  }
  activeForm.value = layout
  editingId.value = null
  editingRecord.value = null
  editingDisplay.value = null
  dialogTitle.value = button?.label || '新增数据'
  if (layout.createMode === 'BATCH') batchVisible.value = true
  else formVisible.value = true
}

async function openEdit(row: any, button?: any) {
  if (props.preview) return
  const layout = await layoutApi.getForm(targetCode.value, button?.formCode || 'DEFAULT')
  activeForm.value = layout
  editingId.value = row.id
  editingRecord.value = row
  editingDisplay.value = row._display || null
  dialogTitle.value = button?.label || '修改数据'
  formVisible.value = true
}

function onCustom(payload: { button: any; row?: any; query?: any }) {
  const button = payload.button
  switch (button.action) {
    case 'CREATE':
      openCreate(button)
      break
    case 'EDIT':
      openEdit(payload.row, button)
      break
    case 'DETAIL':
      openDetail(payload.row, button)
      break
    case 'IMPORT':
      onImport(button.templateCode)
      break
    case 'EXPORT':
      onExport(payload.query, button.templateCode)
      break
  }
}

async function saveRecord() {
  const ok = await formRef.value?.validate()
  if (!ok) return
  const values = formRef.value.getValues()
  saving.value = true
  try {
    if (editingId.value) {
      await dataApi.update(targetCode.value, editingId.value, values)
      ElMessage.success('修改成功')
    } else {
      await dataApi.createRelationRecord(
        props.currentTableCode, props.currentRecordId, relationId.value, values)
      ElMessage.success('新增成功')
    }
    formVisible.value = false
    afterSaved()
  } finally {
    saving.value = false
  }
}

function createRow(values: Record<string, any>) {
  return dataApi.createRelationRecord(
    props.currentTableCode, props.currentRecordId, relationId.value, values)
}

function afterSaved() {
  batchVisible.value = false
  reloadKey.value++
  loadCreateContext()
}

async function onDelete(rows: any[]) {
  await ElMessageBox.confirm(`确认删除选中的 ${rows.length} 条数据？`, '删除确认', { type: 'warning' })
  const result = await dataApi.batchRemove(targetCode.value, rows.map(row => row.id))
  if (result.failures?.length) {
    ElMessage.warning(`成功 ${result.success} 条，失败 ${result.failures.length} 条：${result.failures[0].message}`)
  } else {
    ElMessage.success(`已删除 ${result.success} 条`)
  }
  afterSaved()
}

async function openDetail(row: any, button?: any) {
  if (props.preview) return
  const detailCode = button?.detailCode || 'DEFAULT'
  const [detail, record, layout, relations] = await Promise.all([
    tableApi.detail(targetCode.value),
    dataApi.get(targetCode.value, row.id),
    layoutApi.getDetail(targetCode.value, detailCode),
    dataApi.relations(targetCode.value, row.id, detailCode)
  ])
  detailName.value = detail.table.tableName
  detailFields.value = (detail.fields || [])
    .map((entry: any) => entry.field)
    .filter((field: any) => !field.isSystem && field.status === 1)
  detailRecord.value = record
  detailLayout.value = layout
  detailRelations.value = relations.sections || []
  detailVisible.value = true
}

function queryRelation(request: any) {
  return dataApi.queryRelation(props.currentTableCode, props.currentRecordId, relationId.value, request)
}

async function onExport(request: any, templateCode?: string) {
  const query = {
    ...request,
    conditions: [props.section.listFilter, ...(request.conditions || [])].filter(Boolean)
  }
  const blob = await excelApi.exportData(targetCode.value, { scope: 'current', query, templateCode })
  downloadBlob(blob, `${props.section.title || detailName.value || targetCode.value}.xlsx`)
  ElMessage.success('导出成功')
}

function onImport(templateCode?: string) {
  importTemplateCode.value = templateCode
  importInput.value?.click()
}

async function onFilePicked(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  const context = await dataApi.relationCreateContext(
    props.currentTableCode, props.currentRecordId, relationId.value)
  if (!context.lockedFields?.length) {
    ElMessage.warning('该关联方向不支持从当前记录直接导入')
    return
  }
  const result = await dataApi.importRelationRecord(
    props.currentTableCode, props.currentRecordId, relationId.value, file, 'ALL', importTemplateCode.value)
  if (result.success > 0) ElMessage.success(`成功导入 ${result.success} 条`)
  if (result.failed > 0) ElMessage.warning(`失败 ${result.failed} 条`)
  afterSaved()
}

onMounted(loadCreateContext)
</script>

<style scoped>
.relation-data-list { min-width: 0; }
.relation-data-list.fill-height { display: flex; flex-direction: column; height: 100%; min-height: 0; }
</style>
