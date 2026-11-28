<template>
  <div v-loading="loading">
    <div class="detail-toolbar" :class="{ embedded }">
      <span class="toolbar-title">详情设计：{{ tableName }}</span>
      <el-select v-model="currentDetail" size="small" style="width: 170px" placeholder="选择详情" @change="load">
        <el-option v-for="item in details" :key="item.detailCode" :label="item.detailName" :value="item.detailCode" />
      </el-select>
      <el-button size="small" @click="newDetailVisible = true">新建详情</el-button>
      <el-button size="small" type="danger" plain :disabled="currentDetail === 'DEFAULT'" @click="removeDetail">删除详情</el-button>
      <span class="toolbar-label">每行展示</span>
      <el-radio-group v-model="columns" size="small">
        <el-radio-button v-for="n in 7" :key="n" :value="n">{{ n }} 列</el-radio-button>
      </el-radio-group>
      <div v-if="!hideActions" class="toolbar-actions">
        <el-button size="small" @click="previewVisible = true">预览</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="save">保存详情布局</el-button>
      </div>
    </div>

    <DesignerWorkspace>
      <template #left>
        <el-card class="pane palette-pane">
          <template #header>可用配置</template>
          <el-tabs v-model="paletteTab" class="palette-tabs">
            <el-tab-pane label="展示字段" name="fields">
              <div v-for="section in fieldPaletteSections" :key="section.key" class="palette-section">
                <div class="palette-section-title">{{ section.title }}</div>
                <draggable :list="section.items" :group="{ name: 'detail-fields', pull: 'clone', put: true }"
                           :clone="cloneDisplayField" item-key="itemKey" class="field-palette">
                  <template #item="{ element }">
                    <div class="available-field" @click="addDisplayField(element)">
                      <el-icon><Plus /></el-icon>
                      <span class="field-name">{{ element.fieldName }}</span>
                      <el-tag size="small" type="info">{{ fieldTypeLabel(element.fieldType) }}</el-tag>
                    </div>
                  </template>
                </draggable>
              </div>
              <el-empty v-if="!fieldPaletteSections.length" description="字段已全部加入" :image-size="46" />
            </el-tab-pane>
            <el-tab-pane label="关联列表" name="relations">
              <div class="palette-hint">关联列表直接使用目标表的列表列、搜索、分页和按钮配置。</div>
              <div v-for="section in relationListCandidates" :key="section.key" class="palette-section">
                <div class="palette-section-title">{{ section.title }}</div>
                <draggable :list="section.items" :group="{ name: 'detail-relation-lists', pull: 'clone', put: true }"
                           :clone="cloneRelationList" item-key="relationId" class="field-palette"
                           @add="onRelationCandidateDrop">
                  <template #item="{ element }">
                    <div class="available-field relation-candidate" @click="addRelationList(element)">
                      <el-icon><Plus /></el-icon>
                      <span class="field-name">{{ element.title }}</span>
                      <el-tag size="small" type="info">{{ element.relatedTableCode }}</el-tag>
                    </div>
                  </template>
                </draggable>
              </div>
              <el-empty v-if="!relationListCandidates.length" description="没有可添加的关联列表" :image-size="46" />
            </el-tab-pane>
          </el-tabs>
        </el-card>
      </template>

      <div class="designer-main">
        <el-card v-for="(group, index) in groups" :key="index" class="pane group-pane"
                 :class="{ active: activeGroupIndex === index }" @click="activeGroupIndex = index">
          <template #header>
            <div class="group-header">
              <el-input v-model="group.title" size="small" class="group-title-input" placeholder="分组名称" />
              <span class="muted">{{ group.items.length }} 个字段</span>
              <el-tag size="small" type="success">{{ group.relationLists.length }} 个关联列表</el-tag>
              <el-button size="small" type="danger" link :disabled="groups.length === 1" @click="removeGroup(index)">删除分组</el-button>
            </div>
          </template>
          <div class="canvas-dropzone">
            <draggable v-model="group.items" :group="{ name: 'detail-fields' }" handle=".drag-handle"
                       item-key="itemKey" class="detail-grid designer-grid"
                       :class="{ empty: !group.items.length }"
                       :style="{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }"
                       @change="onFieldCanvasChange">
              <template #item="{ element }">
                <div class="detail-canvas-cell"
                     :style="{ width: (fieldSpan(element) / columns * 100) + '%' }">
                  <DetailField
                    :field="element"
                    :label="element.label || element.fieldName"
                    :value="sampleValue(element)"
                    :span="fieldSpan(element)"
                    :columns="columns"
                    :selected="selectedItem === element"
                    designer
                    @select="selectItem(element)"
                    @remove="removeDisplayField(group, element)"
                  />
                </div>
              </template>
            </draggable>
            <el-empty v-if="!group.items.length" class="canvas-empty"
                      description="从左侧拖入当前表或关联展示字段" :image-size="52" />
          </div>
          <div class="group-relation-heading">
            <strong>关联列表</strong>
            <span>从左侧拖入；拖回左侧移除。未配置的关联列表不会展示。</span>
          </div>
          <draggable v-model="group.relationLists" :group="{ name: 'detail-relation-lists' }" handle=".drag-handle"
                     item-key="relationId" class="relation-list-canvas"
                     :class="{ empty: !group.relationLists.length }"
                     @add="onRelationListAdd" @remove="onRelationListRemove">
            <template #item="{ element }">
              <div class="relation-list-item" :class="{ active: selectedRelationList === element }"
                   @click.stop="selectRelationList(element)">
                <el-icon class="drag-handle"><Rank /></el-icon>
                <el-tag size="small" :type="relationListKind(relationById(element.relationId)) === 'CHILD_LIST' ? 'success' : 'primary'">
                  {{ relationListKindLabel(relationById(element.relationId)) }}
                </el-tag>
                <div class="relation-list-copy">
                  <strong>{{ element.title || defaultRelationListTitle(relationById(element.relationId)) }}</strong>
                  <span>{{ relatedTable(relationById(element.relationId))?.tableName }}（{{ relatedTableCode(relationById(element.relationId)) }}）</span>
                </div>
                <el-switch v-model="element.visible" size="small" @click.stop />
                <el-icon class="detail-remove" title="移除关联列表" @click.stop="removeRelationList(group, element)"><Close /></el-icon>
              </div>
            </template>
          </draggable>
          <el-empty v-if="!group.relationLists.length" class="relation-list-empty"
                    description="拖入关联列表后才会在此分组展示" :image-size="42" />
        </el-card>
        <el-button class="add-group" size="small" plain @click="addGroup">新增分组</el-button>
      </div>

      <template #right>
        <el-card class="pane property-pane">
          <template #header>{{ selectedRelationList ? '关联列表属性' : '字段属性' }}</template>
          <el-form v-if="selectedItem" label-width="80px" size="small">
            <el-form-item label="字段">{{ selectedItem.fieldName }}</el-form-item>
            <el-form-item label="来源">{{ selectedSource }}</el-form-item>
            <el-form-item label="显示标签"><el-input v-model="selectedItem.label" /></el-form-item>
            <el-form-item label="占用列数">
              <el-select v-model="selectedItem.span" style="width: 100%">
                <el-option v-for="n in columns" :key="n" :label="`占 ${n} 列`" :value="n" />
              </el-select>
            </el-form-item>
          </el-form>
          <el-form v-else-if="selectedRelationList" label-width="90px" size="small">
            <el-form-item label="列表标题">
              <el-input v-model="selectedRelationList.title" maxlength="50" show-word-limit placeholder="留空使用默认标题" />
            </el-form-item>
            <el-form-item label="列表类型">{{ relationListKindLabel(selectedRelation) }}</el-form-item>
            <el-form-item label="目标表">{{ selectedRelatedTable?.tableName }}（{{ selectedRelatedTable?.tableCode }}）</el-form-item>
            <el-form-item label="关联方向">{{ selectedRelation?.direction === 'OUTGOING' ? '当前表发起' : '对方表发起' }}</el-form-item>
            <el-form-item label="列表设计">
              <el-select v-model="selectedRelationList.listCode" style="width: 100%" @change="loadSelectedListLayout">
                <el-option v-for="item in selectedRelatedLists" :key="item.listCode" :label="item.listName" :value="item.listCode" />
              </el-select>
            </el-form-item>
            <el-form-item label="显示列表"><el-switch v-model="selectedRelationList.visible" /></el-form-item>
            <el-form-item label="列表配置">
              <el-button size="small" :loading="saving" @click="openRelatedDesigner()">配置目标表列表</el-button>
            </el-form-item>
            <el-form-item label="按钮配置">
              <el-button size="small" :loading="saving" @click="openRelatedDesigner()">配置页头与行按钮</el-button>
            </el-form-item>
            <el-alert type="info" :closable="false" class="property-tip"
                      title="点击会先保存当前详情，再切换；目标表列表和按钮配置会立即用于这里。" />
          </el-form>
          <el-empty v-else description="点击画布中的字段或关联列表" :image-size="46" />
        </el-card>
      </template>
    </DesignerWorkspace>

    <el-dialog v-model="previewVisible" title="详情预览（与数据详情共用组件）" width="1040px">
      <DataDetailContent :fields="allFields" :layout="previewLayout" :record="previewRecord"
                        :sections="previewSections" :table-code="tableCode" :preview="true" />
    </el-dialog>

    <el-dialog v-model="newDetailVisible" title="新建详情" width="440px">
      <el-form label-width="90px">
        <el-form-item label="详情编码" required>
          <el-input v-model="newDetail.detailCode" placeholder="小写字母/数字/下划线" />
        </el-form-item>
        <el-form-item label="详情名称" required>
          <el-input v-model="newDetail.detailName" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="newDetailVisible = false">取消</el-button>
        <el-button type="primary" :loading="creatingDetail" @click="createDetail">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import draggable from 'vuedraggable'
