<template>
  <div v-loading="loading">
    <el-page-header @back="$router.push('/admin/tables')">
      <template #content>
        <span>{{ table?.tableName }}（{{ table?.tableCode }}）</span>
        <el-tag style="margin-left: 12px" :type="table?.status === 1 ? 'success' : 'info'">
          {{ table?.status === 1 ? '启用' : '禁用' }}
        </el-tag>
      </template>
    </el-page-header>

    <div class="detail-tabbar">
      <div class="detail-tab-list" role="tablist" aria-label="表结构配置">
        <button v-for="item in tabs" :key="item.value" type="button" role="tab"
                class="detail-tab" :class="{ active: tab === item.value }"
                :aria-selected="tab === item.value" @click="selectTab(item.value)">
          {{ item.label }}
        </button>
      </div>
      <div class="detail-tab-actions">
        <template v-if="tab === 'fields'">
          <el-button type="primary" size="small" @click="openField()">
            <el-icon><Plus /></el-icon>&nbsp;新增字段
          </el-button>
        </template>
        <template v-else-if="tab === 'relations'">
          <el-button size="small" type="primary" plain @click="relationPanelRef?.openCreate()">新增关联</el-button>
        </template>
        <template v-else-if="tab === 'form'">
          <el-button size="small" @click="formDesignerRef?.preview()">预览</el-button>
          <el-button size="small" type="primary" :loading="formDesignerRef?.saving"
                     @click="formDesignerRef?.save()">保存布局</el-button>
        </template>
        <template v-else-if="tab === 'list'">
          <el-button size="small" type="primary" :loading="listDesignerRef?.saving"
                     @click="listDesignerRef?.save()">保存布局</el-button>
        </template>
        <template v-else-if="tab === 'detail'">
          <el-button size="small" @click="detailDesignerRef?.preview()">预览</el-button>
          <el-button size="small" type="primary" :loading="detailDesignerRef?.saving"
                     @click="detailDesignerRef?.save()">保存详情布局</el-button>
        </template>
        <template v-else-if="tab === 'buttons'">
          <el-button size="small" type="primary" plain @click="buttonPanelRef?.openCustom()">新建自定义按钮</el-button>
          <el-button size="small" type="primary" :loading="buttonPanelRef?.saving"
                     @click="buttonPanelRef?.saveButtons()">保存按钮配置</el-button>
        </template>
        <template v-else-if="tab === 'indexes'">
          <el-button type="primary" size="small" @click="openIndex">
            <el-icon><Plus /></el-icon>&nbsp;新增索引
          </el-button>
        </template>
      </div>
    </div>

    <section v-if="mountedTabs.includes('fields')" v-show="tab === 'fields'" class="detail-tab-content">
      <el-card>
        <template #header>
          <span>物理表：{{ table?.physicalName }} · 数据 {{ detail?.dataRows ?? 0 }} 条</span>
        </template>
        <el-table :data="fields" border stripe>
          <el-table-column prop="fieldName" label="字段名称" width="140" />
          <el-table-column prop="fieldCode" label="字段编码" width="150" />
          <el-table-column label="类型" width="110">
            <template #default="{ row }">{{ fieldTypeLabel(row.fieldType) }}</template>
          </el-table-column>
          <el-table-column label="必填" width="70">
            <template #default="{ row }">{{ row.isRequired ? '是' : '否' }}</template>
          </el-table-column>
          <el-table-column label="唯一" width="70">
            <template #default="{ row }">{{ row.isUnique ? '是' : '否' }}</template>
          </el-table-column>
          <el-table-column label="系统字段" width="90">
            <template #default="{ row }">
              <el-tag v-if="row.isSystem" size="small" type="info">系统</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="description" label="描述" min-width="140" show-overflow-tooltip />
          <el-table-column label="操作" width="160" fixed="right">
            <template #default="{ row }">
              <template v-if="row.tableRelationManaged">
                <el-button size="small" type="primary" link @click="tab = 'relations'">关联管理</el-button>
              </template>
              <template v-else-if="!row.isSystem">
                <el-button size="small" type="primary" link @click="openField(row)">编辑</el-button>
                <el-button size="small" type="danger" link @click="removeField(row)">删除</el-button>
              </template>
              <span v-else style="color: #909399; font-size: 12px">不可修改</span>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </section>

    <section v-if="mountedTabs.includes('relations')" v-show="tab === 'relations'" class="detail-tab-content">
      <TableRelationConfigView ref="relationPanelRef" :table-code="code" />
    </section>
    <section v-if="mountedTabs.includes('form')" v-show="tab === 'form'" class="detail-tab-content">
      <FormDesignerView ref="formDesignerRef" embedded hide-actions />
    </section>
    <section v-if="mountedTabs.includes('list')" v-show="tab === 'list'" class="detail-tab-content list-tab-content">
      <ListDesignerView ref="listDesignerRef" embedded />
    </section>
    <section v-if="mountedTabs.includes('detail')" v-show="tab === 'detail'" class="detail-tab-content">
      <DetailDesignerView ref="detailDesignerRef" :table-code="code" embedded hide-actions />
    </section>
    <section v-if="mountedTabs.includes('buttons')" v-show="tab === 'buttons'" class="detail-tab-content">
      <ButtonConfigPanel ref="buttonPanelRef" :table-code="code" hide-save hide-custom />
    </section>
    <section v-if="mountedTabs.includes('indexes')" v-show="tab === 'indexes'" class="detail-tab-content">
      <el-card>
        <template #header>
          <span>自定义索引（字段唯一性索引由字段配置自动管理）</span>
        </template>
        <el-table :data="indexes" border stripe>
          <el-table-column prop="indexName" label="索引名" width="240" />
          <el-table-column label="字段" min-width="200">
            <template #default="{ row }">{{ parseCodes(row.fieldCodes).join(', ') }}</template>
          </el-table-column>
          <el-table-column label="类型" width="100">
            <template #default="{ row }">{{ row.isUnique ? '唯一索引' : '普通索引' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="100">
            <template #default="{ row }">
              <el-button size="small" type="danger" link @click="removeIndex(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </section>
    <section v-if="mountedTabs.includes('files')" v-show="tab === 'files'" class="detail-tab-content">
      <el-table :data="tableFiles" border stripe size="small">
        <el-table-column prop="fileName" label="原始名称" min-width="220" show-overflow-tooltip />
        <el-table-column prop="extension" label="类型" width="80" />
        <el-table-column label="大小" width="100">
          <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
        </el-table-column>
        <el-table-column prop="uploadTime" label="上传时间" width="170" />
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button size="small" type="primary" link @click="openFile(row, 'preview')">预览</el-button>
            <el-button size="small" link @click="openFile(row, 'download')">下载</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!tableFiles.length" description="该表暂无上传文件" :image-size="50" />
    </section>

    <el-dialog v-model="fieldVisible" :title="editingField ? '编辑字段' : '新增字段'" width="680px">
      <el-form :model="fieldForm" label-width="100px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="字段名称" required>
              <el-input v-model="fieldForm.fieldName" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="字段编码" required>
              <el-input v-model="fieldForm.fieldCode" :disabled="!!editingField" placeholder="小写字母/数字/下划线（自动转小写去空格）"
                        @input="(v: string) => (fieldForm.fieldCode = v.toLowerCase())" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="字段类型" required>
              <el-select v-model="fieldForm.fieldType" style="width: 100%">
                <el-option v-for="t in FIELD_TYPES" :key="t.value" :label="t.label" :value="t.value" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="排序号">
              <el-input-number v-model="fieldForm.sortNo" :min="0" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="描述">
          <el-input v-model="fieldForm.description" />
        </el-form-item>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="必填">
              <el-switch v-model="fieldForm.required" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="唯一">
              <el-switch v-model="fieldForm.unique" :disabled="fieldForm.fieldType === 'SERIAL'" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="默认值">
              <el-select v-if="['DATE', 'DATETIME', 'TIME'].includes(fieldForm.fieldType)"
                         v-model="fieldForm.defaultValue" style="width: 100%">
                <el-option label="无" value="" />
                <el-option v-if="fieldForm.fieldType === 'DATE'" label="当前日期" value="TODAY" />
                <el-option v-if="fieldForm.fieldType === 'DATETIME'" label="当前日期时间" value="NOW" />
                <el-option v-if="fieldForm.fieldType === 'TIME'" label="当前时间" value="NOW" />
              </el-select>
              <el-input v-else v-model="fieldForm.defaultValue" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-divider content-position="left">类型配置</el-divider>
        <template v-if="fieldForm.fieldType === 'TEXT'">
          <el-form-item label="最大长度">
            <el-input-number v-model="config.maxLength" :min="1" :max="100000" />
          </el-form-item>
          <el-form-item label="正则表达式">
            <el-input v-model="config.regex" placeholder="可选" />
          </el-form-item>
          <el-form-item label="校验提示">
            <el-input v-model="config.regexMessage" placeholder="正则不通过时的提示" />
          </el-form-item>
        </template>
        <template v-else-if="fieldForm.fieldType === 'TEXTAREA'">
          <el-form-item label="最大长度">
            <el-input-number v-model="config.maxLength" :min="1" :max="1000000" />
          </el-form-item>
        </template>
        <template v-else-if="fieldForm.fieldType === 'NUMBER'">
          <el-row :gutter="16">
            <el-col :span="8">
              <el-form-item label="小数位数">
                <el-input-number v-model="config.scale" :min="0" :max="6" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="允许负数">
                <el-switch v-model="config.allowNegative" />
              </el-form-item>
            </el-col>
          </el-row>
          <el-row :gutter="16">
            <el-col :span="12">
              <el-form-item label="最小值">
                <el-input v-model="config.min" placeholder="可选" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="最大值">
                <el-input v-model="config.max" placeholder="可选" />
              </el-form-item>
            </el-col>
          </el-row>
        </template>
        <template v-else-if="fieldForm.fieldType === 'ENUM'">
          <el-form-item label="数据字典" required>
            <el-select v-model="config.dictCode" style="width: 100%" placeholder="选择字典">
              <el-option v-for="d in dicts" :key="d.dictCode" :label="`${d.dictName}（${d.dictCode}）`" :value="d.dictCode" />
            </el-select>
          </el-form-item>
        </template>
        <template v-else-if="fieldForm.fieldType === 'RELATION'">
          <el-form-item label="关联数据表" required>
            <el-select v-model="relation.targetTableCode" style="width: 100%" @change="onTargetTableChange">
              <el-option v-for="t in otherTables" :key="t.tableCode" :label="`${t.tableName}（${t.tableCode}）`" :value="t.tableCode" />
            </el-select>
          </el-form-item>
          <el-row :gutter="16">
            <el-col :span="12">
              <el-form-item label="关联字段">
                <el-select v-model="relation.targetFieldCode" style="width: 100%">
                  <el-option v-for="f in relationTargetFields" :key="f.fieldCode" :label="`${f.fieldName}（${f.fieldCode}）`" :value="f.fieldCode" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="显示字段">
                <el-select v-model="relation.displayFieldCodes" multiple style="width: 100%" placeholder="可多选，下拉拼接展示">
                  <el-option v-for="f in targetFields" :key="f.fieldCode" :label="`${f.fieldName}（${f.fieldCode}）`" :value="f.fieldCode" />
                </el-select>
              </el-form-item>
            </el-col>
          </el-row>
          <el-form-item label="删除策略">
            <el-radio-group v-model="relation.onDelete">
              <el-radio value="RESTRICT">禁止删除（默认）</el-radio>
              <el-radio value="SET_NULL">置空</el-radio>
              <el-radio value="CASCADE">级联删除</el-radio>
            </el-radio-group>
          </el-form-item>
        </template>
        <template v-else-if="fieldForm.fieldType === 'SERIAL'">
          <el-row :gutter="16">
            <el-col :span="12">
              <el-form-item label="前缀">
                <el-input v-model="serial.prefix" placeholder="如 ORD" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="日期格式">
                <el-select v-model="serial.dateFormat" style="width: 100%">
                  <el-option label="yyyyMMdd" value="yyyyMMdd" />
                  <el-option label="yyyyMM" value="yyyyMM" />
                  <el-option label="yyyy" value="yyyy" />
                  <el-option label="无日期" value="" />
                </el-select>
              </el-form-item>
            </el-col>
          </el-row>
          <el-row :gutter="16">
            <el-col :span="8">
              <el-form-item label="流水号位数">
                <el-input-number v-model="serial.seqDigits" :min="1" :max="10" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="重置规则">
                <el-select v-model="serial.resetRule" style="width: 100%">
                  <el-option label="每日重置" value="DAILY" />
                  <el-option label="每月重置" value="MONTHLY" />
                  <el-option label="每年重置" value="YEARLY" />
                  <el-option label="不重置" value="NEVER" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="允许手动">
                <el-switch v-model="serial.allowManual" />
              </el-form-item>
            </el-col>
          </el-row>
        </template>
        <template v-else-if="fieldForm.fieldType === 'IMAGE' || fieldForm.fieldType === 'FILE'">
          <el-row :gutter="16">
            <el-col :span="12">
              <el-form-item label="大小上限MB">
                <el-input-number v-model="config.maxSizeMB" :min="1" :max="500" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="数量上限">
                <el-input-number v-model="config.maxCount" :min="1" :max="20" />
              </el-form-item>
            </el-col>
          </el-row>
        </template>
        <el-alert v-else type="info" :closable="false" title="该类型无需额外配置" />
      </el-form>
      <template #footer>
        <el-button @click="fieldVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveField">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="indexVisible" title="新增索引" width="520px">
      <el-form label-width="90px">
        <el-form-item label="索引字段" required>
          <el-select v-model="indexForm.fieldCodes" multiple style="width: 100%">
            <el-option v-for="f in userFields" :key="f.fieldCode" :label="`${f.fieldName}（${f.fieldCode}）`" :value="f.fieldCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="唯一索引">
          <el-switch v-model="indexForm.unique" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="indexVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveIndex">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { tableApi, dictApi, fileApi, FIELD_TYPES, fieldTypeLabel } from '@/api/meta'
