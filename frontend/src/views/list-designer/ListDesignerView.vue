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
        <template #header>
          <div class="query-canvas-header">
            <span>搜索框配置</span>
            <div class="search-columns-control">
              <span>展示列数</span>
              <el-select v-model="layout.searchColumns" size="small" style="width: 92px">
                <el-option v-for="columns in 4" :key="columns" :value="columns" :label="`${columns} 列`" />
              </el-select>
            </div>
          </div>
        </template>
        <div class="query-canvas">
          <draggable v-model="queryItems" :group="{ name: 'list-query-fields' }" handle=".drag-handle"
                     item-key="fieldCode" class="query-list" :class="{ empty: !queryItems.length, compact: layout.searchColumns > 2 }"
                     :style="{ gridTemplateColumns: searchGridColumns(layout.searchColumns) }"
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
                <el-option v-for="op in queryOperatorOptions(selectedQuery)" :key="op" :label="opLabel(op)" :value="op" />
              </el-select>
            </el-form-item>
            <el-form-item v-if="selectedQuery.field.fieldType === 'RELATION'" label="关联字段" required>
              <el-select v-model="selectedQuery.relationFieldCode" style="width: 100%" placeholder="选择被关联表的搜索字段">
                <el-option v-for="field in relationFields" :key="field.fieldCode"
                           :label="`${field.fieldName}（${field.fieldCode}）`" :value="field.fieldCode" />
              </el-select>
            </el-form-item>
            <template v-if="isTimeQueryField(selectedQuery) && ['BETWEEN', 'EQ'].includes(selectedQuery.queryOperator)">
              <el-form-item label="默认条件">
                <el-select v-model="selectedQuery.defaultPreset" style="width: 100%" placeholder="不预设">
                  <el-option v-for="option in timePresetOptions(selectedQuery.queryOperator)" :key="option.value"
                             :label="option.label" :value="option.value" />
                </el-select>
              </el-form-item>
              <el-form-item v-if="selectedQuery.defaultPreset === 'RELATIVE'" label="时间偏移">
                <div class="time-offset-control">
                  <el-input-number v-model="selectedQuery.defaultAmount" :min="1" :max="999" controls-position="right" />
                  <el-select v-model="selectedQuery.defaultUnit">
                    <el-option v-for="unit in TIME_UNIT_OPTIONS" :key="unit.value" :label="unit.label" :value="unit.value" />
                  </el-select>
                </div>
              </el-form-item>
              <template v-if="selectedQuery.defaultPreset === 'FIXED'">
                <el-form-item v-if="selectedQuery.queryOperator === 'BETWEEN'" label="默认起值" :error="selectedQueryDefaultError">
                  <el-input v-model="selectedQuery.defaultRange[0]" placeholder="留空不预设" />
                </el-form-item>
                <el-form-item v-if="selectedQuery.queryOperator === 'BETWEEN'" label="默认止值" :error="selectedQueryDefaultError">
                  <el-input v-model="selectedQuery.defaultRange[1]" placeholder="留空不预设" />
                </el-form-item>
                <el-form-item v-else label="默认值" :error="selectedQueryDefaultError">
                  <el-input v-model="selectedQuery.defaultRaw" placeholder="留空不预设" />
                </el-form-item>
              </template>
              <el-alert v-else-if="!selectedQuery.defaultPreset" type="info" :closable="false" title="未设置默认条件" />
            </template>
            <template v-else-if="['IS_NULL', 'IS_NOT_NULL'].includes(selectedQuery.queryOperator)">
              <el-alert type="info" :closable="false" title="该操作符无需默认值" />
            </template>
            <template v-else-if="selectedQuery.queryOperator === 'BETWEEN'">
              <el-form-item label="默认起值" :error="selectedQueryDefaultError"><el-input v-model="selectedQuery.defaultRange[0]" placeholder="留空不预设" /></el-form-item>
              <el-form-item label="默认止值" :error="selectedQueryDefaultError"><el-input v-model="selectedQuery.defaultRange[1]" placeholder="留空不预设" /></el-form-item>
            </template>
            <el-form-item v-else-if="selectedQuery.field.fieldType === 'RELATION'" :label="selectedQuery.queryOperator === 'IN' ? '默认多值' : '默认值'" :error="selectedQueryDefaultError">
              <el-select
                v-if="selectedQuery.queryOperator === 'IN'"
                v-model="selectedQuery.defaultRelationValues"
                style="width: 100%"
                multiple filterable remote allow-create default-first-option clearable
                :loading="relationOptionsLoading"
                :remote-method="searchRelationDataOptions"
                placeholder="选择被关联表数据或手动输入"
              >
                <el-option v-for="option in relationSelectOptions" :key="option.value" :label="option.label" :value="option.value" />
              </el-select>
              <el-select
                v-else
                v-model="selectedQuery.defaultRaw"
                style="width: 100%"
                filterable remote allow-create default-first-option clearable
                :loading="relationOptionsLoading"
                :remote-method="searchRelationDataOptions"
                placeholder="选择被关联表数据或手动输入"
              >
                <el-option v-for="option in relationSelectOptions" :key="option.value" :label="option.label" :value="option.value" />
              </el-select>
            </el-form-item>
            <el-form-item v-else-if="selectedQuery.field.fieldType !== 'ENUM'" :label="selectedQuery.queryOperator === 'IN' ? '默认多值' : '默认值'" :error="selectedQueryDefaultError">
              <el-input v-model="selectedQuery.defaultRaw" :placeholder="selectedQuery.queryOperator === 'IN' ? '多值用逗号分隔' : '留空不预设'" />
            </el-form-item>
            <template v-if="selectedQuery.field.fieldType === 'ENUM'">
              <el-divider content-position="left">可选字典值</el-divider>
              <el-checkbox-group v-if="selectedQuery.queryOperator === 'IN'" v-model="selectedQuery.defaultDictValues" class="dict-options">
                <el-checkbox v-for="item in dictionaryItems" :key="item.itemCode" :value="item.itemCode">
                  {{ item.itemName }} <span class="dict-code">{{ item.itemCode }}</span>
                  <el-tag v-if="item.status !== 1" size="small" type="info" style="margin-left: 6px">已禁用</el-tag>
                </el-checkbox>
              </el-checkbox-group>
              <el-radio-group v-else v-model="selectedQuery.defaultRaw" class="dict-options">
                <el-radio v-for="item in dictionaryItems" :key="item.itemCode" :value="item.itemCode">
                  {{ item.itemName }} <span class="dict-code">{{ item.itemCode }}</span>
                  <el-tag v-if="item.status !== 1" size="small" type="info" style="margin-left: 6px">已禁用</el-tag>
                </el-radio>
              </el-radio-group>
              <el-button v-if="selectedQuery.queryOperator !== 'IN' && selectedQuery.defaultRaw" link type="primary" @click="selectedQuery.defaultRaw = ''">清除默认值</el-button>
              <el-empty v-if="!dictionaryItems.length" description="该字段未绑定字典或暂无字典值" :image-size="40" />
            </template>
          </el-form>
          <el-empty v-else description="点击画布中的搜索项" :image-size="46" />
        </el-card>
      </template>
    </DesignerWorkspace>

    <DesignerWorkspace class="columns-workspace">
      <template #left>
        <el-card class="pane column-palette-pane">
          <template #header>列字段树</template>
          <div class="column-palette column-tree">
            <div v-for="group in columnGroups" :key="group.key" class="column-tree-group">
              <button type="button" class="column-tree-parent" @click="toggleColumnGroup(group.key)">
                <el-icon><ArrowRight v-if="!isColumnGroupExpanded(group.key)" /><ArrowDown v-else /></el-icon>
                <span class="field-name">{{ group.tableName }}</span>
                <small>{{ group.tableCode }}</small>
                <span class="column-tree-count">{{ group.availableCount }}/{{ group.totalCount }}</span>
              </button>
              <draggable
                v-if="isColumnGroupExpanded(group.key)"
                :list="group.fields"
                :group="{ name: 'list-column-fields', pull: 'clone', put: true }"
                :clone="cloneColumnField"
                item-key="columnKey"
                class="column-tree-children"
                :class="{ empty: !group.fields.length }"
              >
                <template #item="{ element }">
                  <div class="column-candidate" :class="{ active: selectedColumn?.columnKey === element.columnKey }"
                       @click="addColumn(element)">
                    <el-icon><Plus /></el-icon>
                    <span class="field-name">{{ element.fieldName }}</span>
                    <small>{{ element.fieldCode }}</small>
                  </div>
                </template>
              </draggable>
              <div v-else-if="!group.availableCount" class="column-tree-empty">该表字段已全部加入</div>
            </div>
            <el-empty v-if="!columnGroups.length" description="暂无可配置字段" :image-size="46" />
          </div>
        </el-card>
      </template>

      <el-card class="pane column-canvas-pane">
        <template #header>列表列配置</template>
        <div class="column-scroll">
          <draggable v-model="columnItems" :group="{ name: 'list-column-fields' }" item-key="columnKey"
                     handle=".drag-handle" class="column-list" :class="{ empty: !columnItems.length }"
                     @add="onColumnAdd" @remove="onColumnRemoved">
            <template #item="{ element }">
              <div class="column-card" :class="{ active: selectedColumn?.columnKey === element.columnKey }" @click="selectedColumn = element">
                <el-icon class="drag-handle"><Rank /></el-icon>
                <div class="column-card-main">
                  <strong>{{ element.field.fieldName }}</strong>
                  <small>{{ element.relationId ? `${element.tableCode} · ${element.field.fieldCode}` : element.field.fieldCode }}</small>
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
            <el-form-item v-if="selectedColumn.relationId" label="所属表">{{ selectedColumn.tableName }}（{{ selectedColumn.tableCode }}）</el-form-item>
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
            <el-form-item label="可排序">
              <el-switch v-model="selectedColumn.sortable" size="small" :disabled="!!selectedColumn.relationId" />
              <span v-if="selectedColumn.relationId" class="column-sort-hint">关联列仅支持展示</span>
            </el-form-item>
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
      <el-form :inline="true" label-width="120px" class="settings-form">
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
        <el-form-item label="默认展开搜索栏">
          <el-switch v-model="layout.defaultSearchExpanded" size="small" />
        </el-form-item>
        <el-form-item label="关键词搜索">
          <el-switch v-model="layout.keywordSearchEnabled" size="small" />
        </el-form-item>
      </el-form>

      <template v-if="layout.keywordSearchEnabled">
        <el-divider />

        <div class="keyword-heading"><strong>候选字段</strong></div>
        <div class="keyword-candidates">
          <el-button v-for="field in keywordCandidates" :key="field.fieldCode" size="small" plain @click="addKeyword(field.fieldCode)">
            <el-icon><Plus /></el-icon>{{ field.fieldName }}
          </el-button>
          <span v-if="!keywordCandidates.length" class="keyword-empty">暂无候选字段</span>
        </div>

        <div class="keyword-heading keyword-selected-heading"><strong>已配置字段</strong></div>
        <div class="keyword-selected">
          <el-tag v-for="code in layout.keywordFields" :key="code" type="primary" closable @close="removeKeyword(code)">
            {{ fieldName(code) }}
            <span class="keyword-code">{{ code }}</span>
          </el-tag>
          <span v-if="!layout.keywordFields.length" class="keyword-empty">暂无已配置字段</span>
        </div>
      </template>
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
import { tableApi, layoutApi, dictApi, dataApi, QUERY_OPS, opsForType } from '@/api/meta'
import ButtonConfigPanel from '@/components/button/ButtonConfigPanel.vue'
import DesignerWorkspace from '@/components/designer/DesignerWorkspace.vue'
import { isTimeQueryDefault, type TimeUnit } from '@/components/dynamic/timeQueryDefaults'
import { buildDesignerQueryItem, normalizeSearchColumns, searchGridColumns, withQueryFieldRelation } from '@/components/dynamic/queryState'
import { validateSearchDefault } from '@/components/dynamic/searchDefaultValidation'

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
const fieldGroups = ref<any[]>([])
const expandedColumnGroups = ref<Set<string>>(new Set())
const layout = ref<any>({
  pageSize: 10,
  keywordSearchEnabled: false,
  keywordFields: [],
  defaultSearchExpanded: false,
  searchColumns: 2
})
const columnItems = ref<any[]>([])
const queryItems = ref<any[]>([])
const selectedQuery = ref<any>(null)
const selectedColumn = ref<any>(null)
const dictionaryItems = ref<any[]>([])
const relationFields = ref<any[]>([])
const relationFieldCache = ref<Record<string, any[]>>({})
const relationDataOptions = ref<any[]>([])
const relationOptionsLoading = ref(false)
let relationOptionsRequestId = 0
let relationOptionsTimer: ReturnType<typeof setTimeout> | undefined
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
  selectableFields.value.filter(f => isSearchableField(f) && !queryItems.value.some(q => q.fieldCode === f.fieldCode)))
