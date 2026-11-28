<template>
  <div v-loading="loading">
    <div class="list-switcher">
      <span>列表设计</span>
      <el-select v-model="currentList" size="small" style="width: 180px" :loading="loading" @change="switchList">
        <el-option v-for="item in lists" :key="item.listCode" :label="item.listName" :value="item.listCode" />
      </el-select>
      <el-button size="small" @click="openNewList">新建列表</el-button>
      <el-button size="small" type="danger" plain :disabled="currentList === 'DEFAULT'" @click="removeList">删除列表</el-button>
    </div>

    <div v-if="!embedded" class="designer-toolbar">
      <div class="toolbar-left">
        <el-page-header @back="$router.push('/admin/tables')">
          <template #content>列表设计：{{ tableName }}</template>
        </el-page-header>
      </div>
      <div class="toolbar-right">
        <el-button size="small" type="primary" :loading="saving" @click="save">保存布局</el-button>
      </div>
    </div>

    <DesignerWorkspace>
      <template #left>
        <el-card class="pane query-palette-pane">
          <template #header>可用搜索字段</template>
          <div class="query-palette">
            <draggable :list="queryCandidates" :group="{ name: 'list-query-fields', pull: 'clone', put: false }"
                       :clone="cloneQueryField" item-key="fieldCode" class="query-palette-list"
                       :class="{ empty: !queryCandidates.length }">
              <template #item="{ element }">
                <div class="query-candidate" @click="addQuery(element)">
                  <el-icon><Plus /></el-icon>
                  <span class="field-name">{{ element.fieldName }}</span>
                  <el-tag size="small" type="info">{{ element.fieldCode }}</el-tag>
                </div>
              </template>
            </draggable>
            <el-empty v-if="!queryCandidates.length" description="字段已全部加入" :image-size="46" />
          </div>
        </el-card>
      </template>

      <el-card class="pane query-canvas-pane">
        <template #header>搜索框配置（拖拽排序；点击 X 移除）</template>
        <div class="query-canvas">
          <draggable v-model="queryItems" :group="{ name: 'list-query-fields' }" handle=".drag-handle"
                     item-key="fieldCode" class="query-list" :class="{ empty: !queryItems.length }"
                     @add="onQueryAdd" @remove="onQueryRemoved">
            <template #item="{ element }">
              <div class="query-card" :class="{ active: selectedQuery === element }" @click="selectQuery(element)">
                <el-icon class="drag-handle"><Rank /></el-icon>
                <div class="query-card-main">
                  <strong>{{ element.field.fieldName }}</strong>
                  <small>{{ element.field.fieldCode }}</small>
                </div>
                <el-tag size="small" type="info">{{ opLabel(element.queryOperator) }}</el-tag>
                <span class="query-summary">{{ queryDefaultSummary(element) }}</span>
                <el-icon class="query-remove" title="移除搜索项" @click.stop="removeQuery(element)"><Close /></el-icon>
              </div>
            </template>
          </draggable>
          <el-empty v-if="!queryItems.length" description="从左侧拖入或点击添加搜索字段" :image-size="52" />
        </div>
      </el-card>

      <template #right>
        <el-card class="pane query-property-pane">
          <template #header>搜索项属性</template>
          <el-form v-if="selectedQuery" label-width="80px" size="small">
            <el-form-item label="字段">{{ selectedQuery.field.fieldName }}</el-form-item>
            <el-form-item label="字段编码">{{ selectedQuery.field.fieldCode }}</el-form-item>
            <el-form-item label="操作符">
              <el-select v-model="selectedQuery.queryOperator" style="width: 100%">
                <el-option v-for="op in opsForType(selectedQuery.field.fieldType)" :key="op" :label="opLabel(op)" :value="op" />
              </el-select>
            </el-form-item>
            <template v-if="['IS_NULL', 'IS_NOT_NULL'].includes(selectedQuery.queryOperator)">
              <el-alert type="info" :closable="false" title="该操作符无需默认值" />
            </template>
            <template v-else-if="selectedQuery.queryOperator === 'BETWEEN'">
              <el-form-item label="默认起值"><el-input v-model="selectedQuery.defaultRange[0]" placeholder="留空不预设" /></el-form-item>
              <el-form-item label="默认止值"><el-input v-model="selectedQuery.defaultRange[1]" placeholder="留空不预设" /></el-form-item>
            </template>
            <el-form-item v-else :label="selectedQuery.queryOperator === 'IN' ? '默认多值' : '默认值'">
              <el-input v-model="selectedQuery.defaultRaw" :placeholder="selectedQuery.queryOperator === 'IN' ? '多值用逗号分隔' : '留空不预设'" />
            </el-form-item>
          </el-form>
          <el-empty v-else description="点击画布中的搜索项" :image-size="46" />
        </el-card>
      </template>
    </DesignerWorkspace>

    <DesignerWorkspace class="columns-workspace">
      <template #left>
        <el-card class="pane column-palette-pane">
          <template #header>列字段（拖入中间，拖回此处移除）</template>
          <div class="column-palette">
            <draggable :list="columnCandidates" :group="{ name: 'list-column-fields', pull: 'clone', put: true }"
                       :clone="cloneColumnField" item-key="fieldCode" class="column-palette-list"
                       :class="{ empty: !columnCandidates.length }">
              <template #item="{ element }">
                <div class="column-candidate" :class="{ active: selectedColumn?.fieldCode === element.fieldCode }"
                     @click="addColumn(element)">
                  <el-icon><Plus /></el-icon>
                  <span class="field-name">{{ element.fieldName }}</span>
                </div>
              </template>
            </draggable>
            <el-empty v-if="!columnCandidates.length" description="全部字段已加入" :image-size="46" />
          </div>
        </el-card>
      </template>

      <el-card class="pane column-canvas-pane">
        <template #header>列表列配置（拖拽排序；点击 X 移除）</template>
        <div class="column-scroll">
          <draggable v-model="columnItems" :group="{ name: 'list-column-fields' }" item-key="fieldCode"
                     handle=".drag-handle" class="column-list" :class="{ empty: !columnItems.length }"
                     @add="onColumnAdd" @remove="onColumnRemoved">
            <template #item="{ element }">
              <div class="column-card" :class="{ active: selectedColumn === element }" @click="selectedColumn = element">
                <el-icon class="drag-handle"><Rank /></el-icon>
                <div class="column-card-main">
                  <strong>{{ element.field.fieldName }}</strong>
                  <small>{{ element.field.fieldCode }}</small>
                </div>
                <span class="column-summary">{{ columnSummary(element) }}</span>
                <el-tag v-if="!element.visible" size="small" type="info">隐藏</el-tag>
                <el-tag v-else size="small" :type="element.sortable ? 'success' : 'info'">
                  {{ element.sortable ? '可排序' : '不可排序' }}
                </el-tag>
                <el-icon class="column-remove" title="移除列" @click.stop="removeColumn(element)"><Close /></el-icon>
              </div>
            </template>
          </draggable>
          <el-empty v-if="!columnItems.length" description="从左侧拖入或点击添加列字段" :image-size="52" />
        </div>
      </el-card>

      <template #right>
        <el-card class="pane column-property-pane">
          <template #header>列属性</template>
          <el-form v-if="selectedColumn" label-width="80px" size="small">
            <el-form-item label="字段">{{ selectedColumn.field.fieldName }}</el-form-item>
            <el-form-item label="字段编码">{{ selectedColumn.field.fieldCode }}</el-form-item>
            <el-form-item label="列宽">
              <el-input-number v-model="selectedColumn.width" :min="60" :max="600" :step="20" size="small"
                               controls-position="right" style="width: 100%" placeholder="自适应" />
            </el-form-item>
            <el-form-item label="对齐">
              <el-select v-model="selectedColumn.align" size="small" style="width: 100%">
                <el-option value="left" label="左对齐" />
                <el-option value="center" label="居中" />
                <el-option value="right" label="右对齐" />
              </el-select>
            </el-form-item>
            <el-form-item label="固定">
              <el-select v-model="selectedColumn.fixed" size="small" clearable style="width: 100%" placeholder="不固定">
                <el-option value="left" label="左固定" />
                <el-option value="right" label="右固定" />
              </el-select>
            </el-form-item>
            <el-form-item label="可排序"><el-switch v-model="selectedColumn.sortable" size="small" /></el-form-item>
            <el-form-item label="显示"><el-switch v-model="selectedColumn.visible" size="small" /></el-form-item>
          </el-form>
          <el-empty v-else description="点击画布中的列" :image-size="46" />
        </el-card>
      </template>
    </DesignerWorkspace>

    <section class="button-section">
      <ButtonConfigPanel ref="buttonPanelRef" :table-code="code" :list-code="currentList" hide-save />
    </section>

    <el-card class="pane settings-pane">
      <template #header>基础设置</template>
      <el-form :inline="true" label-width="90px" class="settings-form">
        <el-form-item label="每页条数">
          <el-select v-model="layout.pageSize" style="width: 140px">
            <el-option :value="10" label="10 条" />
            <el-option :value="20" label="20 条" />
            <el-option :value="50" label="50 条" />
            <el-option :value="100" label="100 条" />
          </el-select>
        </el-form-item>
        <el-form-item label="默认排序">
          <el-select v-model="sortField" style="width: 200px">
            <el-option-group label="业务字段">
              <el-option v-for="f in allFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
            </el-option-group>
            <el-option-group label="系统字段">
              <el-option v-for="f in sysFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
            </el-option-group>
          </el-select>
          <el-select v-model="sortDir" style="width: 100px; margin-left: 8px">
            <el-option value="ASC" label="升序" />
            <el-option value="DESC" label="降序" />
          </el-select>
        </el-form-item>
      </el-form>

      <el-divider />

      <div class="keyword-heading">
        <strong>关键词搜索字段</strong>
        <span>点击候选字段添加；已选字段可点击 X 移除</span>
      </div>
      <div class="keyword-selected">
        <el-tag v-for="code in layout.keywordFields" :key="code" type="primary" closable @close="removeKeyword(code)">
          {{ fieldName(code) }}
          <span class="keyword-code">{{ code }}</span>
        </el-tag>
        <span v-if="!layout.keywordFields.length" class="keyword-empty">暂未配置关键词字段</span>
      </div>
      <div class="keyword-candidates">
        <el-button v-for="field in keywordCandidates" :key="field.fieldCode" size="small" plain @click="addKeyword(field.fieldCode)">
          <el-icon><Plus /></el-icon>{{ field.fieldName }}
        </el-button>
        <span v-if="!keywordCandidates.length" class="keyword-empty">文本字段已全部加入</span>
      </div>
    </el-card>

    <el-dialog v-model="newListVisible" title="新建列表设计" width="440px">
      <el-form label-width="100px">
        <el-form-item label="列表编码" required>
          <el-input v-model="newList.listCode" placeholder="小写字母开头，仅含小写字母/数字/下划线" />
        </el-form-item>
        <el-form-item label="列表名称" required><el-input v-model="newList.listName" /></el-form-item>
        <el-form-item label="克隆来源">
          <el-select v-model="newList.sourceListCode" style="width: 100%">
            <el-option v-for="item in lists" :key="item.listCode" :label="item.listName" :value="item.listCode" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="newListVisible = false">取消</el-button>
        <el-button type="primary" :loading="creatingList" @click="createList">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import draggable from 'vuedraggable'