import { getApiBase, getToken } from '@/api/http'
import ButtonConfigPanel from '@/components/button/ButtonConfigPanel.vue'
import DetailDesignerView from '@/views/data-table/DetailDesignerView.vue'
import FormDesignerView from '@/views/form-designer/FormDesignerView.vue'
import ListDesignerView from '@/views/list-designer/ListDesignerView.vue'
import TableRelationConfigView from '@/views/data-table/TableRelationConfigView.vue'

const route = useRoute()
const router = useRouter()
const code = computed(() => route.params.code as string)
const loading = ref(false)
const saving = ref(false)
const tab = ref('fields')
const tabs = [
  { label: '字段管理', value: 'fields' },
  { label: '表关联', value: 'relations' },
  { label: '表单设计', value: 'form' },
  { label: '列表设计', value: 'list' },
  { label: '详情设计', value: 'detail' },
  { label: '按钮管理', value: 'buttons' },
  { label: '索引设置', value: 'indexes' },
  { label: '文件', value: 'files' }
]
const mountedTabs = ref(['fields'])
const formDesignerRef = ref<any>(null)
const listDesignerRef = ref<any>(null)
const detailDesignerRef = ref<any>(null)
const buttonPanelRef = ref<any>(null)
const relationPanelRef = ref<any>(null)
watch(() => route.query.tab, value => {
  if (typeof value === 'string' && tabs.some(item => item.value === value)) tab.value = value
}, { immediate: true })
watch(tab, value => {
  if (!mountedTabs.value.includes(value)) mountedTabs.value.push(value)
}, { immediate: true })