const keywordCandidates = computed(() =>
  textFields.value.filter(field => !layout.value.keywordFields.includes(field.fieldCode)))
const columnGroups = computed(() => {
  const used = new Set(columnItems.value.map(columnKey))
  return fieldGroups.value.map(group => {
    const fields = group.fields.filter((field: any) => !used.has(field.columnKey))
    return { ...group, fields, availableCount: fields.length, totalCount: group.fields.length }
  })
})
const selectedQueryDefaultError = computed(() => validateSearchDefault(selectedQuery.value, relationFields.value))
const relationSelectOptions = computed(() => {
  const query = selectedQuery.value
  if (query?.field?.fieldType !== 'RELATION') return []
  const selectedValues = query.queryOperator === 'IN'
    ? query.defaultRelationValues
    : query.defaultRaw == null || query.defaultRaw === '' ? [] : [query.defaultRaw]
  const options = new Map<string, { value: string; label: string }>()
  for (const option of relationDataOptions.value) {
    options.set(option.value, option)
  }
  for (const value of selectedValues) {
    const normalized = String(value)
    if (normalized && !options.has(normalized)) options.set(normalized, { value: normalized, label: normalized })
  }
  return [...options.values()]
})

const TIME_UNIT_OPTIONS: Array<{ value: TimeUnit; label: string }> = [
  { value: 'DAY', label: '天' },
  { value: 'WEEK', label: '周' },
  { value: 'MONTH', label: '月' },
  { value: 'YEAR', label: '年' }
]