import { tableApi, layoutApi, QUERY_OPS, opsForType } from '@/api/meta'
import ButtonConfigPanel from '@/components/button/ButtonConfigPanel.vue'
import DesignerWorkspace from '@/components/designer/DesignerWorkspace.vue'

const route = useRoute()
const router = useRouter()
const code = computed(() => route.params.code as string)
const props = defineProps<{ embedded?: boolean }>()
const embedded = computed(() => !!props.embedded)
const loading = ref(false)
const saving = ref(false)
const tableName = ref('')
const allFields = ref<any[]>([])
const sysFields = ref<any[]>([])
const layout = ref<any>({ pageSize: 10, keywordFields: [] })
const columnItems = ref<any[]>([])
const queryItems = ref<any[]>([])
const selectedQuery = ref<any>(null)
const selectedColumn = ref<any>(null)
const buttonPanelRef = ref<any>(null)
const sortField = ref('update_time')
const sortDir = ref('DESC')
const lists = ref<any[]>([])
const currentList = ref('DEFAULT')
const newListVisible = ref(false)
const creatingList = ref(false)
const newList = ref<any>({ listCode: '', listName: '', sourceListCode: 'DEFAULT' })

const textFields = computed(() => allFields.value.filter(f => ['TEXT', 'TEXTAREA', 'SERIAL'].includes(f.fieldType)))
const selectableFields = computed(() => [...allFields.value, ...sysFields.value])
const queryCandidates = computed(() =>
  selectableFields.value.filter(f => !queryItems.value.some(q => q.fieldCode === f.fieldCode)))