function selectTab(value: string) {
  tab.value = value
  if (route.query.tab !== value) {
    router.replace({ query: { ...route.query, tab: value } })
  }
}
const detail = ref<any>(null)
const dicts = ref<any[]>([])
const allTables = ref<any[]>([])

const table = computed(() => detail.value?.table)
const fields = computed<any[]>(() => (detail.value?.fields || []).map((f: any) => ({
  ...f.field, relation: f.relation, serial: f.serial, tableRelationManaged: f.tableRelationManaged
})))
const userFields = computed(() => fields.value.filter(f => !f.isSystem && !f.tableRelationManaged))
const indexes = computed(() => detail.value?.indexes || [])
const otherTables = computed(() => allTables.value.filter(t => t.tableCode !== code.value))
const relationTargetFields = computed(() =>
  targetFields.value.filter(f => f.isRequired === 1 && (f.isUnique === 1 || f.fieldCode === 'id')))

const fieldVisible = ref(false)
const editingField = ref<any>(null)
const fieldForm = ref<any>({})
const config = ref<any>({})
const relation = ref<any>({})
const serial = ref<any>({})
const targetFields = ref<any[]>([])
const tableFiles = ref<any[]>([])

function formatSize(n: number): string {
  if (n > 1024 * 1024) return (n / 1024 / 1024).toFixed(2) + ' MB'
  if (n > 1024) return (n / 1024).toFixed(1) + ' KB'
  return n + ' B'
}

