<template>
  <div v-loading="loading">
    <div class="designer-toolbar">
      <el-page-header @back="$router.push('/admin/tables')" style="flex: 1">
        <template #content>列表设计：{{ tableName }}</template>
      </el-page-header>
      <el-button size="small" type="primary" :loading="saving" @click="save">保存布局</el-button>
    </div>

    <el-card style="margin-top: 12px">
      <template #header>基础设置</template>
      <el-form inline>
        <el-form-item label="每页条数">
          <el-select v-model="layout.pageSize" style="width: 100px">
            <el-option :value="20" label="20" />
            <el-option :value="50" label="50" />
            <el-option :value="100" label="100" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词搜索字段">
          <el-select v-model="layout.keywordFields" multiple style="width: 320px">
            <el-option v-for="f in textFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
          </el-select>
        </el-form-item>
      </el-form>
      <el-form inline>
        <el-form-item label="默认排序">
          <el-select v-model="sortField" style="width: 160px">
            <el-option v-for="f in allFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
          </el-select>
          <el-select v-model="sortDir" style="width: 100px; margin-left: 8px">
            <el-option value="ASC" label="升序" />
            <el-option value="DESC" label="降序" />
          </el-select>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card style="margin-top: 12px">
      <template #header>列表列配置（拖拽排序）</template>
      <div class="col-header">
        <span style="width: 30px"></span>
        <span style="width: 160px">字段</span>
        <span style="width: 100px">列宽</span>
        <span style="width: 100px">对齐</span>
        <span style="width: 100px">固定</span>
        <span style="width: 80px">可排序</span>
        <span style="width: 80px">显示</span>
        <span style="width: 80px">可查询</span>
        <span style="width: 130px">查询操作符</span>
        <span style="flex: 1">查询默认值</span>
      </div>
      <draggable v-model="layout.items" item-key="fieldCode" handle=".drag-handle">
        <template #item="{ element }">
          <div class="col-row">
            <el-icon class="drag-handle"><Rank /></el-icon>
            <span style="width: 160px">{{ element.field.fieldName }}<br /><small style="color: #909399">{{ element.fieldCode }}</small></span>
            <el-input-number v-model="element.width" :min="60" :max="600" :step="20" size="small" style="width: 100px" controls-position="right" />
            <el-select v-model="element.align" size="small" style="width: 100px">
              <el-option value="left" label="左对齐" />
              <el-option value="center" label="居中" />
              <el-option value="right" label="右对齐" />
            </el-select>
            <el-select v-model="element.fixed" size="small" clearable style="width: 100px">
              <el-option value="left" label="左固定" />
              <el-option value="right" label="右固定" />
            </el-select>
            <el-switch v-model="element.sortable" size="small" style="width: 80px" />
            <el-switch v-model="element.visible" size="small" style="width: 80px" />
            <el-switch v-model="element.isQuery" size="small" style="width: 80px" />
            <el-select v-model="element.queryOperator" size="small" style="width: 130px" :disabled="!element.isQuery">
              <el-option v-for="op in opsForType(element.field.fieldType)" :key="op" :label="opLabel(op)" :value="op" />
            </el-select>
            <el-input v-model="element.defaultQueryValue" size="small" :disabled="!element.isQuery" placeholder="JSON 值" style="flex: 1" />
          </div>
        </template>
      </draggable>
    </el-card>

    <el-card style="margin-top: 12px">
      <template #header>操作按钮配置（默认全部不启用；从待选区拖入启用区才显示，可重排与改名）</template>
      <el-tabs v-model="btnTab">
        <el-tab-pane label="列表头按钮" name="top">
          <div class="zone-title">待选按钮</div>
          <draggable :list="paletteTop" :group="{ name: 'btn-top', pull: 'clone', put: false }" :clone="cloneItem"
                     item-key="uid" class="palette-row">
            <template #item="{ element }">
              <div class="btn-chip pool-chip">
                <el-icon><Rank /></el-icon>{{ element.label }}
              </div>
            </template>
          </draggable>
          <div class="zone-title" style="margin-top: 12px">已启用（列表头）</div>
          <draggable v-model="topButtons" :group="{ name: 'btn-top' }" item-key="uid" class="zone-list">
            <template #item="{ element, index }">
              <div class="btn-chip">
                <el-icon class="drag-handle"><Rank /></el-icon>
                <el-button size="small"
                           :type="element.key === 'create' ? 'primary' : element.key === 'delete' ? 'danger' : 'default'"
                           @click="rename(element)">{{ element.label }}</el-button>
                <el-icon class="btn-remove" @click="topButtons.splice(index, 1)"><Close /></el-icon>
              </div>
            </template>
          </draggable>
          <div v-if="!topButtons.length" class="zone-empty">从上方拖入按钮启用</div>
        </el-tab-pane>
        <el-tab-pane label="列表行按钮" name="row">
          <div class="zone-title">待选按钮</div>
          <draggable :list="paletteRow" :group="{ name: 'btn-row', pull: 'clone', put: false }" :clone="cloneItem"
                     item-key="uid" class="palette-row">
            <template #item="{ element }">
              <div class="btn-chip pool-chip">
                <el-icon><Rank /></el-icon>{{ element.label }}
              </div>
            </template>
          </draggable>
          <div class="zone-title" style="margin-top: 12px">已启用（列表行）</div>
          <draggable v-model="rowButtons" :group="{ name: 'btn-row' }" item-key="uid" class="zone-list">
            <template #item="{ element, index }">
              <div class="btn-chip">
                <el-icon class="drag-handle"><Rank /></el-icon>
                <el-button size="small" link :type="element.key === 'delete' ? 'danger' : 'primary'"
                           @click="rename(element)">{{ element.label }}</el-button>
                <el-icon class="btn-remove" @click="rowButtons.splice(index, 1)"><Close /></el-icon>
              </div>
            </template>
          </draggable>
          <div v-if="!rowButtons.length" class="zone-empty">从上方拖入按钮启用</div>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import draggable from 'vuedraggable'
