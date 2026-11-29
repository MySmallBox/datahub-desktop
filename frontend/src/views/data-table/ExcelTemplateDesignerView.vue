<template>
  <div v-loading="loading" class="excel-template-designer">
    <div class="template-switcher">
      <el-radio-group v-model="templateType" size="small" @change="switchType">
        <el-radio-button value="IMPORT">导入模板</el-radio-button>
        <el-radio-button value="EXPORT">导出模板</el-radio-button>
      </el-radio-group>
      <el-select v-model="currentTemplateCode" size="small" style="width: 210px" @change="loadTemplate">
        <el-option v-for="item in typeTemplates" :key="templateKey(item)"
                   :label="`${item.templateName}${item.isDefault ? '（默认）' : ''}`"
                   :value="item.templateCode" />
      </el-select>
      <el-input v-model="templateName" size="small" style="width: 220px" placeholder="模板名称" />
      <el-button size="small" @click="openCreate">新建模板</el-button>
      <el-button size="small" :disabled="currentTemplate?.isDefault" @click="setDefault">设为默认</el-button>
      <el-button size="small" type="danger" plain :disabled="currentTemplateCode === 'DEFAULT' || currentTemplate?.isDefault"
                 @click="removeTemplate">删除</el-button>
      <el-button v-if="templateType === 'IMPORT'" size="small" @click="downloadTemplate">下载模板</el-button>
    </div>

    <el-alert type="info" :closable="false" style="margin-bottom: 12px"
              title="默认模板首次保存前自动跟随当前可用字段；保存后按模板配置生成。导入模板不包含单号字段。同一编码可在导入和导出中分别使用，按钮按动作区分。" />

    <DesignerWorkspace>
      <template #left>
        <el-card class="pane">
          <template #header>
            <div class="pane-heading">
              <span>可用字段（拖回此处移除）</span>
              <el-input v-model="keyword" size="small" clearable placeholder="搜索字段" style="width: 130px" />
            </div>
          </template>
          <div class="field-palette">
            <draggable :list="availableFields" :group="{ name: templateGroup, pull: 'clone', put: true }"
                       :clone="cloneField" item-key="fieldCode" class="field-list"
                       :class="{ empty: !availableFields.length }">
              <template #item="{ element }">
                <div class="field-card" @click="addField(element)">
                  <el-icon><Plus /></el-icon>
                  <div class="field-card-main">
                    <strong>{{ element.fieldName }}</strong>
                    <small>{{ element.fieldCode }} · {{ fieldTypeLabel(element.fieldType) }}</small>
                  </div>
                </div>
              </template>
            </draggable>
            <el-empty v-if="!availableFields.length" :description="keyword ? '没有匹配字段' : '字段已全部加入'" :image-size="46" />
          </div>
        </el-card>
      </template>

      <el-card class="pane template-design-pane">
        <template #header>
          <div class="pane-heading">
            <span>模板字段（拖拽排序；点击 X 移除）</span>
            <el-tag size="small" type="info">{{ items.length }} 列</el-tag>
          </div>
        </template>
        <div class="template-canvas">
          <draggable v-model="items" :group="{ name: templateGroup }" handle=".drag-handle" item-key="fieldCode"
                     class="template-list" :class="{ empty: !items.length }"
                     @add="onAdded" @remove="onRemoved">
            <template #item="{ element, index }">
              <div class="template-card" :class="{ active: selectedField === element }" @click="selectedField = element">
                <span class="field-order">{{ index + 1 }}</span>
                <el-icon class="drag-handle"><Rank /></el-icon>
                <div class="template-card-main">
                  <strong>{{ element.header || element.field.fieldName }}</strong>
                  <small>{{ element.field.fieldName }}（{{ element.field.fieldCode }}）</small>
                </div>
                <el-tag size="small" type="info">{{ fieldTypeLabel(element.field.fieldType) }}</el-tag>
                <el-icon class="field-remove" title="移除字段" @click.stop="removeField(element)"><Close /></el-icon>
              </div>
            </template>
          </draggable>
          <el-empty v-if="!items.length" description="从左侧拖入或点击添加模板字段" :image-size="52" />
        </div>
        <div v-if="items.length" class="header-preview">
          <span class="preview-label">Excel 表头预览</span>
          <div class="preview-row">
            <span v-for="item in items" :key="item.fieldCode" class="preview-cell">{{ item.header || item.field.fieldName }}</span>
          </div>
        </div>
      </el-card>

      <template #right>
        <el-card class="pane property-pane">
          <template #header>字段属性</template>
          <el-form v-if="selectedField" label-width="80px" size="small">
            <el-form-item label="字段名称">{{ selectedField.field.fieldName }}</el-form-item>
            <el-form-item label="字段编码">{{ selectedField.field.fieldCode }}</el-form-item>
            <el-form-item label="字段类型">{{ fieldTypeLabel(selectedField.field.fieldType) }}</el-form-item>
            <el-form-item label="Excel 表头">
              <el-input v-model="selectedField.header" maxlength="100" show-word-limit placeholder="留空使用字段名称" />
            </el-form-item>
            <el-form-item label="顺序">
              <el-input-number :model-value="items.indexOf(selectedField) + 1" :min="1" :max="items.length"
                               controls-position="right" style="width: 100%" @change="moveField" />
            </el-form-item>
          </el-form>
          <el-empty v-else description="点击画布中的字段" :image-size="46" />
        </el-card>
      </template>
    </DesignerWorkspace>

    <el-dialog v-model="createVisible" title="新建模板" width="460px">
      <el-form label-width="100px">
        <el-form-item label="模板类型">{{ templateType === 'IMPORT' ? '导入' : '导出' }}</el-form-item>
        <el-form-item label="模板编码" required>
          <el-input v-model="createForm.templateCode" placeholder="小写字母开头，仅含小写字母/数字/下划线"
                    @input="createForm.templateCode = ($event.target as HTMLInputElement).value.toLowerCase().replace(/\s+/g, '')" />
        </el-form-item>
        <el-form-item label="模板名称" required><el-input v-model="createForm.templateName" /></el-form-item>
        <el-form-item label="克隆来源">
          <el-select v-model="createForm.sourceTemplateCode" style="width: 100%">
            <el-option v-for="item in typeTemplates" :key="templateKey(item)"
                       :label="`${item.templateName}${item.isDefault ? '（默认）' : ''}`"
                       :value="item.templateCode" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="createTemplate">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import draggable from 'vuedraggable'