const keywordCandidates = computed(() =>
  textFields.value.filter(field => !layout.value.keywordFields.includes(field.fieldCode)))
const columnCandidates = computed(() =>
  selectableFields.value.filter(field => !columnItems.value.some(item => item.fieldCode === field.fieldCode)))

function opLabel(op: string) {
  return QUERY_OPS.find(o => o.value === op)?.label || op
}

function fieldName(fieldCode: string) {
  return allFields.value.find(field => field.fieldCode === fieldCode)?.fieldName || fieldCode
}

function columnSummary(item: any) {
  const align = { left: '左对齐', center: '居中', right: '右对齐' }[item.align as 'left' | 'center' | 'right'] || '左对齐'
  const fixed = item.fixed === 'left' ? '左固定' : item.fixed === 'right' ? '右固定' : '不固定'
  return `${item.width || '自适应'} · ${align} · ${fixed}`
}

async function load() {
  loading.value = true
  try {
    const availableLists = await layoutApi.listLists(code.value)
    lists.value = availableLists
    const requested = String(route.query.list || 'DEFAULT')
    currentList.value = availableLists.some(item => item.listCode === requested) ? requested : 'DEFAULT'
    const detail = await tableApi.detail(code.value)
    tableName.value = detail.table.tableName
    const raw = (detail.fields || []).map((f: any) => f.field)
    allFields.value = raw.filter((f: any) => !f.isSystem)
    sysFields.value = raw.filter((f: any) => f.isSystem && f.fieldCode !== 'is_deleted')
    const l = await layoutApi.getList(code.value, currentList.value)
    layout.value = { ...l, keywordFields: l.keywordFields || [] }
    columnItems.value = [...l.items].sort((a: any, b: any) => a.sortNo - b.sortNo)
    queryItems.value = l.items.filter((i: any) => i.isQuery)
      .sort((a: any, b: any) => a.querySortNo - b.querySortNo)
      .map((i: any) => {
        let range = ['', '']
        let raw = ''
        if (i.defaultQueryValue) {
          try {
            const parsed = JSON.parse(i.defaultQueryValue)
            if (Array.isArray(parsed)) {
              if (i.queryOperator === 'BETWEEN') range = [String(parsed[0] ?? ''), String(parsed[1] ?? '')]
              else raw = parsed.join(',')
            } else {
              raw = String(parsed)
            }
          } catch {
            raw = String(i.defaultQueryValue)
          }
        }
        return { ...i, defaultRange: range, defaultRaw: raw }
      })
    if (l.defaultSort?.length) {
      sortField.value = l.defaultSort[0].fieldCode
      sortDir.value = l.defaultSort[0].dir
    }
    selectedQuery.value = null
    selectedColumn.value = null
  } finally {
    loading.value = false
  }
}