function openFile(row: any, kind: 'preview' | 'download') {
  const url = getApiBase() + (kind === 'preview' ? fileApi.previewUrl(row.id) : fileApi.downloadUrl(row.id))
  window.open(url + '?X-Auth-Token=' + getToken(), '_blank')
}

const indexVisible = ref(false)
const indexForm = ref<any>({ fieldCodes: [], unique: false })

async function load() {
  loading.value = true
  try {
    detail.value = await tableApi.detail(code.value)
    dicts.value = await dictApi.list()
    allTables.value = await tableApi.list()
    tableFiles.value = await fileApi.byTable(code.value)
  } finally {
    loading.value = false
  }
}

function parseCodes(json: string): string[] {
  try { return JSON.parse(json) } catch { return [] }
}

function openField(row?: any) {
  if (row?.tableRelationManaged) {
    ElMessage.warning('表关联维护字段请在表关联中管理')
    return
  }
  editingField.value = row || null
  if (row) {
    fieldForm.value = {
      fieldName: row.fieldName, fieldCode: row.fieldCode, fieldType: row.fieldType,
      description: row.description, required: row.isRequired === 1, unique: row.isUnique === 1,
      defaultValue: row.defaultValue, sortNo: row.sortNo
    }
    try { config.value = JSON.parse(row.config || '{}') } catch { config.value = {} }
    relation.value = row.relation ? { ...row.relation } : { onDelete: 'RESTRICT', displayFieldCodes: [] }
    serial.value = row.serial ? { ...row.serial, allowManual: row.serial.allowManual === 1 } : { prefix: '', dateFormat: 'yyyyMMdd', seqDigits: 4, resetRule: 'DAILY', allowManual: false }
    if (row.relation?.targetTableCode) loadTargetFields(row.relation.targetTableCode)
  } else {
    fieldForm.value = { fieldName: '', fieldCode: '', fieldType: 'TEXT', description: '', required: false, unique: false, defaultValue: '', sortNo: (userFields.value.length + 1) * 10 }
    config.value = { maxLength: 255 }
    relation.value = { onDelete: 'RESTRICT', displayFieldCodes: [] }
    serial.value = { prefix: '', dateFormat: 'yyyyMMdd', seqDigits: 4, resetRule: 'DAILY', allowManual: false }
    targetFields.value = []
  }
  fieldVisible.value = true
}