import { excelApi, fieldTypeLabel, tableApi } from '@/api/meta'
import { getApiBase, getToken } from '@/api/http'
import DesignerWorkspace from '@/components/designer/DesignerWorkspace.vue'
import {
  createLatestRequest,
  ensureTemplateSelection,
  findTemplate,
  templateKey,
  templatesForType,
  type TemplateType
} from '@/utils/excelTemplates'

const props = defineProps<{ tableCode: string }>()
const loading = ref(false)
const saving = ref(false)
const creating = ref(false)
const allFields = ref<any[]>([])
const templates = ref<any[]>([])
const templateType = ref<TemplateType>('IMPORT')
const selections = ref<Record<TemplateType, string>>({ IMPORT: 'DEFAULT', EXPORT: 'DEFAULT' })
const currentTemplateCode = computed({
  get: () => selections.value[templateType.value],
  set: (value: string) => { selections.value[templateType.value] = value }
})
const typeTemplates = computed(() => templatesForType(templates.value, templateType.value))
const currentTemplate = computed(() => findTemplate(templates.value, templateType.value, currentTemplateCode.value))
const loadRequest = createLatestRequest()
const templateRequest = createLatestRequest()
const templateName = ref('')
const items = ref<any[]>([])
const selectedField = ref<any>(null)
const keyword = ref('')
const createVisible = ref(false)
const createForm = ref({ templateCode: '', templateName: '', sourceTemplateCode: 'DEFAULT' })
const templateGroup = computed(() => `excel-template-fields-${props.tableCode}-${templateType.value}`)
const fieldMap = computed(() => new Map(allFields.value.map(field => [field.fieldCode, field])))
const usedCodes = computed(() => new Set(items.value.map(item => item.fieldCode)))
const availableFields = computed(() => {
  const search = keyword.value.trim().toLowerCase()
  return allFields.value.filter(field => {
    if (usedCodes.value.has(field.fieldCode)) return false
    if (templateType.value === 'IMPORT' && field.fieldType === 'SERIAL') return false
    return !search || field.fieldName.toLowerCase().includes(search) || field.fieldCode.toLowerCase().includes(search)
  })
})