import { tableApi, layoutApi, QUERY_OPS, opsForType } from '@/api/meta'

const route = useRoute()
const code = computed(() => route.params.code as string)
const loading = ref(false)
const saving = ref(false)
const tableName = ref('')
const allFields = ref<any[]>([])
const layout = ref<any>({ pageSize: 20, keywordFields: [], items: [], buttonConfig: { top: [], row: [] } })
const sortField = ref('create_time')
const sortDir = ref('DESC')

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

const topButtons = ref<any[]>([])
const rowButtons = ref<any[]>([])
const btnTab = ref('top')

function cloneItem(el: any) {
  return { key: el.key, label: el.label, uid: `${el.key}-${Date.now()}-${Math.round(Math.random() * 1e6)}` }
}

async function rename(b: any) {
  try {
    const { value } = await ElMessageBox.prompt('按钮文字', '改名', {
      inputValue: b.label, confirmButtonText: '确定', cancelButtonText: '取消'
    })
    if (value) b.label = value
  } catch { /* 取消 */ }
}

const textFields = computed(() => allFields.value.filter(f => ['TEXT', 'TEXTAREA', 'SERIAL'].includes(f.fieldType)))

function opLabel(op: string) {
  return QUERY_OPS.find(o => o.value === op)?.label || op
}

async function load() {
  loading.value = true
  try {
    const detail = await tableApi.detail(code.value)
    tableName.value = detail.table.tableName
    allFields.value = (detail.fields || []).map((f: any) => f.field).filter((f: any) => !f.isSystem)
    const l = await layoutApi.getList(code.value)
    layout.value = l
    topButtons.value = (l.buttonConfig?.top || []).map((b: any) => ({ ...b, uid: b.uid || `${b.key}-${Math.random()}` }))
    rowButtons.value = (l.buttonConfig?.row || []).map((b: any) => ({ ...b, uid: b.uid || `${b.key}-${Math.random()}` }))
    if (l.defaultSort?.length) {
      sortField.value = l.defaultSort[0].fieldCode
      sortDir.value = l.defaultSort[0].dir
    }
  } finally {
    loading.value = false
  }
}

async function save() {
  saving.value = true
  try {
    await layoutApi.saveList(code.value, {
      pageSize: layout.value.pageSize,
      keywordFields: layout.value.keywordFields,
      defaultSort: [{ fieldCode: sortField.value, dir: sortDir.value }],
      buttonConfig: {
        top: topButtons.value.map(({ uid, ...b }) => b),
        row: rowButtons.value.map(({ uid, ...b }) => b)
      },
      items: layout.value.items.map((i: any, idx: number) => ({ ...i, sortNo: idx * 10, querySortNo: idx * 10 }))
    })
    ElMessage.success('列表布局已保存')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.designer-toolbar { position: sticky; top: -16px; z-index: 20; display: flex; align-items: center; gap: 12px; background: #f5f7fa; padding: 10px 0; margin: -16px 0 0; }
.col-header, .col-row { display: flex; align-items: center; gap: 8px; padding: 6px 4px; font-size: 13px; }
.col-header { font-weight: 600; border-bottom: 1px solid #ebeef5; color: #606266; }
.col-row { border-bottom: 1px solid #f2f6fc; }
.drag-handle { cursor: move; color: #909399; }
.zone-title { font-weight: 600; font-size: 13px; margin-bottom: 8px; color: #303133; }
.palette-row { display: flex; flex-wrap: wrap; gap: 8px; min-height: 44px; background: #f5f7fa; border: 1px solid #dcdfe6; border-radius: 6px; padding: 8px; }
.zone-list { min-height: 60px; background: #f5f7fa; border: 1px dashed #dcdfe6; border-radius: 6px; padding: 8px; display: flex; flex-direction: row; flex-wrap: wrap; gap: 6px; }
.btn-chip { display: flex; align-items: center; gap: 6px; padding: 2px 4px; font-size: 13px; }
.pool-chip { cursor: grab; }
.pool-chip:hover { border-color: #409eff; color: #409eff; }
.btn-remove { cursor: pointer; color: #f56c6c; margin-left: auto; }
.zone-empty { color: #909399; font-size: 12px; margin-top: 6px; }
</style>