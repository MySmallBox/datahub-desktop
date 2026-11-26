<template>
  <div v-loading="loading">
    <div class="panel-bar">
      <span style="font-weight: 600">按钮配置</span>
      <span style="color: #909399; font-size: 12px">从待选区拖入左右两区启用；点击已启用按钮配置样式/颜色/条件</span>
      <el-button v-if="!props.hideCustom" size="small" type="primary" plain @click="openCustom">新建自定义按钮</el-button>
      <el-button v-if="!hideSave" size="small" type="primary" :loading="saving" @click="save">保存按钮配置</el-button>
    </div>

    <el-tabs v-model="btnTab">
      <el-tab-pane label="列表头按钮" name="TOP">
        <div class="zone-title">待选按钮</div>
        <draggable :list="paletteTop" :group="{ name: 'btnpanel-top', pull: 'clone', put: false }" :clone="cloneItem"
                   item-key="uid" class="palette-row">
          <template #item="{ element }">
            <div class="pool-chip">
              <el-icon><Rank /></el-icon>{{ element.label }}
            </div>
          </template>
        </draggable>
        <div class="zone-title" style="margin-top: 12px">已启用（列表头）</div>
        <draggable v-model="topButtons" :group="{ name: 'btnpanel-top' }" item-key="uid" class="zone-list">
          <template #item="{ element, index }">
            <div class="btn-chip">
              <el-icon class="drag-handle"><Rank /></el-icon>
              <el-button size="small" :type="btnType(element)" :plain="element.style === 'plain'"
                         :link="element.style === 'link'" :text="element.style === 'text'"
                         :round="element.style === 'round'" @click="openConfig(element)">{{ element.label }}</el-button>
              <el-icon class="btn-remove" @click="topButtons.splice(index, 1)"><Close /></el-icon>
            </div>
          </template>
        </draggable>
        <div v-if="!topButtons.length" class="zone-empty">从上方拖入按钮启用</div>
      </el-tab-pane>
      <el-tab-pane label="列表行按钮" name="ROW">
        <div class="zone-title">待选按钮</div>
        <draggable :list="paletteRow" :group="{ name: 'btnpanel-row', pull: 'clone', put: false }" :clone="cloneItem"
                   item-key="uid" class="palette-row">
          <template #item="{ element }">
            <div class="pool-chip">
              <el-icon><Rank /></el-icon>{{ element.label }}
            </div>
          </template>
        </draggable>
        <div class="zone-title" style="margin-top: 12px">已启用（列表行）</div>
        <draggable v-model="rowButtons" :group="{ name: 'btnpanel-row' }" item-key="uid" class="zone-list">
          <template #item="{ element, index }">
            <div class="btn-chip">
              <el-icon class="drag-handle"><Rank /></el-icon>
              <el-button size="small" :type="btnType(element)" :plain="element.style === 'plain'"
                         :link="element.style === 'link'" :text="element.style === 'text'"
                         :round="element.style === 'round'" @click="openConfig(element)">{{ element.label }}</el-button>
              <el-icon class="btn-remove" @click="rowButtons.splice(index, 1)"><Close /></el-icon>
            </div>
          </template>
        </draggable>
        <div v-if="!rowButtons.length" class="zone-empty">从上方拖入按钮启用</div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="configVisible" title="按钮配置" width="460px" append-to-body>
      <el-form label-width="90px" v-if="configItem">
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
          <el-form-item label="启用条件">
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
          <el-form-item label="动作">
            <el-tag size="small" type="success">{{ configItem.action === 'CREATE' ? '打开表单新增' : '打开表单修改当前行' }}</el-tag>
          </el-form-item>
          <el-form-item label="关联表单">
            <el-select v-model="configItem.formCode" style="width: 100%">
              <el-option v-for="f in forms" :key="f.formCode" :label="f.formName" :value="f.formCode" />
            </el-select>
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="configVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="customVisible" title="新建自定义按钮" width="480px" append-to-body>
      <el-form label-width="90px">
        <el-form-item label="按钮文字" required>
          <el-input v-model="customForm.label" />
        </el-form-item>
        <el-form-item label="放置区域">
          <el-radio-group v-model="customForm.zone">
            <el-radio value="TOP">列表头</el-radio>
            <el-radio value="ROW">列表行</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="动作" required>
          <el-radio-group v-model="customForm.action">
            <el-radio value="CREATE">打开表单新增</el-radio>
            <el-radio value="EDIT">打开表单修改当前行</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="关联表单" required>
          <el-select v-model="customForm.formCode" style="width: 100%">
            <el-option v-for="f in forms" :key="f.formCode" :label="f.formName" :value="f.formCode" />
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
import { ref, onMounted, watch } from 'vue'
import { ElMessage } from 'element-plus'
import draggable from 'vuedraggable'
import { tableApi, layoutApi } from '@/api/meta'