async function loadTargetFields(targetCode: string) {
  const d = await tableApi.detail(targetCode)
  targetFields.value = (d.fields || []).map((f: any) => f.field)
}

async function onTargetTableChange(v: string) {
  await loadTargetFields(v)
  relation.value.targetFieldCode = 'id'
  const nameField = targetFields.value.find(f => !f.isSystem && f.fieldType === 'TEXT')
  relation.value.displayFieldCodes = [nameField?.fieldCode || 'id']
}

function buildPayload() {
  const type = fieldForm.value.fieldType
  const payload: any = { ...fieldForm.value, config: {} }
  payload.fieldCode = String(fieldForm.value.fieldCode || '').trim().toLowerCase()
  if (type === 'TEXT') payload.config = { maxLength: config.value.maxLength || 255, regex: config.value.regex || '', regexMessage: config.value.regexMessage || '' }
  else if (type === 'TEXTAREA') payload.config = { maxLength: config.value.maxLength || 2000, allowLineBreak: true }
  else if (type === 'NUMBER') payload.config = { decimal: (config.value.scale || 0) > 0, scale: config.value.scale || 0, allowNegative: config.value.allowNegative !== false, min: config.value.min || null, max: config.value.max || null }
  else if (type === 'ENUM') payload.config = { dictCode: config.value.dictCode, allowClear: true }
  else if (type === 'IMAGE' || type === 'FILE') payload.config = { maxSizeMB: config.value.maxSizeMB || (type === 'IMAGE' ? 10 : 50), maxCount: config.value.maxCount || 5, accept: type === 'IMAGE' ? ['jpg', 'jpeg', 'png', 'webp'] : [] }
  if (type === 'RELATION') payload.relation = { ...relation.value }
  if (type === 'SERIAL') payload.serial = { ...serial.value }
  return payload
}