import { tableApi, layoutApi, fieldTypeLabel } from '@/api/meta'
import DetailField from '@/components/dynamic/DetailField.vue'
import DataDetailContent from '@/components/dynamic/DataDetailContent.vue'
import DesignerWorkspace from '@/components/designer/DesignerWorkspace.vue'

const props = withDefaults(defineProps<{ tableCode: string; embedded?: boolean; hideActions?: boolean }>(), {
  embedded: false,
  hideActions: false
})
const router = useRouter()
const loading = ref(false)
const saving = ref(false)
const creatingDetail = ref(false)
const previewVisible = ref(false)
const tableName = ref('')
const columns = ref(2)
const groups = ref<any[]>([])
const activeGroupIndex = ref(0)
const allFields = ref<any[]>([])
const selectedItem = ref<any>(null)
const selectedRelationList = ref<any>(null)
const relations = ref<any[]>([])
const relationFields = ref<any[]>([])
const relationConfigs = ref<Record<string, any>>({})
const relationLists = computed(() => groups.value.flatMap(group => group.relationLists))
const relationListLayouts = ref<Record<string, any>>({})
const relatedListsByTable = ref<Record<string, any[]>>({})
const fieldPaletteSections = ref<any[]>([])
const paletteTab = ref('fields')
const details = ref<any[]>([])
const currentDetail = ref('DEFAULT')
const newDetailVisible = ref(false)
const newDetail = ref<any>({ detailCode: '', detailName: '' })

