<template>
  <div v-loading="loading">
    <div class="designer-toolbar">
      <span style="font-weight: 600">按钮管理</span>
      <el-select v-model="tableCode" style="width: 240px" placeholder="选择数据表" @change="load">
        <el-option v-for="t in tables" :key="t.tableCode" :label="`${t.tableName}（${t.tableCode}）`" :value="t.tableCode" />
      </el-select>
      <el-button size="small" type="primary" :loading="saving" :disabled="!tableCode" @click="save">保存按钮配置</el-button>
    </div>

    <template v-if="tableCode">
      <el-card style="margin-top: 12px">
        <template #header>
          <div class="card-header">
            <span>顶部按钮（列表头）</span>
            <div>
              <el-select v-model="addTopKey" size="small" style="width: 140px" placeholder="添加系统按钮">
                <el-option v-for="p in paletteTop" :key="p.key" :label="p.label" :value="p.key" />
              </el-select>
              <el-button size="small" @click="addSystem('TOP')">添加</el-button>
              <el-button size="small" type="primary" plain @click="openCustom('TOP')">新建自定义按钮</el-button>
            </div>
          </div>
        </template>
        <draggable v-model="topButtons" group="btnmgr-top" item-key="uid" handle=".drag-handle">
          <template #item="{ element, index }">
            <div class="btn-row">
              <el-icon class="drag-handle"><Rank /></el-icon>
              <el-input v-model="element.label" size="small" style="width: 110px" />
              <el-select v-model="element.style" size="small" style="width: 90px">
                <el-option v-for="s in STYLES" :key="s.value" :label="s.label" :value="s.value" />
              </el-select>
              <el-select v-model="element.color" size="small" style="width: 90px">
                <el-option v-for="c in COLORS" :key="c.value" :label="c.label" :value="c.value" />
              </el-select>
              <el-button size="small" :type="btnType(element)" :plain="element.style === 'plain'"
                         :link="element.style === 'link'" :text="element.style === 'text'"
                         :round="element.style === 'round'">{{ element.label }}</el-button>
              <template v-if="element.key.startsWith('c:')">
                <el-tag size="small" type="success">{{ element.action === 'CREATE' ? '新增' : '修改' }}</el-tag>
                <el-select v-model="element.formCode" size="small" style="width: 130px">
                  <el-option v-for="f in forms" :key="f.formCode" :label="f.formName" :value="f.formCode" />
                </el-select>
              </template>
              <el-icon class="btn-remove" @click="topButtons.splice(index, 1)"><Close /></el-icon>
            </div>
          </template>
        </draggable>
        <el-empty v-if="!topButtons.length" description="未配置顶部按钮" :image-size="50" />
      </el-card>

      <el-card style="margin-top: 12px">
        <template #header>
          <div class="card-header">
            <span>行按钮（列表行，可配启用条件）</span>
            <div>
              <el-select v-model="addRowKey" size="small" style="width: 140px" placeholder="添加系统按钮">
                <el-option v-for="p in paletteRow" :key="p.key" :label="p.label" :value="p.key" />
              </el-select>
              <el-button size="small" @click="addSystem('ROW')">添加</el-button>
              <el-button size="small" type="primary" plain @click="openCustom('ROW')">新建自定义按钮</el-button>
            </div>
          </div>
        </template>
        <draggable v-model="rowButtons" group="btnmgr-row" item-key="uid" handle=".drag-handle">
          <template #item="{ element, index }">
            <div class="btn-row">
              <el-icon class="drag-handle"><Rank /></el-icon>
              <el-input v-model="element.label" size="small" style="width: 110px" />
              <el-select v-model="element.style" size="small" style="width: 90px">
                <el-option v-for="s in STYLES" :key="s.value" :label="s.label" :value="s.value" />
              </el-select>
              <el-select v-model="element.color" size="small" style="width: 90px">
                <el-option v-for="c in COLORS" :key="c.value" :label="c.label" :value="c.value" />
              </el-select>
              <el-button size="small" :type="btnType(element)" :plain="element.style === 'plain'"
                         :link="element.style === 'link'" :text="element.style === 'text'"
                         :round="element.style === 'round'">{{ element.label }}</el-button>
              <template v-if="element.key.startsWith('c:')">
                <el-tag size="small" type="success">{{ element.action === 'CREATE' ? '新增' : '修改' }}</el-tag>
                <el-select v-model="element.formCode" size="small" style="width: 130px">
                  <el-option v-for="f in forms" :key="f.formCode" :label="f.formName" :value="f.formCode" />
                </el-select>
              </template>
              <div class="cond-box">
                <el-select v-model="element.enableWhen.fieldCode" size="small" clearable placeholder="启用条件字段" style="width: 130px">
                  <el-option v-for="f in fields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
                </el-select>
                <template v-if="element.enableWhen.fieldCode">
                  <el-select v-model="element.enableWhen.op" size="small" style="width: 100px">
                    <el-option v-for="o in OPS" :key="o.value" :label="o.label" :value="o.value" />
                  </el-select>
                  <el-input v-if="!['IS_NULL', 'IS_NOT_NULL'].includes(element.enableWhen.op)"
                            v-model="element.enableWhen.value" size="small" style="width: 100px" placeholder="值" />
                </template>
              </div>
              <el-icon class="btn-remove" @click="rowButtons.splice(index, 1)"><Close /></el-icon>
            </div>
          </template>
        </draggable>
        <el-empty v-if="!rowButtons.length" description="未配置行按钮" :image-size="50" />
        <div style="margin-top: 8px; color: #909399; font-size: 12px">
          启用条件：满足条件时按钮可用，否则禁用；不配置则始终可用。
        </div>
      </el-card>
    </template>

    <el-dialog v-model="customVisible" title="新建自定义按钮" width="480px">
      <el-form label-width="90px">
        <el-form-item label="按钮文字" required>
          <el-input v-model="customForm.label" />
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
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import draggable from 'vuedraggable'
import { tableApi, layoutApi } from '@/api/meta'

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
]
const paletteRow = [
  { key: 'detail', label: '详情' },
  { key: 'edit', label: '修改' },
  { key: 'delete', label: '删除' }
]