function buildQueryItem(field: any) {
  return {
    fieldCode: field.fieldCode, field,
    queryOperator: opsForType(field.fieldType)[0] || 'EQ',
    defaultRaw: '', defaultRange: ['', '']
  }
}

function cloneQueryField(field: any) {
  return buildQueryItem(field)
}

function addQuery(field: any) {
  if (queryItems.value.some((item: any) => item.fieldCode === field.fieldCode)) return
  const item = buildQueryItem(field)
  queryItems.value.push(item)
  selectQuery(item)
}

function selectQuery(item: any) {
  selectedQuery.value = item
}

function buildColumnItem(field: any) {
  return {
    fieldCode: field.fieldCode,
    field,
    sortNo: columnItems.value.length * 10,
    width: null,
    align: 'left',
    fixed: null,
    sortable: false,
    visible: true,
    isQuery: false,
    queryOperator: null,
    querySortNo: columnItems.value.length * 10,
    queryWidth: null,
    defaultQueryValue: null,
    displayFieldCode: null
  }
}

function cloneColumnField(field: any) {
  return buildColumnItem(field)
}

function addColumn(field: any) {
  if (columnItems.value.some(item => item.fieldCode === field.fieldCode)) return
  const item = buildColumnItem(field)
  columnItems.value.push(item)
  selectedColumn.value = item
}