function isSearchableField(field: any) {
  return !['FILE', 'IMAGE'].includes(field?.fieldType)
}

function isTimeQueryField(item: any) {
  return ['DATE', 'DATETIME'].includes(item?.field?.fieldType)
}

function timePresetOptions(operator: string) {
  const options = operator === 'BETWEEN'
    ? [
        { value: 'THIS_WEEK', label: '当周' },
        { value: 'CURRENT_MONTH', label: '当月' },
        { value: 'CURRENT_YEAR', label: '当年' }
      ]
    : [{ value: 'TODAY', label: '今天' }]
  return [
    { value: '', label: '不预设' },
    ...options,
    { value: 'RELATIVE', label: '自定义' },
    { value: 'FIXED', label: '固定值' }
  ]
}

function relationFieldsFor(query: any) {
  const targetCode = query?.field?.relation?.targetTableCode
  return targetCode ? relationFieldCache.value[targetCode] || [] : []
}

function selectedRelationField(query: any) {
  return relationFieldsFor(query).find(field => field.fieldCode === query?.relationFieldCode)
}

function relationOptionConditions(field: any, keyword: string) {
  const value = String(keyword || '').trim()
  if (!value) return []
  const textLike = ['TEXT', 'TEXTAREA', 'SERIAL', 'ENUM', 'RELATION'].includes(field.fieldType)
  if (!textLike && field.fieldType === 'NUMBER' && !/^[+-]?(?:\d+\.?\d*|\.\d+)$/.test(value)) return null
  return [{ fieldCode: field.fieldCode, op: textLike ? 'LIKE' : 'EQ', value }]
}