const tables = ref<any[]>([])
const tableCode = ref('')
const fields = ref<any[]>([])
const forms = ref<any[]>([])
const loading = ref(false)
const saving = ref(false)
const topButtons = ref<any[]>([])
const rowButtons = ref<any[]>([])
const addTopKey = ref('')
const addRowKey = ref('')
const customVisible = ref(false)
const customZone = ref('TOP')
const customForm = ref<any>({})

function btnType(b: any) {
  return b.color === 'default' ? undefined : b.color
}

function normalize(b: any) {
  return { ...b, uid: b.uid || `${b.key}-${Math.random()}`, enableWhen: b.enableWhen || {} }
}

async function load() {
  if (!tableCode.value) return
  loading.value = true
  try {
    const detail = await tableApi.detail(tableCode.value)
    fields.value = (detail.fields || []).map((f: any) => f.field).filter((f: any) => !f.isSystem)
    forms.value = await layoutApi.listForms(tableCode.value)
    const list = await layoutApi.buttons(tableCode.value)
    topButtons.value = list.filter((b: any) => b.zone === 'TOP').map(normalize)
    rowButtons.value = list.filter((b: any) => b.zone === 'ROW').map(normalize)
  } finally {
    loading.value = false
  }
}

function addSystem(zone: string) {
  const key = zone === 'TOP' ? addTopKey.value : addRowKey.value
  if (!key) return
  const p = (zone === 'TOP' ? paletteTop : paletteRow).find(x => x.key === key)
  const item = normalize({
    key, label: p?.label || key, zone,
    style: zone === 'ROW' ? 'link' : 'solid',
    color: key === 'delete' ? 'danger' : key === 'create' ? 'primary' : 'default'
  })
  ;(zone === 'TOP' ? topButtons : rowButtons).value.push(item)
  if (zone === 'TOP') addTopKey.value = ''
  else addRowKey.value = ''
}

function openCustom(zone: string) {
  customZone.value = zone
  customForm.value = { label: '', action: 'CREATE', formCode: forms.value[0]?.formCode || 'DEFAULT' }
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
    zone: customZone.value,
    style: customZone.value === 'ROW' ? 'link' : 'solid',
    color: 'primary',
    action: customForm.value.action,
    formCode: customForm.value.formCode
  })
  ;(customZone.value === 'TOP' ? topButtons : rowButtons).value.push(item)
  customVisible.value = false
}

async function save() {
  saving.value = true
  try {
    const all = [
      ...topButtons.value.map(b => ({ ...b, zone: 'TOP' })),
      ...rowButtons.value.map(b => ({ ...b, zone: 'ROW' }))
    ].map(({ uid, enableWhen, ...b }) => ({
      ...b,
      enableWhen: enableWhen?.fieldCode ? enableWhen : null
    }))
    await layoutApi.saveButtons(tableCode.value, all)
    ElMessage.success('按钮配置已保存')
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  tables.value = await tableApi.list()
})
</script>

<style scoped>
.designer-toolbar { position: sticky; top: -16px; z-index: 20; display: flex; align-items: center; gap: 12px; background: #f5f7fa; padding: 10px 0; margin: -16px 0 0; }
.card-header { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
.btn-row { display: flex; align-items: center; gap: 8px; padding: 6px 4px; border-bottom: 1px solid #f2f6fc; flex-wrap: wrap; }
.drag-handle { cursor: move; color: #909399; }
.btn-remove { cursor: pointer; color: #f56c6c; margin-left: auto; }
.cond-box { display: flex; align-items: center; gap: 6px; }
</style>