async function load() {
  const tableCode = props.tableCode
  const version = loadRequest.begin()
  loading.value = true
  try {
    const [detail, rows] = await Promise.all([
      tableApi.detail(tableCode),
      excelApi.listTemplates(tableCode)
    ])
    if (!loadRequest.isCurrent(version) || props.tableCode !== tableCode) return
    allFields.value = (detail.fields || []).map((entry: any) => entry.field)
      .filter((field: any) => !field.isSystem && field.status === 1)
    templates.value = rows
    ensureSelection()
    await loadTemplate()
  } finally {
    if (loadRequest.isCurrent(version)) loading.value = false
  }
}

function ensureSelection() {
  selections.value[templateType.value] = ensureTemplateSelection(
    templates.value, templateType.value, selections.value[templateType.value]
  )
}

async function loadTemplate() {
  const version = templateRequest.begin()
  const tableCode = props.tableCode
  const type = templateType.value
  const templateCode = currentTemplateCode.value
  if (!templateCode) return
  const template = await excelApi.getTemplate(tableCode, type, templateCode)
  if (!templateRequest.isCurrent(version) || props.tableCode !== tableCode
    || templateType.value !== type || currentTemplateCode.value !== templateCode) return
  templateName.value = template.templateName
  items.value = (template.fields || []).map((item: any) => ({
    fieldCode: item.fieldCode,
    header: item.header,
    field: fieldMap.value.get(item.fieldCode)
  })).filter((item: any) => item.field)
  selectedField.value = null
}

async function switchType() {
  ensureSelection()
  await loadTemplate()
}

function cloneField(field: any) {
  return { fieldCode: field.fieldCode, header: field.fieldName, field }
}

function addField(field: any) {
  if (usedCodes.value.has(field.fieldCode)) return
  const item = cloneField(field)
  items.value.push(item)
  selectedField.value = item
}

function removeField(item: any) {
  const index = items.value.indexOf(item)
  if (index >= 0) items.value.splice(index, 1)
  if (selectedField.value === item) selectedField.value = null
}

function onAdded(event: any) {
  selectedField.value = event.element
}

function onRemoved(event: any) {
  if (selectedField.value === event.element) selectedField.value = null
}

function moveField(value: number) {
  if (!selectedField.value) return
  const from = items.value.indexOf(selectedField.value)
  const to = Number(value) - 1
  if (from < 0 || to < 0 || to >= items.value.length || from === to) return
  items.value.splice(to, 0, items.value.splice(from, 1)[0])
}

async function save() {
  if (!templateName.value.trim()) {
    ElMessage.warning('请填写模板名称')
    return
  }
  if (!items.value.length) {
    ElMessage.warning('请至少选择一个模板字段')
    return
  }
  saving.value = true
  try {
    await excelApi.saveTemplate(props.tableCode, templateType.value, currentTemplateCode.value, {
      templateName: templateName.value.trim(),
      fields: items.value.map(item => ({ fieldCode: item.fieldCode, header: item.header || item.field.fieldName }))
    })
    await load()
    ElMessage.success('模板已保存')
  } finally {
    saving.value = false
  }
}

function openCreate() {
  createForm.value = { templateCode: '', templateName: '', sourceTemplateCode: currentTemplateCode.value }
  createVisible.value = true
}

async function createTemplate() {
  const code = createForm.value.templateCode.trim()
  if (!/^[a-z][a-z0-9_]{0,30}$/.test(code) || !createForm.value.templateName.trim()) {
    ElMessage.warning('请填写有效的模板编码和名称')
    return
  }
  creating.value = true
  try {
    await excelApi.createTemplate(props.tableCode, templateType.value, {
      templateCode: code,
      templateName: createForm.value.templateName.trim(),
      sourceTemplateCode: createForm.value.sourceTemplateCode
    })
    selections.value[templateType.value] = code
    createVisible.value = false
    ElMessage.success('模板已创建，并已复制来源模板配置')
    await load()
  } finally {
    creating.value = false
  }
}