const selectedRelation = computed(() => relationById(selectedRelationList.value?.relationId))
const selectedRelatedTable = computed(() => relatedTable(selectedRelation.value))
const selectedRelatedLists = computed(() => relatedListsByTable.value[selectedRelatedTable.value?.tableCode] || [])
const selectedSource = computed(() => {
  const item = selectedItem.value
  if (!item) return ''
  return item.kind === 'RELATION_FIELD' ? relationLabel(item.relation) : `${tableName.value}（${props.tableCode}）`
})
const relationListCandidates = computed(() => {
  const configured = new Set(relationLists.value.map(item => item.relationId))
  const definitions = [
    { key: 'PARENT', title: '父表列表', matches: (relation: any) => relation.relationType === 'ONE_TO_MANY' && relation.direction === 'INCOMING' },
    { key: 'SIBLING', title: '一对一兄弟表', matches: (relation: any) => relation.relationType === 'ONE_TO_ONE' },
    { key: 'CHILD_LIST', title: '子表列表', matches: (relation: any) => relation.relationType === 'ONE_TO_MANY' && relation.direction === 'OUTGOING' }
  ]
  return definitions.map(definition => ({
    key: definition.key,
    title: definition.title,
    items: relations.value.filter(relation => !configured.has(relation.id) && definition.matches(relation)).map(relation => ({
      relationId: relation.id,
      title: defaultRelationListTitle(relation),
      relatedTableCode: relatedTableCode(relation)
    }))
  })).filter(section => section.items.length)
})
const previewLayout = computed(() => ({
  columns: columns.value,
  groups: groups.value.map(group => ({
    title: group.title,
    items: group.items.map((item: any) => ({
      kind: item.kind,
      fieldCode: item.fieldCode,
      span: fieldSpan(item),
      ...(item.label ? { label: item.label } : {}),
      ...(item.kind === 'RELATION_FIELD' ? {
        relationId: item.relationId,
        tableCode: item.tableCode
      } : {})
    })),
    relationLists: group.relationLists.map((item: any) => ({
      relationId: item.relationId,
      title: item.title || '',
      listCode: item.listCode || 'DEFAULT',
      visible: item.visible !== false
    }))
  }))
}))
const previewRecord = computed(() => Object.fromEntries(allFields.value.map(field => [field.fieldCode, sampleValue(field)])))
const previewSections = computed(() => relations.value.map(relation => {
  const config = relationConfigFor(relation.id)
  const kind = relationListKind(relation)
  const displayItems = displayItemsForRelation(relation).map((item: any) => ({
    ...item, value: sampleRelationValue(item), displayValue: sampleRelationValue(item)
  }))
  const listConfig = relationLists.value.find(item => item.relationId === relation.id)
  const relatedCode = relatedTableCode(relation)
  const childItems = config.childItems
  const values = Object.fromEntries(childItems.map((item: any) => [item.key, sampleRelationValue(item)]))
  return {
    id: relation.id,
    kind,
    direction: relation.direction,
    title: listConfig?.title || defaultRelationListTitle(relation),
    relatedTableCode: relatedCode,
    relatedTableName: relatedTable(relation)?.tableName,
    ...(listConfig ? { listConfig } : {}),
    ...(listConfig?.visible ? { listLayout: relationListLayouts.value[`${relatedCode}:${listConfig.listCode || 'DEFAULT'}`] } : {}),
    displayItems,
    columns: childItems,
    rows: kind === 'CHILD_LIST' ? [{ id: 'preview', values, displays: values }] : [],
    total: kind === 'CHILD_LIST' ? 1 : 0,
    empty: false,
    truncated: false
  }
}))