async function loadRelationDataOptions(keyword = '') {
  const query = selectedQuery.value
  const field = selectedRelationField(query)
  const targetCode = query?.field?.relation?.targetTableCode
  if (!field || !targetCode) {
    relationOptionsRequestId += 1
    relationDataOptions.value = []
    relationOptionsLoading.value = false
    return
  }
  const conditions = relationOptionConditions(field, keyword)
  if (!conditions) {
    relationOptionsRequestId += 1
    relationOptionsLoading.value = false
    return
  }
  const requestId = ++relationOptionsRequestId
  relationOptionsLoading.value = true
  try {
    const result = await dataApi.query(targetCode, { conditions, page: 1, size: 50 })
    if (requestId !== relationOptionsRequestId || selectedQuery.value !== query) return
    const values = new Set<string>()
    relationDataOptions.value = (result.records || []).flatMap((record: any) => {
      const value = record[field.fieldCode]
      if (value == null || value === '') return []
      const normalized = String(value)
      if (values.has(normalized)) return []
      values.add(normalized)
      return [{ value: normalized, label: normalized }]
    })
  } catch {
    if (requestId === relationOptionsRequestId && selectedQuery.value === query) relationDataOptions.value = []
  } finally {
    if (requestId === relationOptionsRequestId) relationOptionsLoading.value = false
  }
}

function searchRelationDataOptions(keyword: string) {
  clearTimeout(relationOptionsTimer)
  relationOptionsTimer = setTimeout(() => { void loadRelationDataOptions(keyword) }, 250)
}

function relationOperatorOptions(fieldType: string) {
  const options = ['TEXT', 'TEXTAREA', 'SERIAL', 'ENUM', 'RELATION'].includes(fieldType)
    ? ['LIKE', 'EQ', 'NE', 'IN', 'IS_NULL', 'IS_NOT_NULL']
    : ['NUMBER', 'DATE', 'DATETIME', 'TIME'].includes(fieldType)
      ? ['EQ', 'NE', 'IN', 'IS_NULL', 'IS_NOT_NULL']
      : ['IS_NULL', 'IS_NOT_NULL']
  return options.filter(op => QUERY_OPS.some(option => option.value === op))
}

function queryOperatorOptions(query: any) {
  return query?.field?.fieldType === 'RELATION'
    ? relationOperatorOptions(selectedRelationField(query)?.fieldType || 'RELATION')
    : opsForType(query.field.fieldType)
}

function ensureRelationOperator(query: any) {
  if (query?.field?.fieldType !== 'RELATION') return
  const options = queryOperatorOptions(query)
  if (!options.includes(query.queryOperator)) query.queryOperator = options[0]
}

function opLabel(op: string) {
  return QUERY_OPS.find(o => o.value === op)?.label || op
}

function fieldName(fieldCode: string) {
  return allFields.value.find(field => field.fieldCode === fieldCode)?.fieldName || fieldCode
}

function columnKey(field: any): string {
  return field.relationId ? `${field.relationId}:${field.fieldCode}` : field.fieldCode
}

function isColumnGroupExpanded(key: string) {
  return expandedColumnGroups.value.has(key)
}