const props = defineProps<{ tableCode: string; hideSave?: boolean; hideCustom?: boolean }>()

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
const paletteTop = [
  { key: 'create', label: '新增' },
  { key: 'update', label: '修改' },
  { key: 'delete', label: '删除' },
  { key: 'import', label: '导入' },
  { key: 'export', label: '导出' }
].map((p, i) => ({ ...p, uid: 'pt-' + i }))
const paletteRow = [
  { key: 'detail', label: '详情' },
  { key: 'edit', label: '修改' },
  { key: 'delete', label: '删除' }
].map((p, i) => ({ ...p, uid: 'pr-' + i }))
const btnTab = ref('TOP')

const loading = ref(false)
const saving = ref(false)
const fields = ref<any[]>([])
const forms = ref<any[]>([])
const topButtons = ref<any[]>([])
const rowButtons = ref<any[]>([])
const configVisible = ref(false)
const configItem = ref<any>(null)
const customVisible = ref(false)
const customForm = ref<any>({})

function btnType(b: any) {
  return b.color && b.color !== 'default' ? b.color : undefined
}

function normalize(b: any) {
  return { ...b, uid: b.uid || `${b.key}-${Math.random()}`, enableWhen: b.enableWhen || {} }
}

function cloneItem(el: any) {
  return normalize({
    key: el.key, label: el.label,
    style: 'solid', color: el.key === 'delete' ? 'danger' : el.key === 'create' ? 'primary' : 'default'
  })
}

async function load() {
  if (!props.tableCode) return
  loading.value = true
  try {
    const detail = await tableApi.detail(props.tableCode)
    fields.value = (detail.fields || []).map((f: any) => f.field).filter((f: any) => !f.isSystem)
    forms.value = await layoutApi.listForms(props.tableCode)
    const list = await layoutApi.buttons(props.tableCode)
    topButtons.value = list.filter((b: any) => b.zone === 'TOP').map(normalize)
    rowButtons.value = list.filter((b: any) => b.zone === 'ROW').map(normalize)
  } finally {
    loading.value = false
  }
}

function openConfig(b: any) {
  configItem.value = b
  configVisible.value = true
}

function openCustom() {
  customForm.value = { label: '', zone: 'ROW', action: 'CREATE', formCode: forms.value[0]?.formCode || 'DEFAULT' }
  customVisible.value = true
}

function addCustom() {
  if (!customForm.value.label || !customForm.value.formCode) {
    ElMessage.warning('请填写按钮文字并选择关联表单')
    return
  }
  const item = normalize({
    key: 'c:' + crypto.randomUUID(),
    label: customForm.value.label,
    zone: customForm.value.zone,
    style: customForm.value.zone === 'ROW' ? 'link' : 'solid',
    color: 'primary',
    action: customForm.value.action,
    formCode: customForm.value.formCode
  })
  ;(customForm.value.zone === 'TOP' ? topButtons : rowButtons).value.push(item)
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
    await layoutApi.saveButtons(props.tableCode, all)
    if (!silent) ElMessage.success('按钮配置已保存')
  } finally {
    saving.value = false
  }
}

defineExpose({ saveButtons: save, openCustom, saving })

watch(() => props.tableCode, load)
onMounted(load)
</script>

<style scoped>
.panel-bar { display: flex; align-items: center; gap: 12px; margin-bottom: 10px; flex-wrap: wrap; }
.zone-title { font-weight: 600; font-size: 13px; margin-bottom: 8px; color: #303133; }
.palette-row { display: flex; flex-wrap: wrap; gap: 8px; min-height: 44px; background: #f5f7fa; border: 1px solid #dcdfe6; border-radius: 6px; padding: 8px; }
.pool-chip { display: flex; align-items: center; gap: 6px; background: #fff; border: 1px solid #e4e7ed; border-radius: 4px; padding: 6px 8px; font-size: 13px; cursor: grab; }
.pool-chip:hover { border-color: #409eff; color: #409eff; }
.zone-list { min-height: 90px; background: #f5f7fa; border: 1px dashed #dcdfe6; border-radius: 6px; padding: 8px; display: flex; flex-direction: row; flex-wrap: wrap; gap: 6px; }
.btn-chip { display: flex; align-items: center; gap: 6px; padding: 2px 4px; }
.drag-handle { cursor: move; color: #909399; }
.btn-remove { cursor: pointer; color: #f56c6c; }
.zone-empty { color: #909399; font-size: 12px; margin-top: 6px; }
</style>