function fieldSpan(item: any) {
  return Math.min(columns.value, Math.max(1, Number(item.span) || 1))
}

function sampleValue(field: any) {
  if (field.fieldType === 'NUMBER') return 128
  if (field.fieldType === 'DATE') return '2026-11-27'
  if (field.fieldType === 'DATETIME') return '2026-11-27 10:30:00'
  if (field.fieldType === 'TIME') return '09:00:00'
  if (field.fieldType === 'TEXTAREA') return '这是一段较长的示例文本，用于确认详情中保持单行并在空间不足时显示省略号。'
  if (field.fieldType === 'ENUM' || field.fieldType === 'RELATION') return '示例选项'
  if (field.fieldType === 'IMAGE' || field.fieldType === 'FILE') return ''
  return '示例文本'
}

function sampleRelationValue(item: any) {
  return sampleValue({ fieldType: item.fieldType })
}

function relationById(id?: string) {
  return relations.value.find(relation => relation.id === id)
}

function relationLabel(item: any) {
  const direction = item.direction === 'OUTGOING' ? '当前表发起' : '对方发起'
  return `${item.sourceTableName} → ${item.targetTableName} · ${item.relationType === 'ONE_TO_ONE' ? '一对一' : '一对多'} · ${direction}`
}

function relatedTable(relation?: any) {
  if (!relation) return null
  const outgoing = relation.direction === 'OUTGOING'
  return {
    tableCode: outgoing ? relation.targetTableCode : relation.sourceTableCode,
    tableName: outgoing ? relation.targetTableName : relation.sourceTableName
  }
}

function relatedTableCode(relation?: any) {
  return relatedTable(relation)?.tableCode || ''
}

function relationListKind(relation?: any) {
  if (relation?.relationType === 'ONE_TO_MANY') return relation.direction === 'OUTGOING' ? 'CHILD_LIST' : 'PARENT'
  return 'ONE_TO_ONE'
}

function relationListKindLabel(relation?: any) {
  if (relationListKind(relation) === 'CHILD_LIST') return '子表列表'
  if (relationListKind(relation) === 'PARENT') return '父表列表'
  return '兄弟表列表'
}

function defaultRelationListTitle(relation?: any) {
  if (!relation) return ''
  if (relationListKind(relation) === 'CHILD_LIST') return `${relation.targetTableName}明细`
  if (relationListKind(relation) === 'PARENT') return `所属${relation.sourceTableName}`
  return `关联${relatedTable(relation)?.tableName}`
}

function relationConfigFor(id: string) {
  if (!relationConfigs.value[id]) relationConfigs.value[id] = { displayItems: [], childItems: [] }
  return relationConfigs.value[id]
}

function displayItemsForRelation(relation: any, inlineOnly = false) {
  const inlineItems = groups.value.flatMap((group: any) => group.items || [])
    .filter((item: any) => item.kind === 'RELATION_FIELD' && item.relationId === relation.id)
  if (inlineItems.length || inlineOnly) {
    return inlineItems.map((item: any) => ({
      tableCode: item.tableCode,
      fieldCode: item.fieldCode,
      fieldType: item.fieldType,
      label: item.label || ''
    }))
  }
  return relationConfigFor(relation.id).displayItems
}

