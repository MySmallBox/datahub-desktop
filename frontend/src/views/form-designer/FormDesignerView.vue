<template>
  <div v-loading="loading">
    <div class="designer-toolbar" :class="{ embedded: embedded }">
      <div class="toolbar-left">
        <el-page-header v-if="!embedded" @back="$router.push('/admin/tables')">
          <template #content>表单设计：{{ tableName }}</template>
        </el-page-header>
        <el-select v-model="currentForm" style="width: 160px" size="small" @change="load">
          <el-option v-for="f in forms" :key="f.formCode" :label="f.formName" :value="f.formCode" />
        </el-select>
        <el-button size="small" @click="newFormVisible = true">新建表单</el-button>
        <el-button size="small" type="danger" plain :disabled="currentForm === 'DEFAULT'" @click="removeForm">删除表单</el-button>
        <el-radio-group v-model="createMode" size="small">
          <el-radio-button value="SINGLE">单条表单</el-radio-button>
          <el-radio-button value="BATCH">批量多行</el-radio-button>
        </el-radio-group>
        <el-radio-group v-model="columns" size="small">
          <el-radio-button :value="1">一列</el-radio-button>
          <el-radio-button :value="2">两列</el-radio-button>
          <el-radio-button :value="3">三列</el-radio-button>
          <el-radio-button :value="4">四列</el-radio-button>
        </el-radio-group>
      </div>
      <div v-if="!props.hideActions" class="toolbar-right">
        <el-button size="small" @click="previewVisible = true">预览</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="save">保存布局</el-button>
      </div>
    </div>

    <DesignerWorkspace>
      <template #left>
        <el-card class="pane">
          <template #header>可用字段（点击添加，拖回此处移除）</template>
          <div class="field-dropzone">
            <draggable :list="availableFields" :group="{ name: 'formfields', pull: 'clone', put: true }"
                       :clone="cloneField" item-key="fieldCode" class="field-palette"
                       :class="{ empty: !availableFields.length }">
              <template #item="{ element }">
                <div class="avail-field" @click="items.push(buildItem(element))">
                  <el-icon><Plus /></el-icon>
                  <span>{{ element.fieldName }}</span>
                  <el-tag size="small" type="info">{{ fieldTypeLabel(element.fieldType) }}</el-tag>
                </div>
              </template>
            </draggable>
            <el-empty v-if="!availableFields.length" class="field-palette-empty"
                      description="全部字段已加入，可拖回此处移除" :image-size="50" />
          </div>
        </el-card>
      </template>

      <el-card class="pane form-canvas-pane">
        <template #header>设计画布（默认空；拖入字段即按实际表单样式展示）</template>
          <el-form class="canvas-form" :class="{ compact: columns >= 3 }"
                   :label-position="columns >= 3 ? 'top' : 'left'"
                   :label-width="columns >= 3 ? undefined : '110px'">
            <div class="canvas-dropzone">
              <draggable v-model="items" :group="{ name: 'formfields' }" item-key="fieldCode"
                         :style="{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }"
                         class="canvas-grid" :class="{ empty: !items.length }" @remove="onFormItemRemoved">
                <template #item="{ element }">
                  <div class="canvas-cell" :class="{ active: selected?.fieldCode === element.fieldCode }"
                       :style="{ gridColumn: `span ${Math.min(element.span || 1, columns)}` }"
                       @click="selected = element">
                    <el-icon class="cell-handle drag-handle"><Rank /></el-icon>
                    <el-icon class="cell-remove" title="移除字段" @click.stop="removeItem(element)"><Close /></el-icon>
                    <div class="cell-field">
                      <el-form-item :label="element.label || element.field.fieldName" :required="element.required">
                        <DynamicField
                          :type="element.field.fieldType"
                          :field-code="element.fieldCode"
                          :table-code="code"
                          :config="parseConfig(element.field.config)"
                          :model-value="undefined"
                          :placeholder="element.placeholder"
                        />
                      </el-form-item>
                    </div>
                  </div>
                </template>
              </draggable>
              <el-empty v-if="!items.length" class="canvas-empty"
                       description="从左侧拖入字段开始设计" :image-size="60" />
            </div>
          </el-form>
        </el-card>

      <template #right>
        <el-card class="pane">
          <template #header>字段属性</template>
          <template v-if="selected">
            <el-form label-width="80px" size="small">
              <el-form-item label="占用列数">
                <el-select v-model="selected.span" style="width: 100%">
                  <el-option v-for="n in columns" :key="n" :label="n + ' 列'" :value="n" />
                </el-select>
              </el-form-item>
              <el-form-item label="字段标签">
                <el-input v-model="selected.label" />
              </el-form-item>
              <el-form-item label="提示文字">
                <el-input v-model="selected.placeholder" />
              </el-form-item>
              <el-form-item label="默认值">
                <el-input v-model="selected.defaultValue" />
              </el-form-item>
              <el-form-item label="校验提示">
                <el-input v-model="selected.validationMessage" />
              </el-form-item>
              <el-form-item label="显示">
                <el-switch v-model="selected.visible" />
              </el-form-item>
              <el-form-item label="只读">
                <el-switch v-model="selected.readonly" />
              </el-form-item>
              <el-form-item label="必填">
                <el-switch v-model="selected.required" />
              </el-form-item>
              <el-form-item label="禁用">
                <el-switch v-model="selected.disabled" />
              </el-form-item>
              <el-divider content-position="left">显示条件</el-divider>
              <el-form-item label="依赖字段">
                <el-select v-model="visibleWhenField" clearable style="width: 100%">
                  <el-option v-for="f in allFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
                </el-select>
              </el-form-item>
              <template v-if="visibleWhenField">
                <el-form-item label="条件">
                  <el-select v-model="selected.linkageConfig.visibleWhen.op" style="width: 100%">
                    <el-option label="等于" value="EQ" />
                    <el-option label="不等于" value="NE" />
                    <el-option label="不为空" value="IS_NOT_NULL" />
                    <el-option label="为空" value="IS_NULL" />
                  </el-select>
                </el-form-item>
                <el-form-item label="值">
                  <el-input v-model="selected.linkageConfig.visibleWhen.value" />
                </el-form-item>
              </template>
              <template v-if="selected.field.fieldType === 'RELATION'">
                <el-divider content-position="left">关联带出</el-divider>
                <div v-for="(m, i) in selected.linkageConfig.fill" :key="i" class="fill-row">
                  <el-input v-model="m.from" placeholder="目标字段" size="small" />
                  <span>→</span>
                  <el-select v-model="m.to" size="small" style="width: 110px">
                    <el-option v-for="f in allFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
                  </el-select>
                  <el-icon @click="selected.linkageConfig.fill.splice(i, 1)"><Close /></el-icon>
                </div>
                <el-button size="small" link type="primary" @click="selected.linkageConfig.fill.push({ from: '', to: '' })">
                  + 添加带出映射
                </el-button>
              </template>
            </el-form>
          </template>
          <el-empty v-else description="点击画布中的字段" :image-size="50" />
        </el-card>
      </template>
    </DesignerWorkspace>

    <el-dialog v-model="previewVisible" title="表单预览（与新增弹框一致）" :width="columns >= 3 ? '960px' : '760px'">
      <DynamicForm :table-code="code" :layout="previewLayout" scene="create" />
    </el-dialog>

    <el-dialog v-model="newFormVisible" title="新建表单" width="440px">
      <el-form label-width="90px">
        <el-form-item label="表单编码" required>
          <el-input v-model="newForm.formCode" placeholder="小写字母/数字/下划线" />
        </el-form-item>
        <el-form-item label="表单名称" required>
          <el-input v-model="newForm.formName" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="newFormVisible = false">取消</el-button>
        <el-button type="primary" @click="createForm">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import draggable from 'vuedraggable'