function removeColumn(item: any) {
  const index = columnItems.value.findIndex(column => column === item)
  if (index >= 0) columnItems.value.splice(index, 1)
  if (selectedColumn.value === item) selectedColumn.value = null
}

function onColumnAdd(event: any) {
  selectedColumn.value = event.element
}

function onColumnRemoved(event: any) {
  if (selectedColumn.value === event.element) selectedColumn.value = null
}

function removeQuery(item: any) {
  const index = queryItems.value.findIndex((query: any) => query === item)
  if (index >= 0) queryItems.value.splice(index, 1)
  if (selectedQuery.value === item) selectedQuery.value = null
}

function onQueryAdd(event: any) {
  selectQuery(event.element)
}

function onQueryRemoved(event: any) {
  if (selectedQuery.value === event.element) selectedQuery.value = null
}

function queryDefaultSummary(item: any) {
  if (['IS_NULL', 'IS_NOT_NULL'].includes(item.queryOperator)) return '无需值'
  if (item.queryOperator === 'BETWEEN') {
    return item.defaultRange[0] || item.defaultRange[1]
      ? `${item.defaultRange[0] || '…'} ~ ${item.defaultRange[1] || '…'}` : '未设置'
  }
  return item.defaultRaw === '' || item.defaultRaw == null ? '未设置' : String(item.defaultRaw)
}

function addKeyword(fieldCode: string) {
  if (!layout.value.keywordFields.includes(fieldCode)) layout.value.keywordFields.push(fieldCode)
}

function removeKeyword(fieldCode: string) {
  layout.value.keywordFields = layout.value.keywordFields.filter((code: string) => code !== fieldCode)
}

async function save() {
  saving.value = true
  try {
    const queryMap = new Map(queryItems.value.map((q, idx) => [q.fieldCode, { ...q, querySortNo: idx * 10 }]))
    const items = columnItems.value.map((c, idx) => {
      const q = queryMap.get(c.fieldCode)
      let defaultValue: string | null = null
      if (q) {
        if (q.queryOperator === 'BETWEEN') {
          defaultValue = (q.defaultRange[0] || q.defaultRange[1])
            ? JSON.stringify([q.defaultRange[0] || '', q.defaultRange[1] || '']) : null
        } else if (q.queryOperator === 'IN') {
          const arr = String(q.defaultRaw || '').split(/[,，]/).map(s => s.trim()).filter(Boolean)
          defaultValue = arr.length ? JSON.stringify(arr) : null
        } else if (!['IS_NULL', 'IS_NOT_NULL'].includes(q.queryOperator)) {
          defaultValue = q.defaultRaw === '' ? null : q.defaultRaw
        }
      }
      return {
        ...c,
        sortNo: idx * 10,
        isQuery: !!q,
        queryOperator: q?.queryOperator || null,
        querySortNo: q?.querySortNo ?? idx * 10,
        queryWidth: null,
        defaultQueryValue: defaultValue
      }
    })
    await layoutApi.saveList(code.value, {
      listName: layout.value.listName,
      pageSize: layout.value.pageSize,
      keywordFields: layout.value.keywordFields,
      defaultSort: [{ fieldCode: sortField.value, dir: sortDir.value }],
      items
    }, currentList.value)
    await buttonPanelRef.value?.saveButtons(true)
    ElMessage.success('布局与按钮配置已保存')
  } finally {
    saving.value = false
  }
}

async function switchList() {
  await router.replace({ query: { ...route.query, list: currentList.value } })
  await load()
}

function openNewList() {
  newList.value = { listCode: '', listName: '', sourceListCode: currentList.value }
  newListVisible.value = true
}