function toggleColumnGroup(key: string) {
  const expanded = new Set(expandedColumnGroups.value)
  if (expanded.has(key)) expanded.delete(key)
  else expanded.add(key)
  expandedColumnGroups.value = expanded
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
    const raw = (detail.fields || []).map(withQueryFieldRelation)
    allFields.value = raw.filter((f: any) => !f.isSystem)
    sysFields.value = raw.filter((f: any) => f.isSystem && f.fieldCode !== 'is_deleted')
    fieldGroups.value = [{
      key: detail.table.tableCode,
      tableCode: detail.table.tableCode,
      tableName: detail.table.tableName,
      relationId: null,
      fields: selectableFields.value.map(field => ({
        ...field, tableCode: detail.table.tableCode, tableName: detail.table.tableName,
        relationId: null, columnKey: field.fieldCode
      }))
    }]
    const relations = await tableApi.relations(code.value)
    const relatedGroups = await Promise.all(relations
      .filter((relation: any) => relation.relationType === 'ONE_TO_ONE')
      .map(async (relation: any) => {
        const related = await tableApi.detail(relation.relatedTableCode)
        return {
          key: relation.id,
          tableCode: related.table.tableCode,
          tableName: related.table.tableName,
          relationId: relation.id,
          fields: (related.fields || []).filter((item: any) => !item.tableRelationManaged)
            .map(withQueryFieldRelation)
            .filter((field: any) => Number(field.status) === 1 && field.fieldCode !== 'is_deleted')
            .map((field: any) => ({
              ...field, tableCode: related.table.tableCode, tableName: related.table.tableName,
              relationId: relation.id, columnKey: `${relation.id}:${field.fieldCode}`
            }))
        }
      }))
    fieldGroups.value.push(...relatedGroups)
    expandedColumnGroups.value = new Set([detail.table.tableCode])
    const l = await layoutApi.getList(code.value, currentList.value)
    layout.value = {
      ...l,
      keywordSearchEnabled: l.keywordSearchEnabled === true,
      keywordFields: l.keywordFields || [],
      defaultSearchExpanded: l.defaultSearchExpanded === true,
      searchColumns: normalizeSearchColumns(l.searchColumns)
    }
    columnItems.value = [...l.items].sort((a: any, b: any) => a.sortNo - b.sortNo)
      .map((item: any) => ({ ...item, columnKey: columnKey(item) }))
    const queryFields = new Map<string, any>(raw.map((field: any) => [field.fieldCode, field]))
    queryItems.value = l.items.filter((i: any) => i.isQuery && isSearchableField(i.field))
      .sort((a: any, b: any) => a.querySortNo - b.querySortNo)
      .map((item: any) => normalizeLoadedQuery({
        ...item,
        field: { ...item.field, serial: queryFields.get(item.fieldCode)?.serial || item.field?.serial || null }
      }))
    const relationTargets = [...new Set(queryItems.value
      .map((query: any) => query.field?.relation?.targetTableCode)
      .filter(Boolean))]
    await Promise.all(relationTargets.map(async targetCode => {
      if (relationFieldCache.value[targetCode]) return
      const target = await tableApi.detail(targetCode)
      relationFieldCache.value = {
        ...relationFieldCache.value,
        [targetCode]: (target.fields || []).map(withQueryFieldRelation)
          .filter((field: any) => field.fieldCode !== 'is_deleted' && isSearchableField(field))
      }
    }))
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

function normalizeLoadedQuery(item: any) {
  const query: any = {
    ...item,
    defaultRaw: '',
    defaultRange: ['', ''],
    defaultDictValues: [],
    defaultRelationValues: [],
    defaultPreset: '',
    defaultAmount: 1,
    defaultUnit: 'DAY'
  }
  if (item.field?.fieldType === 'RELATION' && !item.relationFieldCode) {
    query.relationFieldCode = item.relation?.displayFieldCodes?.[0] || item.relation?.targetFieldCode || ''
  }
  if (!item.defaultQueryValue) return query
  try {
    const parsed = JSON.parse(item.defaultQueryValue)
    if (isTimeQueryDefault(parsed)) {
      const supported = item.queryOperator === 'BETWEEN'
        ? ['THIS_WEEK', 'CURRENT_MONTH', 'CURRENT_YEAR', 'RELATIVE'].includes(parsed.preset)
        : item.queryOperator === 'EQ' && ['TODAY', 'RELATIVE'].includes(parsed.preset)
      if (supported && isTimeQueryField(query)) {
        query.defaultPreset = parsed.preset
        query.defaultAmount = Number(parsed.amount) || 1
        query.defaultUnit = TIME_UNIT_OPTIONS.some(unit => unit.value === parsed.unit) ? parsed.unit : 'DAY'
      }
    } else if (Array.isArray(parsed)) {
      if (item.queryOperator === 'BETWEEN') {
        query.defaultRange = [String(parsed[0] ?? ''), String(parsed[1] ?? '')]
        if (isTimeQueryField(query)) query.defaultPreset = 'FIXED'
      } else {
        query.defaultRaw = parsed.map(String).join(',')
        if (item.field?.fieldType === 'ENUM') query.defaultDictValues = parsed.map(String)
        if (item.field?.fieldType === 'RELATION') query.defaultRelationValues = parsed.map(String)
      }
    } else {
      query.defaultRaw = String(parsed)
      if (isTimeQueryField(query) && item.queryOperator === 'EQ') query.defaultPreset = 'FIXED'
    }
  } catch {
    query.defaultRaw = String(item.defaultQueryValue)
    if (isTimeQueryField(query) && item.queryOperator === 'EQ') query.defaultPreset = 'FIXED'
  }
  return query
}

function buildQueryItem(field: any) {
  return buildDesignerQueryItem(field, opsForType(field.fieldType)[0] || 'EQ')
}

function cloneQueryField(field: any) {
  return buildQueryItem(field)
}

function addQuery(field: any) {
  if (!isSearchableField(field) || queryItems.value.some((item: any) => item.fieldCode === field.fieldCode)) return
  const item = buildQueryItem(field)
  queryItems.value.push(item)
  selectQuery(item)
}

function selectQuery(item: any) {
  selectedQuery.value = item
}

function buildColumnItem(field: any) {
  const relationId = field.relationId || null
  return {
    columnKey: columnKey(field),
    fieldCode: field.fieldCode,
    field,
    tableCode: field.tableCode || code.value,
    tableName: field.tableName || tableName.value,
    relationId,
    sortNo: columnItems.value.length * 10,
    width: null,
    align: 'left',
    fixed: null,
    sortable: !relationId,
    visible: true,
    isQuery: false,
    queryOperator: null,
    querySortNo: columnItems.value.length * 10,
    queryWidth: null,
    relationFieldCode: null,
    defaultQueryValue: null
  }
}

function cloneColumnField(field: any) {
  return buildColumnItem(field)
}

function addColumn(field: any) {
  const key = columnKey(field)
  if (columnItems.value.some(item => columnKey(item) === key)) return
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
  if (isTimeQueryField(item) && ['BETWEEN', 'EQ'].includes(item.queryOperator)) {
    if (item.defaultPreset === 'RELATIVE') {
      const unit = TIME_UNIT_OPTIONS.find(option => option.value === item.defaultUnit)?.label || '天'
      return item.queryOperator === 'BETWEEN' ? `最近 ${item.defaultAmount} ${unit}` : `${item.defaultAmount} ${unit}前`
    }
    if (item.defaultPreset && item.defaultPreset !== 'FIXED') {
      return timePresetOptions(item.queryOperator).find(option => option.value === item.defaultPreset)?.label || '未设置'
    }
    if (item.defaultPreset !== 'FIXED') return '未设置'
  }
  if (item.queryOperator === 'BETWEEN') {
    return item.defaultRange[0] || item.defaultRange[1]
      ? `${item.defaultRange[0] || '…'} ~ ${item.defaultRange[1] || '…'}` : '未设置'
  }
  if (item.field.fieldType === 'RELATION' && item.queryOperator === 'IN') {
    return item.defaultRelationValues.length ? item.defaultRelationValues.join(', ') : '未设置'
  }
  return item.defaultRaw === '' || item.defaultRaw == null ? '未设置' : String(item.defaultRaw)
}

function addKeyword(fieldCode: string) {
  if (!layout.value.keywordFields.includes(fieldCode)) layout.value.keywordFields.push(fieldCode)
}

function removeKeyword(fieldCode: string) {
  layout.value.keywordFields = layout.value.keywordFields.filter((code: string) => code !== fieldCode)
}

function queryDefaultValue(q: any): string | null {
  if (isTimeQueryField(q) && ['BETWEEN', 'EQ'].includes(q.queryOperator)
    && q.defaultPreset && q.defaultPreset !== 'FIXED') {
    return JSON.stringify(q.defaultPreset === 'RELATIVE'
      ? { preset: 'RELATIVE', amount: q.defaultAmount || 1, unit: q.defaultUnit || 'DAY' }
      : { preset: q.defaultPreset })
  }
  if (q.queryOperator === 'BETWEEN') {
    return (q.defaultRange[0] || q.defaultRange[1])
      ? JSON.stringify([q.defaultRange[0] || '', q.defaultRange[1] || '']) : null
  }
  if (q.queryOperator === 'IN') {
    const arr = q.field.fieldType === 'ENUM'
      ? q.defaultDictValues.filter(Boolean)
      : q.field.fieldType === 'RELATION'
        ? q.defaultRelationValues.filter(Boolean)
        : String(q.defaultRaw || '').split(/[,，]/).map(s => s.trim()).filter(Boolean)
    return arr.length ? JSON.stringify(arr) : null
  }
  if (['IS_NULL', 'IS_NOT_NULL'].includes(q.queryOperator)) return null
  return q.defaultRaw === '' ? null : q.defaultRaw
}

function queryConfig(q: any, queryIndex: number) {
  return {
    isQuery: true,
    queryOperator: q.queryOperator,
    querySortNo: queryIndex * 10,
    queryWidth: null,
    relationFieldCode: q.field.fieldType === 'RELATION' ? q.relationFieldCode || null : null,
    defaultQueryValue: queryDefaultValue(q)
  }
}

async function save() {
  const invalid = queryItems.value.find(query => validateSearchDefault(query, relationFieldsFor(query)))
  if (invalid) {
    selectedQuery.value = invalid
    ElMessage.warning(validateSearchDefault(invalid, relationFieldsFor(invalid)) || '默认值校验失败')
    return
  }
  saving.value = true
  try {
    const queryMap = new Map(queryItems.value.map((q, idx) => [q.fieldCode, { query: q, index: idx }]))
    const items = columnItems.value.map((c, idx) => {
      const entry = c.relationId ? null : queryMap.get(c.fieldCode)
      return {
        ...c,
        sortNo: idx * 10,
        ...(entry ? queryConfig(entry.query, entry.index) : {
          isQuery: false, queryOperator: null, relationFieldCode: null, defaultQueryValue: null
        })
      }
    })
    const columnFields = new Set(columnItems.value
      .filter((item: any) => !item.relationId)
      .map(item => item.fieldCode))
    queryItems.value.forEach((q, idx) => {
      if (columnFields.has(q.fieldCode)) return
      items.push({
        ...buildColumnItem(q.field),
        ...queryConfig(q, idx),
        sortNo: (columnItems.value.length + idx) * 10,
        visible: false
      })
    })
    await layoutApi.saveList(code.value, {
      listName: layout.value.listName,
      pageSize: layout.value.pageSize,
      keywordSearchEnabled: layout.value.keywordSearchEnabled === true,
      keywordFields: layout.value.keywordFields,
      defaultSearchExpanded: layout.value.defaultSearchExpanded === true,
      searchColumns: layout.value.searchColumns,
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

watch(selectedQuery, async (query, _previous, onCleanup) => {
  relationOptionsRequestId += 1
  clearTimeout(relationOptionsTimer)
  relationOptionsLoading.value = false
  dictionaryItems.value = []
  relationFields.value = []
  relationDataOptions.value = []
  if (!query) return
  let active = true
  onCleanup(() => {
    active = false
    relationOptionsRequestId += 1
    clearTimeout(relationOptionsTimer)
  })
  if (query.field.fieldType === 'ENUM') {
    const dictCode = parseFieldConfig(query.field).dictCode
    if (!dictCode) return
    try {
      const items = await dictApi.items(dictCode)
      if (active) dictionaryItems.value = items
    } catch {
      if (active) dictionaryItems.value = []
    }
  } else if (query.field.fieldType === 'RELATION') {
    const targetCode = query.field.relation?.targetTableCode
    if (!targetCode) return
    try {
      const detail = await tableApi.detail(targetCode)
      if (active) {
        relationFields.value = (detail.fields || []).map(withQueryFieldRelation)
          .filter((field: any) => field.fieldCode !== 'is_deleted' && isSearchableField(field))
        relationFieldCache.value = { ...relationFieldCache.value, [targetCode]: relationFields.value }
        ensureRelationOperator(query)
        void loadRelationDataOptions()
      }
    } catch {
      if (active) relationFields.value = []
    }
  }
})

watch(() => selectedQuery.value?.relationFieldCode, () => {
  const query = selectedQuery.value
  relationOptionsRequestId += 1
  relationOptionsLoading.value = false
  clearTimeout(relationOptionsTimer)
  relationDataOptions.value = []
  ensureRelationOperator(query)
  if (selectedRelationField(query)) void loadRelationDataOptions()
})

watch(
  () => ({ query: selectedQuery.value, operator: selectedQuery.value?.queryOperator }),
  ({ query, operator }, { query: previousQuery, operator: previousOperator }) => {
    if (query?.field?.fieldType === 'RELATION' && query === previousQuery) {
      if (operator === 'IN' && previousOperator !== 'IN') {
        if (query.defaultRaw !== query.defaultRelationValues.join(',')) {
          query.defaultRelationValues = String(query.defaultRaw || '').split(/[,，]/).map(value => value.trim()).filter(Boolean)
        }
      } else if (operator !== 'IN' && previousOperator === 'IN') {
        query.defaultRaw = query.defaultRelationValues.join(',')
      }
    }
    if (!query || !isTimeQueryField(query) || !['BETWEEN', 'EQ'].includes(operator)) return
    if (!timePresetOptions(operator).some(option => option.value === query.defaultPreset)) query.defaultPreset = ''
  }
)

function parseFieldConfig(field: any) {
  try { return JSON.parse(field.config || '{}') } catch { return {} }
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
.query-candidate { display: flex; align-items: center; gap: 7px; margin-bottom: 7px; padding: 8px; border: 1px dashed #dcdfe6; border-radius: 5px; background: #fff; font-size: 13px; cursor: pointer; }
.query-candidate:hover { border-color: #409eff; color: #409eff; }
.column-tree-group { margin-bottom: 6px; border: 1px solid #ebeef5; border-radius: 6px; background: #fff; }
.column-tree-parent { display: flex; align-items: center; gap: 6px; width: 100%; padding: 8px; border: 0; border-radius: 6px; background: #f8fafc; color: #303133; font: inherit; font-size: 12px; text-align: left; cursor: pointer; }
.column-tree-parent:hover { background: #ecf5ff; }
.column-tree-parent .el-icon { flex: none; color: #909399; font-size: 12px; }
.column-tree-parent small { max-width: 42%; overflow: hidden; color: #909399; font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.column-tree-count { flex: none; margin-left: auto; padding: 1px 5px; border-radius: 8px; background: #e9eef5; color: #606266; font-size: 10px; }
.column-tree-children { min-height: 34px; margin: 2px 6px 6px 15px; padding-left: 9px; border-left: 1px solid #dcdfe6; }
.column-tree-children.empty { display: flex; align-items: center; justify-content: center; min-height: 52px; border: 1px dashed #dcdfe6; border-radius: 5px; }
.column-tree-children.empty::after { content: '拖回此处移除列'; color: #a8abb2; font-size: 11px; }
.column-candidate { display: flex; align-items: center; gap: 5px; margin: 4px 0; padding: 6px; border: 1px dashed #dcdfe6; border-radius: 5px; background: #fff; font-size: 12px; cursor: pointer; }
.column-candidate .el-icon { flex: none; color: #909399; font-size: 12px; }
.column-candidate small { max-width: 45%; overflow: hidden; color: #909399; font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.column-candidate:hover { border-color: #409eff; color: #409eff; }
.column-candidate.active { border-color: #409eff; background: #ecf5ff; }
.column-tree-empty { padding: 0 8px 8px; color: #a8abb2; font-size: 11px; text-align: center; }
.column-sort-hint { margin-left: 8px; color: #909399; font-size: 11px; }
.field-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.query-canvas { min-height: 120px; }
.query-canvas-header { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.search-columns-control { display: flex; align-items: center; gap: 6px; color: #606266; font-size: 12px; font-weight: 400; }
.query-list { display: grid; align-items: stretch; gap: 8px; max-height: 430px; overflow-y: auto; }
.query-list.empty { min-height: 120px; border: 1px dashed #dcdfe6; border-radius: 6px; }
.query-card,
.column-card { display: flex; align-items: center; gap: 6px; margin-bottom: 6px; padding: 7px; border: 1px solid #ebeef5; border-radius: 5px; background: #fff; cursor: pointer; font-size: 12px; }
.query-card { min-width: 0; margin-bottom: 0; padding: 6px; }
.query-card .el-tag { flex: none; }
.query-list.compact .query-summary,
.query-list.compact .query-card-main small { display: none; }
.query-card.active,
.column-card.active { border-color: #409eff; box-shadow: 0 0 0 1px #409eff inset; }
.query-card .drag-handle,
.column-card .drag-handle { width: 16px; flex: none; }
.query-card-main,
.column-card-main { display: flex; flex: 1; min-width: 80px; flex-direction: column; }
.query-card-main { min-width: 0; }
.query-card-main strong,
.query-card-main small { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.query-card-main small,
.column-card-main small { color: #909399; font-size: 10px; }
.query-summary,
.column-summary { max-width: 160px; overflow: hidden; color: #606266; font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.query-remove,
.column-remove { flex: none; padding: 3px; border-radius: 50%; color: #f56c6c; cursor: pointer; }
.dict-options { display: flex; flex-direction: column; align-items: stretch; gap: 2px; }
.dict-code { margin-left: 6px; color: #909399; font-size: 11px; }
.column-list { max-height: 430px; overflow-y: auto; }
.column-list.empty { border: 1px dashed #dcdfe6; border-radius: 6px; }
.settings-pane { min-height: 0; }
.settings-form :deep(.el-form-item) { margin-right: 24px; margin-bottom: 8px; }
.keyword-heading { margin-bottom: 8px; }
.keyword-selected-heading { margin-top: 16px; }
.keyword-selected { display: flex; flex-wrap: wrap; gap: 8px; min-height: 32px; }
.keyword-code { margin-left: 6px; color: #909399; font-size: 11px; }
.keyword-candidates { display: flex; flex-wrap: wrap; gap: 8px; }
.keyword-candidates .el-button { margin-left: 0; }
.keyword-empty { color: #909399; font-size: 12px; line-height: 32px; }
.time-offset-control { display: flex; width: 100%; min-width: 0; gap: 6px; }
.time-offset-control .el-input-number { flex: 1; min-width: 0; }
.time-offset-control .el-select { flex: none; width: 76px; }
.drag-handle { cursor: move; color: #909399; }
@media (max-width: 1200px) {
  .query-summary,
  .column-summary { display: none; }
}
</style>
