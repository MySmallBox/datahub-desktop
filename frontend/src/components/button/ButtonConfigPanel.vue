<template>
  <div v-loading="loading">
    <div class="panel-bar">
      <span class="panel-title">按钮配置</span>
      <span class="panel-hint">从左侧拖入中间启用；拖回左侧移除；点击已启用按钮在右侧配置样式、颜色和条件</span>
      <div class="panel-actions">
        <el-button v-if="!props.hideCustom" size="small" type="primary" plain @click="openCustom">新建自定义按钮</el-button>
        <el-button v-if="!hideSave" size="small" type="primary" :loading="saving" @click="save">保存按钮配置</el-button>
      </div>
    </div>

    <DesignerWorkspace>
      <template #left>
        <el-card class="pane button-palette-pane">
          <template #header>待选按钮（{{ btnTab === 'TOP' ? '列表头' : '列表行' }}，拖回此处移除）</template>
          <draggable v-if="btnTab === 'TOP'" :list="paletteTop"
                     :group="{ name: 'btnpanel-top', pull: 'clone', put: true }" :clone="cloneTopItem"
                     item-key="uid" class="button-palette">
            <template #item="{ element }">
              <div class="pool-chip" @click="addPaletteItem(element, 'TOP')">
                <el-icon><Rank /></el-icon>
                <span>{{ element.label }}</span>
                <el-icon class="pool-add"><Plus /></el-icon>
              </div>
            </template>
          </draggable>
          <draggable v-else :list="paletteRow"
                     :group="{ name: 'btnpanel-row', pull: 'clone', put: true }" :clone="cloneRowItem"
                     item-key="uid" class="button-palette">
            <template #item="{ element }">
              <div class="pool-chip" @click="addPaletteItem(element, 'ROW')">
                <el-icon><Rank /></el-icon>
                <span>{{ element.label }}</span>
                <el-icon class="pool-add"><Plus /></el-icon>
              </div>
            </template>
          </draggable>
          <el-empty v-if="!currentPalette.length" description="按钮已全部启用" :image-size="46" />
        </el-card>
      </template>

      <el-card class="pane button-canvas-pane">
        <el-tabs v-model="btnTab" class="button-tabs">
          <el-tab-pane label="列表头按钮" name="TOP">
            <draggable v-model="topButtons" :group="{ name: 'btnpanel-top' }" item-key="uid"
                       class="zone-list" :class="{ empty: !topButtons.length }"
                       @add="onButtonAdded('TOP', $event)" @remove="onButtonRemoved">
              <template #item="{ element }">
                <div class="btn-chip" :class="{ active: configItem === element }" @click="openConfig(element)">
                  <el-icon class="drag-handle"><Rank /></el-icon>
                  <el-button size="small" :type="btnType(element)" :plain="element.style === 'plain'"
                             :link="element.style === 'link'" :text="element.style === 'text'"
                             :round="element.style === 'round'">{{ element.label }}</el-button>
                  <el-icon class="btn-remove" title="移除按钮" @click.stop="removeButton('TOP', element)"><Close /></el-icon>
                </div>
              </template>
            </draggable>
            <el-empty v-if="!topButtons.length" description="从左侧拖入或点击添加列表头按钮" :image-size="52" />
          </el-tab-pane>
          <el-tab-pane label="列表行按钮" name="ROW">
            <draggable v-model="rowButtons" :group="{ name: 'btnpanel-row' }" item-key="uid"
                       class="zone-list" :class="{ empty: !rowButtons.length }"
                       @add="onButtonAdded('ROW', $event)" @remove="onButtonRemoved">
              <template #item="{ element }">
                <div class="btn-chip" :class="{ active: configItem === element }" @click="openConfig(element)">
                  <el-icon class="drag-handle"><Rank /></el-icon>
                  <el-button size="small" :type="btnType(element)" :plain="element.style === 'plain'"
                             :link="element.style === 'link'" :text="element.style === 'text'"
                             :round="element.style === 'round'">{{ element.label }}</el-button>
                  <el-icon class="btn-remove" title="移除按钮" @click.stop="removeButton('ROW', element)"><Close /></el-icon>
                </div>
              </template>
            </draggable>
            <el-empty v-if="!rowButtons.length" description="从左侧拖入或点击添加列表行按钮" :image-size="52" />
          </el-tab-pane>
        </el-tabs>
      </el-card>

      <template #right>
        <el-card class="pane button-property-pane">
          <template #header>按钮属性</template>
          <el-form v-if="configItem" label-width="90px" size="small">
            <el-form-item label="按钮文字">
              <el-input v-model="configItem.label" />
            </el-form-item>
            <el-form-item label="样式">
              <el-select v-model="configItem.style" style="width: 100%">
                <el-option v-for="s in STYLES" :key="s.value" :label="s.label" :value="s.value" />
              </el-select>
            </el-form-item>
            <el-form-item label="颜色">
              <el-select v-model="configItem.color" style="width: 100%">
                <el-option v-for="c in COLORS" :key="c.value" :label="c.label" :value="c.value" />
              </el-select>
            </el-form-item>
            <el-form-item label="预览">
              <el-button size="small" :type="btnType(configItem)" :plain="configItem.style === 'plain'"
                         :link="configItem.style === 'link'" :text="configItem.style === 'text'"
                         :round="configItem.style === 'round'">{{ configItem.label }}</el-button>
            </el-form-item>
            <template v-if="configItem.zone === 'ROW'">
              <el-divider content-position="left">启用条件</el-divider>
              <el-form-item label="依赖字段">
                <el-select v-model="configItem.enableWhen.fieldCode" clearable placeholder="不配置则始终可用" style="width: 100%">
                  <el-option v-for="f in fields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
                </el-select>
              </el-form-item>
              <template v-if="configItem.enableWhen.fieldCode">
                <el-form-item label="条件">
                  <el-select v-model="configItem.enableWhen.op" style="width: 100%">
                    <el-option v-for="o in OPS" :key="o.value" :label="o.label" :value="o.value" />
                  </el-select>
                </el-form-item>
                <el-form-item v-if="!['IS_NULL', 'IS_NOT_NULL'].includes(configItem.enableWhen.op)" label="值">
                  <el-input v-model="configItem.enableWhen.value" />
                </el-form-item>
              </template>
            </template>
            <template v-if="configItem.key.startsWith('c:')">
              <el-divider content-position="left">自定义动作</el-divider>
              <el-form-item label="动作">
                <el-select v-model="configItem.action" style="width: 100%" @change="changeConfigAction">
                  <el-option v-for="action in actionsForZone(configItem.zone)" :key="action.value"
                             :label="action.label" :value="action.value" />
                </el-select>
              </el-form-item>
              <el-form-item v-if="['CREATE', 'EDIT'].includes(configItem.action)" label="关联表单">
                <el-select v-model="configItem.formCode" style="width: 100%">
                  <el-option v-for="f in forms" :key="f.formCode" :label="f.formName" :value="f.formCode" />
                </el-select>
              </el-form-item>
              <el-form-item v-else-if="configItem.action === 'DETAIL'" label="详情布局">
                <el-select v-model="configItem.detailCode" style="width: 100%">
                  <el-option v-for="d in details" :key="d.detailCode" :label="d.detailName" :value="d.detailCode" />
                </el-select>
              </el-form-item>
              <el-form-item v-else :label="configItem.action === 'IMPORT' ? '导入模板' : '导出模板'">
                <el-select v-model="configItem.templateCode" style="width: 100%">
                  <el-option v-for="template in actionTemplates(configItem.action)" :key="templateKey(template)"
                             :label="`${template.templateName}${template.isDefault ? '（默认）' : ''}`"
                             :value="template.templateCode" />
                </el-select>
              </el-form-item>
            </template>
          </el-form>
          <el-empty v-else description="点击中间已启用的按钮" :image-size="46" />
        </el-card>
      </template>
    </DesignerWorkspace>

    <el-dialog v-model="customVisible" title="新建自定义按钮" width="480px" append-to-body>
      <el-form label-width="90px">
        <el-form-item label="按钮文字" required>
          <el-input v-model="customForm.label" />
        </el-form-item>
        <el-form-item label="放置区域">
          <el-radio-group :model-value="customForm.zone" @change="changeCustomZone">
            <el-radio value="TOP">列表头</el-radio>
            <el-radio value="ROW">列表行</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="动作" required>
          <el-radio-group v-model="customForm.action">
            <el-radio v-for="action in actionsForZone(customForm.zone)" :key="action.value"
                      :value="action.value">{{ action.label }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="['CREATE', 'EDIT'].includes(customForm.action)" label="关联表单" required>
          <el-select v-model="customForm.formCode" style="width: 100%">
            <el-option v-for="f in forms" :key="f.formCode" :label="f.formName" :value="f.formCode" />
          </el-select>
        </el-form-item>
        <el-form-item v-else-if="customForm.action === 'DETAIL'" label="详情布局" required>
          <el-select v-model="customForm.detailCode" style="width: 100%">
            <el-option v-for="d in details" :key="d.detailCode" :label="d.detailName" :value="d.detailCode" />
          </el-select>
        </el-form-item>
        <el-form-item v-else :label="customForm.action === 'IMPORT' ? '导入模板' : '导出模板'" required>
          <el-select v-model="customForm.templateCode" style="width: 100%">
            <el-option v-for="template in actionTemplates(customForm.action)" :key="templateKey(template)"
                       :label="`${template.templateName}${template.isDefault ? '（默认）' : ''}`"
                       :value="template.templateCode" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="customVisible = false">取消</el-button>
        <el-button type="primary" @click="addCustom">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { ElMessage } from 'element-plus'
import draggable from 'vuedraggable'
import { tableApi, layoutApi, excelApi } from '@/api/meta'
import DesignerWorkspace from '@/components/designer/DesignerWorkspace.vue'
import { actionsForZone, isActionAllowed, type ButtonZone } from './buttonActions'
import {
  createLatestRequest,
  defaultTemplateCode,
  resolveButtonTemplateCode,
  templateKey,
  templatesForType,
  type TemplateType
} from '@/utils/excelTemplates'

const props = withDefaults(defineProps<{ tableCode: string; listCode?: string; hideSave?: boolean; hideCustom?: boolean }>(), {
  listCode: 'DEFAULT'
})

const STYLES = [
  { value: 'solid', label: '实心' },
  { value: 'plain', label: '朴素' },
  { value: 'link', label: '链接' },
  { value: 'text', label: '文本' },
  { value: 'round', label: '圆角' }
]
const COLORS = [
  { value: 'default', label: '默认' },
  { value: 'primary', label: '主蓝' },
  { value: 'success', label: '绿' },
  { value: 'warning', label: '橙' },
  { value: 'danger', label: '红' },
  { value: 'info', label: '灰' }
]
const OPS = [
  { value: 'EQ', label: '等于' },
  { value: 'NE', label: '不等于' },
  { value: 'GT', label: '大于' },
  { value: 'GE', label: '大于等于' },
  { value: 'LT', label: '小于' },
  { value: 'LE', label: '小于等于' },
  { value: 'IS_NULL', label: '为空' },
  { value: 'IS_NOT_NULL', label: '不为空' }
]
const topPaletteItems = [
  { key: 'create', label: '新增' },
  { key: 'update', label: '修改' },
  { key: 'delete', label: '删除' },
  { key: 'import', label: '导入' },
  { key: 'export', label: '导出' }
].map((p, i) => ({ ...p, uid: 'pt-' + i }))
const rowPaletteItems = [
  { key: 'detail', label: '详情' },
  { key: 'edit', label: '修改' },
  { key: 'delete', label: '删除' }
].map((p, i) => ({ ...p, uid: 'pr-' + i }))
const btnTab = ref<'TOP' | 'ROW'>('TOP')

const loading = ref(false)
const saving = ref(false)
const fields = ref<any[]>([])
const forms = ref<any[]>([])
const details = ref<any[]>([])
const templates = ref<any[]>([])
const topButtons = ref<any[]>([])
const rowButtons = ref<any[]>([])
const paletteTop = computed(() => topPaletteItems.filter(item =>
  !topButtons.value.some(button => button.key === item.key)))
const paletteRow = computed(() => rowPaletteItems.filter(item =>
  !rowButtons.value.some(button => button.key === item.key)))
const currentPalette = computed(() => btnTab.value === 'TOP' ? paletteTop.value : paletteRow.value)
const configItem = ref<any>(null)
const customVisible = ref(false)
const customForm = ref<any>({})
const loadRequest = createLatestRequest()

function btnType(b: any) {
  return b.color && b.color !== 'default' ? b.color : undefined
}

function normalize(b: any) {
  return { ...b, uid: b.uid || `${b.key}-${Math.random()}`, enableWhen: b.enableWhen || {} }
}

function buildPaletteItem(el: any, zone: 'TOP' | 'ROW') {
  return normalize({
    key: el.key,
    label: el.label,
    zone,
    style: zone === 'ROW' ? 'link' : 'solid',
    color: el.key === 'delete' ? 'danger' : el.key === 'create' ? 'primary' : 'default'
  })
}

function cloneTopItem(el: any) {
  return buildPaletteItem(el, 'TOP')
}

function cloneRowItem(el: any) {
  return buildPaletteItem(el, 'ROW')
}

async function load() {
  if (!props.tableCode) return
  const tableCode = props.tableCode
  const listCode = props.listCode
  const version = loadRequest.begin()
  loading.value = true
  try {
    const detail = await tableApi.detail(tableCode)
    const [formsList, detailsList, templateList, list] = await Promise.all([
      layoutApi.listForms(tableCode),
      layoutApi.listDetails(tableCode),
      excelApi.listTemplates(tableCode),
      layoutApi.buttons(tableCode, listCode)
    ])
    if (!loadRequest.isCurrent(version) || props.tableCode !== tableCode || props.listCode !== listCode) return
    fields.value = (detail.fields || []).map((f: any) => f.field).filter((f: any) => !f.isSystem)
    forms.value = formsList
    details.value = detailsList
    templates.value = templateList
    topButtons.value = list.filter((b: any) => b.zone === 'TOP').map(normalize)
    rowButtons.value = list.filter((b: any) => b.zone === 'ROW').map(normalize)
    configItem.value = null
  } finally {
    if (loadRequest.isCurrent(version)) loading.value = false
  }
}

function openConfig(b: any) {
  configItem.value = b
  if (b.action === 'IMPORT' || b.action === 'EXPORT') {
    b.templateCode = resolveButtonTemplateCode(templates.value, b.action, b.templateCode)
  }
}

function buttonsFor(zone: 'TOP' | 'ROW') {
  return zone === 'TOP' ? topButtons : rowButtons
}

function addPaletteItem(el: any, zone: 'TOP' | 'ROW') {
  const list = buttonsFor(zone).value
  if (list.some((button: any) => button.key === el.key)) return
  const item = buildPaletteItem(el, zone)
  list.push(item)
  btnTab.value = zone
  configItem.value = item
}

function onButtonAdded(zone: 'TOP' | 'ROW', event: any) {
  event.element.zone = zone
  openConfig(event.element)
}

function onButtonRemoved(event: any) {
  if (configItem.value === event.element) configItem.value = null
}

function removeButton(zone: 'TOP' | 'ROW', item: any) {
  const list = buttonsFor(zone).value
  const index = list.findIndex((button: any) => button === item)
  if (index >= 0) list.splice(index, 1)
  if (configItem.value === item) configItem.value = null
}

function actionTemplates(action: string) {
  return action === 'IMPORT' || action === 'EXPORT'
    ? templatesForType(templates.value, action as TemplateType)
    : []
}

function defaultTemplate(action: string) {
  return action === 'IMPORT' || action === 'EXPORT'
    ? defaultTemplateCode(templates.value, action as TemplateType)
    : ''
}

function changeConfigAction(action: string) {
  const item = configItem.value
  if (!item) return
  if (['CREATE', 'EDIT'].includes(action)) {
    item.formCode ||= forms.value[0]?.formCode || 'DEFAULT'
  } else if (action === 'DETAIL') {
    item.detailCode ||= details.value[0]?.detailCode || 'DEFAULT'
  } else if (['IMPORT', 'EXPORT'].includes(action)) {
    item.templateCode = defaultTemplate(action)
  }
}

function changeCustomZone(zone: ButtonZone) {
  customForm.value.zone = zone
  customForm.value.action = actionsForZone(zone)[0].value
  if (zone === 'TOP') {
    customForm.value.templateCode = defaultTemplate(customForm.value.action)
  }
}

function openCustom() {
  customForm.value = {
    label: '', zone: 'TOP', action: 'CREATE',
    formCode: forms.value[0]?.formCode || 'DEFAULT',
    detailCode: details.value[0]?.detailCode || 'DEFAULT',
    templateCode: defaultTemplate('IMPORT')
  }
  customVisible.value = true
}

function addCustom() {
  const { label, zone, action } = customForm.value
  if (!label || !isActionAllowed(zone, action)) {
    ElMessage.warning('请填写按钮文字并选择当前区域支持的动作')
    return
  }
  const needsForm = ['CREATE', 'EDIT'].includes(action)
  const needsDetail = action === 'DETAIL'
  const needsTemplate = ['IMPORT', 'EXPORT'].includes(action)
  if (needsForm && !customForm.value.formCode) {
    ElMessage.warning('请选择关联表单')
    return
  }
  if (needsDetail && !customForm.value.detailCode) {
    ElMessage.warning('请选择详情布局')
    return
  }
  if (needsTemplate && !customForm.value.templateCode) {
    ElMessage.warning(`请选择${action === 'IMPORT' ? '导入' : '导出'}模板`)
    return
  }
  const item = normalize({
    key: 'c:' + crypto.randomUUID(),
    label,
    zone,
    style: zone === 'ROW' ? 'link' : 'solid',
    color: 'primary',
    action,
    formCode: needsForm ? customForm.value.formCode : null,
    detailCode: needsDetail ? customForm.value.detailCode : null,
    templateCode: needsTemplate ? customForm.value.templateCode : null
  })
  buttonsFor(zone).value.push(item)
  btnTab.value = zone
  configItem.value = item
  customVisible.value = false
}

async function save(silent = false) {
  saving.value = true
  try {
    const all = [
      ...topButtons.value.map(b => ({ ...b, zone: 'TOP' })),
      ...rowButtons.value.map(b => ({ ...b, zone: 'ROW' }))
    ].map(({ uid, enableWhen, ...b }) => ({
      ...b,
      enableWhen: enableWhen?.fieldCode ? enableWhen : null
    }))
    await layoutApi.saveButtons(props.tableCode, all, props.listCode)
    if (!silent) ElMessage.success('按钮配置已保存')
  } finally {
    saving.value = false
  }
}

defineExpose({ saveButtons: save, openCustom, saving })

watch(() => [props.tableCode, props.listCode], load)
watch(() => customForm.value.action, action => {
  if (['IMPORT', 'EXPORT'].includes(action)) customForm.value.templateCode = defaultTemplate(action)
})
watch(btnTab, zone => {
  if (configItem.value && configItem.value.zone !== zone) configItem.value = null
})
onMounted(load)
onUnmounted(() => loadRequest.invalidate())
</script>

<style scoped>
.panel-bar { display: flex; align-items: center; gap: 12px; margin-bottom: 10px; flex-wrap: wrap; }
.panel-actions { display: flex; gap: 8px; margin-left: auto; }
.panel-title { font-weight: 600; }
.panel-hint { color: #909399; font-size: 12px; }
.pane { min-height: 420px; }
.button-canvas-pane { min-height: 390px; }
.button-tabs :deep(.el-tabs__header) { margin-bottom: 8px; }
.button-tabs :deep(.el-tabs__content) { overflow: visible; }
.button-palette { display: flex; flex-direction: column; gap: 8px; min-height: 120px; }
.pool-chip { display: flex; align-items: center; gap: 8px; padding: 9px 10px; border: 1px solid #e4e7ed; border-radius: 5px; background: #fff; font-size: 13px; cursor: grab; }
.pool-chip:hover { border-color: #409eff; color: #409eff; }
.pool-chip span { flex: 1; }
.pool-add { color: #909399; }
.zone-list { display: flex; flex-direction: row; flex-wrap: wrap; align-content: flex-start; gap: 6px; min-height: 160px; max-height: 330px; overflow-y: auto; padding: 8px; border: 1px dashed #dcdfe6; border-radius: 5px; background: #f5f7fa; }
.zone-list.empty { min-height: 160px; }
.btn-chip { display: flex; align-items: center; gap: 4px; padding: 4px 6px; border: 1px solid #ebeef5; border-radius: 4px; background: #fff; cursor: pointer; font-size: 12px; }
.btn-chip.active { border-color: #409eff; box-shadow: 0 0 0 1px #409eff inset; }
.btn-chip .el-button { flex: none; margin-left: 0; }
.drag-handle { cursor: move; color: #909399; }
.btn-remove { flex: none; padding: 3px; border-radius: 50%; color: #f56c6c; cursor: pointer; }
.btn-remove:hover { background: #fef0f0; }
</style>