import { tableApi, layoutApi, fieldTypeLabel } from '@/api/meta'
import DynamicField from '@/components/dynamic/DynamicField.vue'
import DynamicForm from '@/components/dynamic/DynamicForm.vue'
import DesignerWorkspace from '@/components/designer/DesignerWorkspace.vue'

const route = useRoute()
const code = computed(() => route.params.code as string)
const props = defineProps<{ embedded?: boolean; hideActions?: boolean }>()
const embedded = computed(() => !!props.embedded)
const loading = ref(false)
const saving = ref(false)
const previewVisible = ref(false)
const tableName = ref('')
const columns = ref(2)
const createMode = ref('SINGLE')
const items = ref<any[]>([])
const allFields = ref<any[]>([])
const selected = ref<any>(null)
const forms = ref<any[]>([])
const currentForm = ref('DEFAULT')
const newFormVisible = ref(false)
const newForm = ref<any>({})

const availableFields = computed(() =>
  allFields.value.filter(f => !items.value.some(i => i.fieldCode === f.fieldCode)))

const previewLayout = computed(() => ({ columns: columns.value, items: items.value }))

const visibleWhenField = computed({
  get: () => selected.value?.linkageConfig?.visibleWhen?.fieldCode || '',
  set: (v: string) => {
    if (!selected.value) return
    if (!selected.value.linkageConfig) selected.value.linkageConfig = {}
    if (v) {
      selected.value.linkageConfig.visibleWhen = { fieldCode: v, op: 'EQ', value: '' }
    } else {
      delete selected.value.linkageConfig.visibleWhen
    }
  }
})

function parseConfig(json?: string) {
  try { return JSON.parse(json || '{}') } catch { return {} }
}

async function load() {
  loading.value = true
  try {
    const detail = await tableApi.detail(code.value)
    tableName.value = detail.table.tableName
    allFields.value = (detail.fields || []).map((f: any) => f.field).filter((f: any) => !f.isSystem && f.status === 1)
    const layout = await layoutApi.getForm(code.value, currentForm.value)
    columns.value = layout.columns
    createMode.value = layout.createMode || 'SINGLE'
    items.value = layout.items.map((i: any) => ({ ...i, linkageConfig: { fill: [], ...i.linkageConfig } }))
    forms.value = await layoutApi.listForms(code.value)
  } finally {
    loading.value = false
  }
}