function syncRelationDisplayItems(relationId: string) {
  const relation = relationById(relationId)
  if (relation) relationConfigFor(relationId).displayItems = displayItemsForRelation(relation, true)
}

function baseCandidate(field: any) {
  return {
    kind: 'FIELD', fieldCode: field.fieldCode, field, fieldName: field.fieldName,
    fieldType: field.fieldType, label: '', key: `field:${props.tableCode}.${field.fieldCode}`,
    itemKey: `field:${props.tableCode}.${field.fieldCode}`
  }
}

function relationCandidate(relation: any, field: any) {
  return {
    kind: 'RELATION_FIELD', relationId: relation.id, relation,
    tableCode: field.tableCode, tableName: field.tableName, fieldCode: field.fieldCode,
    fieldName: field.fieldName, fieldType: field.fieldType, label: '',
    key: `relation:${relation.id}:${field.key}`,
    itemKey: `relation:${relation.id}:${field.key}`
  }
}

function buildDisplayItem(candidate: any) {
  return {
    ...candidate,
    span: ['TEXTAREA', 'IMAGE', 'FILE'].includes(candidate.fieldType) ? Math.min(2, columns.value) : 1
  }
}

function cloneDisplayField(candidate: any) {
  return buildDisplayItem(candidate)
}

function cloneRelationList(candidate: any) {
  return { relationId: candidate.relationId, title: candidate.title || '', visible: true, listCode: 'DEFAULT' }
}

function displayCandidates() {
  const sections: any[] = []
  const baseItems = allFields.value.map(baseCandidate)
  if (baseItems.length) sections.push({ key: 'base', title: `${tableName.value}（${props.tableCode}）`, items: baseItems })
  for (const relation of relations.value) {
    const candidates = relationFields.value.filter(field => relation.relationType === 'ONE_TO_ONE'
      || field.tableCode === relation.sourceTableCode).map(field => relationCandidate(relation, field))
    if (candidates.length) sections.push({ key: relation.id, title: relationLabel(relation), items: candidates })
  }
  return sections
}

function syncFieldPalette() {
  const used = new Set(groups.value.flatMap(group => group.items.map((item: any) => item.itemKey)))
  fieldPaletteSections.value = displayCandidates().map(section => ({
    ...section, items: section.items.filter((item: any) => !used.has(item.itemKey))
  })).filter(section => section.items.length)
  if (selectedItem.value && !groups.value.some(group => group.items.includes(selectedItem.value))) {
    selectedItem.value = null
  }
}

function onFieldCanvasChange(event: any) {
  for (const change of [event.added, event.removed]) {
    if (change?.element?.kind === 'RELATION_FIELD') syncRelationDisplayItems(change.element.relationId)
  }
  syncFieldPalette()
}

function removeDisplayField(group: any, item: any) {
  const index = group.items.indexOf(item)
  if (index < 0) return
  group.items.splice(index, 1)
  if (item.kind === 'RELATION_FIELD') syncRelationDisplayItems(item.relationId)
  if (selectedItem.value === item) selectedItem.value = null
  syncFieldPalette()
}

function addDisplayField(candidate: any) {
  if (!groups.value.length) return
  const item = buildDisplayItem(candidate)
  if (groups.value[0].items.some((configured: any) => configured.itemKey === item.itemKey)) return
  groups.value[0].items.push(item)
  if (item.kind === 'RELATION_FIELD') syncRelationDisplayItems(item.relationId)
  selectItem(item)
  syncFieldPalette()
}

function addRelationList(candidate: any) {
  if (relationLists.value.some(item => item.relationId === candidate.relationId)) return
  const item = cloneRelationList(candidate)
  const group = groups.value[activeGroupIndex.value] || groups.value[groups.value.length - 1]
  if (!group) return
  group.relationLists.push(item)
  selectRelationList(item)
}

function onRelationListAdd(event: any) {
  if (!relationLists.value.includes(event.element)) return
  selectRelationList(event.element)
}

function onRelationCandidateDrop(event: any) {
  if (selectedRelationList.value?.relationId === event.element?.relationId) selectedRelationList.value = null
}

function onRelationListRemove(event: any) {
  if (selectedRelationList.value === event.element) selectedRelationList.value = null
}

function removeRelationList(group: any, item: any) {
  const index = group.relationLists.indexOf(item)
  if (index < 0) return
  group.relationLists.splice(index, 1)
  if (selectedRelationList.value === item) selectedRelationList.value = null
}

function selectItem(item: any) {
  selectedItem.value = item
  selectedRelationList.value = null
}

function selectRelationList(item: any) {
  selectedRelationList.value = item
  selectedItem.value = null
}