async function createList() {
  if (!newList.value.listCode || !newList.value.listName) {
    ElMessage.warning('请填写列表编码和名称')
    return
  }
  creatingList.value = true
  try {
    await layoutApi.createList(code.value, newList.value)
    currentList.value = newList.value.listCode
    newListVisible.value = false
    ElMessage.success('列表已创建，并已复制来源列表配置')
    await router.replace({ query: { ...route.query, list: currentList.value } })
    await load()
  } finally {
    creatingList.value = false
  }
}

async function removeList() {
  if (currentList.value === 'DEFAULT') return
  await ElMessageBox.confirm(`确认删除列表「${lists.value.find(item => item.listCode === currentList.value)?.listName}」？`, '删除列表', { type: 'warning' })
  await layoutApi.deleteList(code.value, currentList.value)
  currentList.value = 'DEFAULT'
  ElMessage.success('列表已删除')
  await router.replace({ query: { ...route.query, list: 'DEFAULT' } })
  await load()
}

defineExpose({ save, saving })

onMounted(load)
watch(code, load)
watch(() => route.query.list, value => {
  if (value && value !== currentList.value) load()
})
</script>

<style scoped>
.list-switcher { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; }
.list-switcher > span { color: #606266; font-size: 13px; font-weight: 600; }
.designer-toolbar { position: sticky; top: 0; z-index: 20; display: flex; align-items: flex-start; gap: 12px; background: #f5f7fa; padding: 10px 0; }
.toolbar-left { flex: 1; display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.toolbar-right { display: flex; gap: 8px; margin-left: auto; flex-shrink: 0; }
.pane { min-height: 420px; }
.query-canvas-pane,
.column-canvas-pane { min-height: 390px; }
.columns-workspace,
.button-section,
.settings-pane { margin-top: 12px; }
.query-palette,
.column-palette { min-height: 140px; max-height: 480px; overflow-y: auto; }
.query-palette-list { min-height: 120px; }
.column-palette-list { min-height: 120px; }
.query-candidate,
.column-candidate { display: flex; align-items: center; gap: 7px; margin-bottom: 7px; padding: 8px; border: 1px dashed #dcdfe6; border-radius: 5px; background: #fff; font-size: 13px; cursor: pointer; }
.query-candidate:hover,
.column-candidate:hover { border-color: #409eff; color: #409eff; }
.column-candidate.active { border-color: #409eff; background: #ecf5ff; }
.field-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.query-canvas { min-height: 120px; }
.query-list { max-height: 430px; overflow-y: auto; }
.query-list.empty { border: 1px dashed #dcdfe6; border-radius: 6px; }
.query-card,
.column-card { display: flex; align-items: center; gap: 6px; margin-bottom: 6px; padding: 7px; border: 1px solid #ebeef5; border-radius: 5px; background: #fff; cursor: pointer; font-size: 12px; }
.query-card.active,
.column-card.active { border-color: #409eff; box-shadow: 0 0 0 1px #409eff inset; }
.query-card .drag-handle,
.column-card .drag-handle { width: 16px; flex: none; }
.query-card-main,
.column-card-main { display: flex; flex: 1; min-width: 80px; flex-direction: column; }
.query-card-main small,
.column-card-main small { color: #909399; font-size: 10px; }
.query-summary,
.column-summary { max-width: 160px; overflow: hidden; color: #606266; font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.query-remove,
.column-remove { flex: none; padding: 3px; border-radius: 50%; color: #f56c6c; cursor: pointer; }
.column-list { max-height: 430px; overflow-y: auto; }
.column-list.empty { border: 1px dashed #dcdfe6; border-radius: 6px; }
.settings-pane { min-height: 0; }
.settings-form :deep(.el-form-item) { margin-right: 24px; margin-bottom: 8px; }
.keyword-heading { display: flex; align-items: baseline; gap: 12px; margin-bottom: 10px; }
.keyword-heading span { color: #909399; font-size: 12px; }
.keyword-selected { display: flex; flex-wrap: wrap; gap: 8px; min-height: 32px; }
.keyword-code { margin-left: 6px; color: #909399; font-size: 11px; }
.keyword-candidates { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 12px; }
.keyword-candidates .el-button { margin-left: 0; }
.keyword-empty { color: #909399; font-size: 12px; line-height: 32px; }
.drag-handle { cursor: move; color: #909399; }
@media (max-width: 1200px) {
  .query-summary,
  .column-summary { display: none; }
}
</style>