async function saveField() {
  saving.value = true
  try {
    const payload = buildPayload()
    if (editingField.value) {
      payload.newFieldCode = fieldForm.value.fieldCode
      let res: any = await tableApi.updateField(code.value, editingField.value.fieldCode, payload)
      if (res?.needConfirm) {
        await ElMessageBox.confirm((res.risks || []).join('\n'), '结构变更确认（影响 ' + res.affectedRows + ' 条数据）', { type: 'warning' })
        await tableApi.updateField(code.value, editingField.value.fieldCode, { ...payload, confirm: true })
      }
    } else {
      await tableApi.addField(code.value, payload)
    }
    ElMessage.success('字段已保存，物理表已同步')
    fieldVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function removeField(row: any) {
  const res: any = await tableApi.removeField(code.value, row.fieldCode, false)
  if (res?.needConfirm) {
    await ElMessageBox.confirm((res.risks || []).join('\n'), '删除字段确认', { type: 'warning' })
    await tableApi.removeField(code.value, row.fieldCode, true)
    ElMessage.success('字段已删除，历史数据已备份')
    await load()
  }
}

function openIndex() {
  indexForm.value = { fieldCodes: [], unique: false }
  indexVisible.value = true
}

async function saveIndex() {
  saving.value = true
  try {
    let res: any = await tableApi.createIndex(code.value, indexForm.value)
    if (res?.needConfirm) {
      await ElMessageBox.confirm((res.risks || []).join('\n'), '创建唯一索引确认', { type: 'warning' })
      await tableApi.createIndex(code.value, { ...indexForm.value, confirm: true })
    }
    ElMessage.success('索引已创建')
    indexVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function removeIndex(row: any) {
  await ElMessageBox.confirm('确认删除索引 ' + row.indexName + '？', '提示', { type: 'warning' })
  await tableApi.removeIndex(code.value, row.id)
  ElMessage.success('索引已删除')
  await load()
}

onMounted(load)
</script>

<style scoped>
.detail-tabbar { position: sticky; top: 0; z-index: 30; display: flex; align-items: stretch; min-height: 40px; background: #f5f7fa; border-bottom: 1px solid var(--el-border-color-light); }
.detail-tab-list { display: flex; flex: 1; min-width: 0; overflow-x: auto; scrollbar-width: none; }
.detail-tab-list::-webkit-scrollbar { display: none; }
.detail-tab { position: relative; flex: none; height: 40px; padding: 0 20px; border: 0; background: transparent; color: var(--el-text-color-primary); font-size: 14px; cursor: pointer; white-space: nowrap; }
.detail-tab:hover { color: var(--el-color-primary); }
.detail-tab.active { color: var(--el-color-primary); }
.detail-tab.active::after { content: ''; position: absolute; right: 20px; bottom: 0; left: 20px; height: 2px; background: var(--el-color-primary); }
.detail-tab-actions { display: flex; flex: none; align-items: center; gap: 8px; min-height: 40px; padding-left: 12px; background: #f5f7fa; }
.detail-tab-content { padding-top: 12px; }
.detail-tab-content.list-tab-content { padding-top: 0; }
</style>