function addGroup() {
  activeGroupIndex.value = groups.value.length
  groups.value.push({ title: `分组${groups.value.length + 1}`, items: [], relationLists: [] })
}

function removeGroup(index: number) {
  if (groups.value.length === 1) return
  const [removed] = groups.value.splice(index, 1)
  for (const relationId of new Set<string>(removed.items
    .filter((item: any) => item.kind === 'RELATION_FIELD')
    .map((item: any) => item.relationId))) {
    syncRelationDisplayItems(relationId)
  }
  if (removed.relationLists.some((item: any) => item === selectedRelationList.value)) selectedRelationList.value = null
  activeGroupIndex.value = Math.min(activeGroupIndex.value, groups.value.length - 1)
  selectedItem.value = null
  syncFieldPalette()
}

async function loadSelectedListLayout() {
  const tableCode = selectedRelatedTable.value?.tableCode
  const listCode = selectedRelationList.value?.listCode || 'DEFAULT'
  if (!tableCode || relationListLayouts.value[`${tableCode}:${listCode}`]) return
  relationListLayouts.value[`${tableCode}:${listCode}`] = await layoutApi.getList(tableCode, listCode)
}

async function openRelatedDesigner() {
  const tableCode = selectedRelatedTable.value?.tableCode
  const listCode = selectedRelationList.value?.listCode || 'DEFAULT'
  if (!tableCode || saving.value) return
  await save()
  router.push(`/admin/tables/${tableCode}?tab=list&list=${encodeURIComponent(listCode)}`)
}

async function load() {
  loading.value = true
  try {
    const [detail, layout, items, detailList] = await Promise.all([
      tableApi.detail(props.tableCode),
      layoutApi.getDetail(props.tableCode, currentDetail.value),
      tableApi.relations(props.tableCode),
      layoutApi.listDetails(props.tableCode)
    ])
    tableName.value = detail.table.tableName
    allFields.value = (detail.fields || [])
      .filter((entry: any) => !entry.field.isSystem && entry.field.status === 1 && !entry.tableRelationManaged)
      .map((entry: any) => entry.field)
    relations.value = items
    details.value = detailList
    const tableCodes = [...new Set(items.flatMap((relation: any) => [relation.sourceTableCode, relation.targetTableCode]))]
    const relatedDetails = await Promise.all(tableCodes.map(code => tableApi.detail(code)))
    relationFields.value = relatedDetails.flatMap((related: any) => (related.fields || [])
      .filter((entry: any) => !entry.tableRelationManaged && !entry.field.isSystem && entry.field.status === 1)
      .map((entry: any) => ({
        key: `${related.table.tableCode}.${entry.field.fieldCode}`,
        tableCode: related.table.tableCode,
        tableName: related.table.tableName,
        fieldCode: entry.field.fieldCode,
        fieldName: entry.field.fieldName,
        fieldType: entry.field.fieldType,
        label: entry.field.fieldName
      })))
    const relatedListOptions = await Promise.all(tableCodes.map(code => layoutApi.listLists(code)))
    relatedListsByTable.value = Object.fromEntries(tableCodes.map((code, index) => [code, relatedListOptions[index]]))
    const relatedLayoutRequests = tableCodes.flatMap((code, index) =>
      relatedListOptions[index].map((item: any) => layoutApi.getList(code, item.listCode)
        .then((listLayout: any) => [`${code}:${item.listCode}`, listLayout] as const)))
    relationListLayouts.value = Object.fromEntries(await Promise.all(relatedLayoutRequests))
    relationConfigs.value = Object.fromEntries(items.map((relation: any) => {
      const saved = layout.relations?.[relation.id]
      return [relation.id, saved ? {
        displayItems: (saved.displayItems || []).map((item: any) => ({ ...item })),
        childItems: (saved.childItems || []).map((item: any) => ({ ...item }))
      } : {
        displayItems: (relation.displayItems || []).map((item: any) => ({ ...item })),
        childItems: (relation.childItems || []).map((item: any) => ({ ...item }))
      }]
    }))
    const legacyRelationLists = (Array.isArray(layout.relationLists) ? layout.relationLists : [])
      .filter((item: any) => relationById(item.relationId))
      .map((item: any) => ({
        relationId: item.relationId,
        title: String(item.title || ''),
        listCode: item.listCode || 'DEFAULT',
        visible: ![false, 0, 'false', '0'].includes(item.visible)
      }))
    columns.value = Number(layout.columns) >= 1 && Number(layout.columns) <= 7 ? Number(layout.columns) : 2
    const savedGroups = Array.isArray(layout.groups) && layout.groups.length
      ? layout.groups : [{ title: '基本信息', fields: [] }]
    groups.value = savedGroups.map((group: any) => {
      const sourceItems = Array.isArray(group.items) ? group.items : (group.fields || []).map((fieldCode: string) => ({
        kind: 'FIELD', fieldCode, span: group.fieldSpans?.[fieldCode] || 1
      }))
      return {
        title: group.title || '基本信息',
        relationLists: (Array.isArray(group.relationLists) ? group.relationLists : [])
          .filter((item: any) => relationById(item.relationId))
          .map((item: any) => ({
            relationId: item.relationId,
            title: String(item.title || ''),
            listCode: item.listCode || 'DEFAULT',
            visible: ![false, 0, 'false', '0'].includes(item.visible)
          })),
        items: sourceItems.map((item: any) => {
          if (item.kind === 'RELATION_FIELD') {
            const relation = relationById(item.relationId)
            const field = relationFields.value.find(candidate => candidate.tableCode === item.tableCode
              && candidate.fieldCode === item.fieldCode)
            if (!relation || !field) return null
            return { ...relationCandidate(relation, field), label: item.label || '', span: item.span || 1 }
          }
          const field = allFields.value.find(candidate => candidate.fieldCode === item.fieldCode)
          if (!field) return null
          return { ...baseCandidate(field), label: item.label || '', span: item.span || 1 }
        }).filter(Boolean)
      }
    })
    if (!savedGroups.some((group: any) => Array.isArray(group.items))) {
      const legacyItems = items.flatMap((relation: any) => (relationConfigs.value[relation.id].displayItems || [])
        .map((item: any) => ({ relation, item })))
        .filter(({ relation, item }: any) => relation.relationType === 'ONE_TO_ONE'
          || item.tableCode === relation.sourceTableCode)
        .map(({ relation, item }: any) => {
          const field = relationFields.value.find(candidate => candidate.tableCode === item.tableCode
            && candidate.fieldCode === item.fieldCode)
          return field ? { ...relationCandidate(relation, field), label: item.label || '', span: 1 } : null
        }).filter(Boolean)
      if (legacyItems.length) groups.value.push({ title: '关联展示', items: legacyItems, relationLists: [] })
    }
    if (legacyRelationLists.length && !groups.value.some((group: any) => group.relationLists.length)) {
      groups.value.push({ title: '关联列表', items: [], relationLists: legacyRelationLists })
    }
    activeGroupIndex.value = Math.max(0, groups.value.length - 1)
    selectedItem.value = null
    selectedRelationList.value = null
    syncFieldPalette()
  } finally {
    loading.value = false
  }
}