async function createForm() {
  await layoutApi.createForm(code.value, newForm.value)
  ElMessage.success('表单已创建')
  newFormVisible.value = false
  currentForm.value = newForm.value.formCode
  newForm.value = {}
  await load()
}

async function removeForm() {
  await ElMessageBox.confirm(`确认删除表单「${currentForm.value}」？被自定义按钮关联时无法删除。`, '提示', { type: 'warning' })
  await layoutApi.deleteForm(code.value, currentForm.value)
  ElMessage.success('表单已删除')
  currentForm.value = 'DEFAULT'
  await load()
}

function buildItem(f: any) {
  return {
    fieldCode: f.fieldCode, field: f, label: f.fieldName,
    span: ['TEXTAREA', 'IMAGE', 'FILE'].includes(f.fieldType) ? columns.value : 1,
    sortNo: items.value.length * 10, visible: true, readonly: false,
    required: f.isRequired === 1, disabled: false, placeholder: '', defaultValue: f.defaultValue || '',
    validationMessage: '', sceneConfig: {}, linkageConfig: { fill: [] }
  }
}

function cloneField(f: any) {
  return buildItem(f)
}

function removeItem(item: any) {
  const index = items.value.findIndex((field: any) => field === item)
  if (index >= 0) items.value.splice(index, 1)
  if (selected.value === item) selected.value = null
}

function onFormItemRemoved(event: any) {
  if (selected.value?.fieldCode === event.element.fieldCode) selected.value = null
}

async function save() {
  saving.value = true
  try {
    await layoutApi.saveForm(code.value, {
      columns: columns.value,
      createMode: createMode.value,
      items: items.value.map((i, idx) => ({
        fieldCode: i.fieldCode, label: i.label, span: Math.min(i.span, columns.value), sortNo: idx * 10,
        visible: i.visible, readonly: i.readonly, required: i.required, disabled: i.disabled,
        placeholder: i.placeholder, defaultValue: i.defaultValue, validationMessage: i.validationMessage,
        sceneConfig: i.sceneConfig, linkageConfig: i.linkageConfig
      }))
    }, currentForm.value)
    ElMessage.success('表单布局已保存')
  } finally {
    saving.value = false
  }
}

function preview() {
  previewVisible.value = true
}

defineExpose({ save, preview, saving })

onMounted(load)
</script>

<style scoped>
.designer-toolbar { position: sticky; top: 0; z-index: 20; display: flex; align-items: flex-start; gap: 12px; background: #f5f7fa; padding: 10px 0; }
.designer-toolbar.embedded { position: static; }
.toolbar-left { flex: 1; display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.toolbar-right { display: flex; gap: 8px; margin-left: auto; flex-shrink: 0; }
.pane { min-height: 420px; }
.form-canvas-pane { min-height: 390px; }
.field-dropzone { position: relative; max-height: 560px; overflow-y: auto; }
.field-palette.empty { min-height: 100px; }
.field-palette-empty { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; }
.avail-field { display: flex; align-items: center; gap: 6px; padding: 7px 8px; border: 1px dashed #dcdfe6; border-radius: 4px; margin-bottom: 6px; cursor: grab; font-size: 13px; }
.avail-field:hover { border-color: #409eff; color: #409eff; }
.canvas-dropzone { position: relative; max-height: 560px; overflow-y: auto; }
.canvas-grid { display: grid; align-items: start; }
.canvas-grid.empty { min-height: 120px; }
.canvas-empty { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; }
.canvas-cell { min-width: 0; padding: 2px; box-sizing: border-box; position: relative; }
.canvas-form :deep(.el-form-item) { margin-bottom: 6px; }
.canvas-form.compact :deep(.el-form-item__label) { justify-content: flex-start; padding: 0 0 3px; line-height: 18px; }
.canvas-form.compact :deep(.el-form-item__content) { width: 100%; min-width: 0; }
.cell-handle { position: absolute; top: 2px; left: 2px; z-index: 5; padding: 2px; color: #909399; background: #fff; border-radius: 3px; cursor: move; opacity: 0; }
.cell-remove { position: absolute; top: 3px; right: 5px; z-index: 7; padding: 3px; border-radius: 50%; background: #fff; color: #f56c6c; cursor: pointer; }
.canvas-cell:hover .cell-handle, .canvas-cell.active .cell-handle { opacity: 1; }
.canvas-cell.active .cell-field { outline: 2px solid #409eff; border-radius: 4px; }
.cell-field { pointer-events: none; padding: 0 2px; }
.drag-handle { cursor: move; color: #909399; }
.fill-row { display: flex; align-items: center; gap: 4px; margin-bottom: 6px; }
</style>