async function setDefault() {
  await ElMessageBox.confirm(`确认将「${currentTemplate.value?.templateName}」设为默认${templateType.value === 'IMPORT' ? '导入' : '导出'}模板？`, '设置默认模板', { type: 'warning' })
  await excelApi.setDefaultTemplate(props.tableCode, templateType.value, currentTemplateCode.value)
  ElMessage.success('已设为默认模板')
  await load()
}

async function removeTemplate() {
  if (currentTemplateCode.value === 'DEFAULT' || currentTemplate.value?.isDefault) return
  await ElMessageBox.confirm(`确认删除模板「${currentTemplate.value?.templateName}」？`, '删除模板', { type: 'warning' })
  await excelApi.deleteTemplate(props.tableCode, templateType.value, currentTemplateCode.value)
  selections.value[templateType.value] = 'DEFAULT'
  ElMessage.success('模板已删除')
  await load()
}

function downloadTemplate() {
  const url = getApiBase() + excelApi.templateUrl(props.tableCode, currentTemplateCode.value)
  window.open(`${url}${url.includes('?') ? '&' : '?'}X-Auth-Token=${encodeURIComponent(getToken())}`, '_blank')
}

defineExpose({ save, saving })
onMounted(load)
onUnmounted(() => {
  loadRequest.invalidate()
  templateRequest.invalidate()
})
watch(() => props.tableCode, load)
</script>

<style scoped>
.excel-template-designer { min-width: 0; }
.template-switcher { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-bottom: 12px; }
.template-switcher .el-button { margin-left: 0; }
.pane { min-height: 460px; }
.template-design-pane { min-height: 420px; }
.pane-heading { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.field-palette { min-height: 180px; max-height: 540px; overflow-y: auto; }
.field-list { min-height: 160px; }
.field-list.empty { border: 1px dashed #dcdfe6; border-radius: 6px; }
.field-card { display: flex; align-items: center; gap: 8px; margin-bottom: 7px; padding: 9px; border: 1px dashed #dcdfe6; border-radius: 5px; background: #fff; cursor: grab; }
.field-card:active { cursor: grabbing; }
.field-card:hover { border-color: #409eff; color: #409eff; }
.field-card-main { display: flex; flex: 1; min-width: 0; flex-direction: column; }
.field-card-main small { color: #909399; font-size: 11px; }
.template-canvas { min-height: 200px; }
.template-list { min-height: 180px; max-height: 400px; overflow-y: auto; }
.template-list.empty { border: 1px dashed #dcdfe6; border-radius: 6px; background: #fafafa; }
.template-card { display: flex; align-items: center; gap: 6px; margin-bottom: 6px; padding: 7px; border: 1px solid #ebeef5; border-radius: 5px; background: #fff; cursor: pointer; font-size: 12px; }
.template-card.active { border-color: #409eff; box-shadow: 0 0 0 1px #409eff inset; }
.field-order { width: 16px; flex: none; color: #909399; font-size: 11px; text-align: center; }
.drag-handle { width: 16px; flex: none; color: #909399; cursor: move; }
.template-card-main { display: flex; flex: 1; min-width: 90px; flex-direction: column; }
.template-card-main small { color: #909399; font-size: 10px; }
.field-remove { flex: none; padding: 2px; border-radius: 50%; color: #f56c6c; cursor: pointer; }
.header-preview { margin-top: 12px; padding-top: 10px; border-top: 1px solid var(--el-border-color-lighter); }
.preview-label { display: block; margin-bottom: 6px; color: #606266; font-size: 11px; font-weight: 600; }
.preview-row { display: flex; overflow: hidden; border-top: 1px solid #dcdfe6; border-left: 1px solid #dcdfe6; }
.preview-cell { flex: 1; min-width: 80px; padding: 6px; overflow: hidden; border-right: 1px solid #dcdfe6; border-bottom: 1px solid #dcdfe6; background: #f5f7fa; font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.property-pane { min-height: 300px; }
</style>