async function createDetail() {
  if (!newDetail.value.detailCode || !newDetail.value.detailName) {
    ElMessage.warning('请填写详情编码和名称')
    return
  }
  creatingDetail.value = true
  try {
    await layoutApi.createDetail(props.tableCode, { ...newDetail.value })
    currentDetail.value = newDetail.value.detailCode
    newDetailVisible.value = false
    newDetail.value = { detailCode: '', detailName: '' }
    ElMessage.success('详情已创建')
    await load()
  } finally {
    creatingDetail.value = false
  }
}

async function removeDetail() {
  if (currentDetail.value === 'DEFAULT') return
  await ElMessageBox.confirm(`确认删除详情「${currentDetail.value}」？`, '删除详情', { type: 'warning' })
  await layoutApi.deleteDetail(props.tableCode, currentDetail.value)
  currentDetail.value = 'DEFAULT'
  ElMessage.success('详情已删除')
  await load()
}

async function save() {
  saving.value = true
  try {
    await layoutApi.saveDetail(props.tableCode, {
      detailName: details.value.find(item => item.detailCode === currentDetail.value)?.detailName,
      columns: columns.value,
      groups: groups.value.map(group => ({
        title: group.title || '基本信息',
        items: group.items.map((item: any) => ({
          kind: item.kind,
          span: fieldSpan(item),
          ...(item.label ? { label: item.label } : {}),
          ...(item.kind === 'RELATION_FIELD' ? {
            relationId: item.relationId,
            tableCode: item.tableCode,
            fieldCode: item.fieldCode
          } : { fieldCode: item.fieldCode })
        })),
        relationLists: group.relationLists.map((item: any) => ({
          relationId: item.relationId,
          title: String(item.title || '').trim(),
          listCode: item.listCode || 'DEFAULT',
          visible: item.visible !== false
        }))
      })),
      relations: Object.fromEntries(Object.entries(relationConfigs.value).map(([relationId, config]: [string, any]) => [
        relationId, {
          displayItems: displayItemsForRelation(relationById(relationId)),
          childItems: config.childItems
        }
      ])),
      relationLists: relationLists.value.map(item => ({
        relationId: item.relationId,
        title: String(item.title || '').trim(),
        listCode: item.listCode || 'DEFAULT',
        visible: item.visible !== false
      }))
    }, currentDetail.value)
    ElMessage.success('详情布局已保存')
    await load()
  } finally {
    saving.value = false
  }
}

watch(columns, value => {
  for (const group of groups.value) {
    for (const item of group.items) item.span = Math.min(Number(item.span) || 1, value)
  }
})
watch(() => props.tableCode, () => {
  currentDetail.value = 'DEFAULT'
  load()
})

defineExpose({ save, preview: () => { previewVisible.value = true }, saving })
onMounted(load)
</script>

<style scoped>
.detail-toolbar { position: sticky; top: 0; z-index: 20; display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin-bottom: 12px; padding: 10px 0; background: #f5f7fa; }
.detail-toolbar.embedded { position: static; }
.toolbar-title { color: #303133; font-size: 15px; font-weight: 600; }
.toolbar-label { color: #606266; font-size: 13px; font-weight: 600; }
.toolbar-actions { display: flex; gap: 8px; margin-left: auto; }
.muted { color: #909399; font-size: 12px; }
.pane { min-height: 420px; }
.palette-tabs :deep(.el-tabs__header) { margin-bottom: 8px; }
.palette-tabs :deep(.el-tabs__content) { overflow: visible; }
.palette-hint { margin-bottom: 10px; color: #909399; font-size: 12px; line-height: 1.6; }
.palette-section { margin-bottom: 12px; }
.palette-section-title { display: flex; justify-content: space-between; gap: 8px; margin-bottom: 6px; color: #606266; font-size: 12px; font-weight: 600; line-height: 1.5; }
.field-palette { max-height: calc(100vh - 300px); overflow-y: auto; padding-right: 4px; }
.available-field { display: flex; align-items: center; gap: 6px; margin-bottom: 7px; padding: 8px; border: 1px dashed #dcdfe6; border-radius: 5px; background: #fff; font-size: 13px; cursor: grab; }
.available-field:hover { border-color: #409eff; color: #409eff; }
.field-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.designer-main { width: 100%; }
.group-pane { margin-bottom: 12px; }
.group-pane.active { border-color: #c6e2ff; }
.group-header { display: flex; align-items: center; gap: 10px; }
.group-title-input { max-width: 280px; }
.group-relation-heading { display: flex; align-items: baseline; gap: 10px; margin: 14px 0 8px; }
.group-relation-heading strong { color: #303133; font-size: 13px; }
.group-relation-heading span { color: #909399; font-size: 12px; }
.canvas-dropzone { position: relative; min-height: 120px; }
.designer-grid { display: flex; flex-wrap: wrap; align-items: stretch; overflow: visible; border-top: 1px solid var(--el-border-color-lighter); border-left: 1px solid var(--el-border-color-lighter); }
.designer-grid.empty { min-height: 120px; border: 1px dashed #dcdfe6; }
.detail-canvas-cell { box-sizing: border-box; min-width: 0; padding: 2px; }
.detail-canvas-cell :deep(.detail-field) { height: 100%; }
.canvas-empty { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; pointer-events: none; }
.add-group { margin-bottom: 12px; }
.relation-list-canvas { min-height: 70px; max-height: 480px; overflow-y: auto; }
.relation-list-canvas.empty { border: 1px dashed #dcdfe6; border-radius: 6px; }
.relation-list-item { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; padding: 10px; border: 1px solid #ebeef5; border-radius: 6px; background: #fff; cursor: pointer; }
.relation-list-item:hover, .relation-list-item.active { border-color: #409eff; }
.relation-list-item.active { background: #f4f9ff; }
.relation-list-copy { display: flex; flex: 1; min-width: 0; flex-direction: column; gap: 3px; }
.relation-list-copy strong { overflow: hidden; color: #303133; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.relation-list-copy span { overflow: hidden; color: #909399; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.relation-list-empty { min-height: 70px; }
.drag-handle { flex: none; cursor: move; color: #909399; }
.detail-remove { flex: none; padding: 3px; color: #f56c6c; border-radius: 50%; cursor: pointer; }
.detail-remove:hover { background: #fef0f0; }
.property-tip { margin-bottom: 12px; }
@media (max-width: 900px) {
  .toolbar-actions { margin-left: 0; }
}
</style>
