<template>
  <div v-loading="loading">
    <div class="detail-toolbar" :class="{ embedded }">
      <span class="toolbar-title">详情设计：{{ tableName }}</span>
      <el-select v-model="currentDetail" size="small" style="width: 170px" placeholder="选择详情" @change="load">
        <el-option v-for="item in details" :key="item.detailCode" :label="item.detailName" :value="item.detailCode" />
      </el-select>
      <el-button size="small" @click="newDetailVisible = true">新建详情</el-button>
      <el-button size="small" type="danger" plain :disabled="currentDetail === 'DEFAULT'" @click="removeDetail">删除详情</el-button>
      <div v-if="!hideActions" class="toolbar-actions">
        <el-button size="small" @click="previewVisible = true">预览</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="save">保存详情布局</el-button>
      </div>
    </div>

    <DesignerWorkspace>
      <template #left>
        <el-card class="pane palette-pane">
          <el-tabs v-model="paletteTab" class="palette-tabs">
            <el-tab-pane label="结构组件" name="structure">
              <div class="palette-hint">拖到画布或容器中。容器既能上下排列，也能内部嵌套。</div>
              <draggable :list="structurePalette" :group="{ name: 'detail-structure', pull: 'clone', put: false }"
                         :clone="cloneStructure" item-key="type" class="structure-palette" @change="structureChanged">
                <template #item="{ element }">
                  <div class="structure-item" @click="addStructure(element.type)">
                    <el-icon><Plus /></el-icon>
                    <div><strong>{{ element.label }}</strong><span>{{ element.hint }}</span></div>
                  </div>
                </template>
              </draggable>
            </el-tab-pane>
            <el-tab-pane label="字段" name="fields">
              <div class="palette-hint">{{ selectedBasic ? `配置「${selectedBasic.title || '基础数据'}」；字段只在该组件内去重。` : '先选择画布中的基础数据组件。' }}</div>
              <div class="field-tree">
                <div v-for="section in fieldPaletteSections" :key="section.key" class="field-tree-group">
                  <button type="button" class="field-tree-parent" @click="toggleFieldGroup(section.key)">
                    <el-icon><ArrowRight v-if="!isFieldGroupExpanded(section.key)" /><ArrowDown v-else /></el-icon>
                    <span class="field-name">{{ section.tableName }}</span>
                    <small>{{ section.tableCode }}</small>
                    <span class="field-tree-count">{{ section.items.length }}/{{ section.totalCount }}</span>
                  </button>
                  <draggable
                    v-if="isFieldGroupExpanded(section.key)"
                    :list="section.items"
                    :group="{ name: 'detail-fields', pull: 'clone', put: true }"
                    :clone="cloneDisplayField"
                    item-key="itemKey"
                    class="field-tree-children"
                    :class="{ empty: !section.items.length }"
                    @change="fieldsChanged"
                  >
                    <template #item="{ element }">
                      <div class="field-tree-item" @click="addDisplayField(element)">
                        <span class="field-name">{{ element.fieldName }}</span>
                        <small>{{ element.fieldCode }}</small>
                        <el-tag size="small" type="info">{{ fieldTypeLabel(element.fieldType) }}</el-tag>
                      </div>
                    </template>
                  </draggable>
                  <div v-else-if="!section.items.length" class="field-tree-empty">该表字段已全部加入</div>
                </div>
              </div>
              <el-empty v-if="!fieldPaletteSections.length" description="暂无可配置字段" :image-size="46" />
            </el-tab-pane>
            <el-tab-pane label="关联列表" name="relations">
              <div class="palette-hint">每个关联只能配置一个列表组件。目标表可有多套列表设计。</div>
              <div v-for="section in relationListCandidates" :key="section.key" class="palette-section">
                <div class="palette-section-title">{{ section.title }}</div>
                <draggable :list="section.items" :group="{ name: 'detail-structure', pull: 'clone', put: false }"
                           :clone="cloneRelationList" item-key="relationId" class="field-palette" @change="structureChanged">
                  <template #item="{ element }">
                    <div class="available-field" @click="addRelationList(element)">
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
        <el-card class="pane canvas-pane">
          <template #header>
            <div class="canvas-heading"><span>设计画布</span></div>
          </template>
          <draggable v-model="structure" :group="{ name: 'detail-structure', pull: true, put: true }"
                     item-key="id" class="root-canvas" :class="{ empty: !structure.length }" @change="structureChanged">
            <template #item="{ element }">
              <DetailDesignerNode :node="element" :relations="relations" :sections="previewSections"
                                  :height-constrained="true" :selected-id="selection?.node?.id"
                                  :selected-item="selection?.item" :selected-tab="selection?.tab"
                                  @select="select" @remove="remove" @changed="structureChanged"
                                  @add-tab-content="addTabContent" />
            </template>
          </draggable>
          <el-empty v-if="!structure.length" description="从左侧拖入布局容器、基础数据、多标签栏或关联列表" :image-size="58" />
        </el-card>
      </div>

      <template #right>
        <el-card class="pane property-pane">
          <template #header>{{ propertyTitle }}</template>
          <el-form v-if="selection?.type === 'item'" label-width="80px" size="small">
            <el-form-item label="字段">{{ selection.item.fieldName }}</el-form-item>
            <el-form-item label="所属组件">{{ selection.node.title || '基础数据' }}</el-form-item>
            <el-form-item label="显示标签"><el-input v-model="selection.item.label" placeholder="留空使用字段名称" /></el-form-item>
            <el-form-item label="占用列数">
              <el-select v-model="selection.item.span" style="width: 100%">
                <el-option v-for="n in selection.node.columns" :key="n" :label="`占 ${n} 列`" :value="n" />
              </el-select>
            </el-form-item>
          </el-form>
          <el-form v-else-if="selection?.type === 'tab'" label-width="90px" size="small">
            <el-form-item label="标签名称"><el-input v-model="selection.tab.title" maxlength="50" show-word-limit /></el-form-item>
            <el-form-item label="标签内容">
              <el-button size="small" type="primary" plain :disabled="selection.tab.nodes?.length"
                         @click="addTabContent({ tab: selection.tab, type: 'BASIC_DATA' })">添加基础数据</el-button>
              <el-button size="small" plain :disabled="selection.tab.nodes?.length"
                         @click="addTabContent({ tab: selection.tab, type: 'RELATION_LIST' })">添加关联列表</el-button>
            </el-form-item>
            <el-alert type="info" :closable="false" title="每个标签只能放一个基础数据或关联列表组件。" />
          </el-form>
          <el-form v-else-if="selection?.type === 'node'" label-width="90px" size="small">
            <el-form-item label="组件类型">{{ nodeTypeLabel(selection.node.type) }}</el-form-item>
            <el-form-item label="组件标题"><el-input v-model="selection.node.title" maxlength="50" show-word-limit placeholder="留空不显示标题" /></el-form-item>
            <el-form-item label="组件高度">
              <el-radio-group v-model="selection.node.height.mode" size="small">
                <el-radio-button value="FULL">撑满</el-radio-button>
                <el-radio-button value="FIXED">手动 px</el-radio-button>
                <el-radio-button value="AUTO">适应</el-radio-button>
              </el-radio-group>
            </el-form-item>
            <el-form-item v-if="selection.node.height.mode === 'FIXED'" label="高度 px">
              <el-input-number v-model="selection.node.height.px" :min="1" :max="10000" :step="20" controls-position="right" style="width: 100%" />
            </el-form-item>
            <el-alert v-if="selection.node.height.mode === 'FULL'" type="info" :closable="false" title="撑满父级可用空间；父级为适应高度时按内容展示。" />
            <el-alert v-else-if="selection.node.height.mode === 'FIXED'" type="info" :closable="false" title="内容不足时保留所选高度；需要完全贴合请选择适应。" />
            <template v-if="selection.node.type === 'BASIC_DATA'">
              <el-form-item label="每行列数">
                <el-radio-group v-model="selection.node.columns" size="small" @change="clampBasicSpans">
                  <el-radio-button v-for="n in 7" :key="n" :value="n">{{ n }}</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <el-alert type="info" :closable="false" title="列数仅影响当前基础数据组件；其他组件可独立设置。" />
            </template>
            <template v-if="selection.node.type === 'RELATION_LIST'">
              <el-form-item label="表关联">
                <el-select v-model="selection.node.relationId" style="width: 100%" @change="relationChanged">
                  <el-option v-for="relation in availableRelations" :key="relation.id"
                             :label="relationLabel(relation)" :value="relation.id" />
                </el-select>
              </el-form-item>
              <template v-if="selectedRelation">
                <el-form-item label="列表类型">{{ relationListKindLabel(selectedRelation) }}</el-form-item>
                <el-form-item label="目标表">{{ selectedRelatedTable?.tableName }}（{{ selectedRelatedTable?.tableCode }}）</el-form-item>
                <el-form-item label="列表设计">
                  <el-select v-model="selection.node.listCode" style="width: 100%" @change="loadSelectedListLayout">
                    <el-option v-for="item in selectedRelatedLists" :key="item.listCode" :label="item.listName" :value="item.listCode" />
                  </el-select>
                </el-form-item>
                <el-form-item label="显示列表"><el-switch v-model="selection.node.visible" /></el-form-item>
                <el-form-item label="列表配置"><el-button size="small" @click="openRelatedDesigner">配置目标表列表</el-button></el-form-item>
                <el-form-item label="按钮配置"><el-button size="small" @click="openRelatedDesigner">配置页头与行按钮</el-button></el-form-item>
              </template>
            </template>
            <template v-if="selection.node.type === 'TABS'">
              <el-form-item label="标签管理"><el-button size="small" @click="addTab(selection.node)">新增标签</el-button></el-form-item>
            </template>
          </el-form>
          <el-empty v-else description="点击画布中的组件、标签或字段" :image-size="46" />
        </el-card>
      </template>
    </DesignerWorkspace>

    <el-dialog v-model="previewVisible" title="详情预览（与数据详情共用组件）" width="1040px">
      <DataDetailContent :fields="allFields" :layout="previewLayout" :record="previewRecord"
                        :sections="previewSections" :table-code="tableCode" :preview="true" />
    </el-dialog>

    <el-dialog v-model="newDetailVisible" title="新建详情" width="440px">
      <el-form label-width="90px">
        <el-form-item label="详情编码" required><el-input v-model="newDetail.detailCode" placeholder="小写字母/数字/下划线" /></el-form-item>
        <el-form-item label="详情名称" required><el-input v-model="newDetail.detailName" /></el-form-item>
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
import DataDetailContent from '@/components/dynamic/DataDetailContent.vue'
import DesignerWorkspace from '@/components/designer/DesignerWorkspace.vue'
import DetailDesignerNode from './DetailDesignerNode.vue'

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
const structure = ref<any[]>([])
const selection = ref<any>(null)
const allFields = ref<any[]>([])
const relations = ref<any[]>([])
const relationFields = ref<any[]>([])
const relationConfigs = ref<Record<string, any>>({})
const relationListLayouts = ref<Record<string, any>>({})
const relatedListsByTable = ref<Record<string, any[]>>({})
const expandedFieldGroups = ref<Set<string>>(new Set())
const paletteTab = ref('structure')
const details = ref<any[]>([])
const currentDetail = ref('DEFAULT')
const newDetailVisible = ref(false)
const newDetail = ref<any>({ detailCode: '', detailName: '' })
const structurePalette = [
  { type: 'CONTAINER', label: '布局容器', hint: '组织组件，可内部或上下嵌套' },
  { type: 'BASIC_DATA', label: '基础数据', hint: '独立列数，配置当前表与关联字段' },
  { type: 'TABS', label: '多标签栏', hint: '每个标签配置一种内容' },
  { type: 'RELATION_LIST', label: '关联列表', hint: '一个组件对应一个表关联' }
]

const selectedBasic = computed(() => selection.value?.node?.type === 'BASIC_DATA' ? selection.value.node : null)
const selectedNode = computed(() => selection.value?.type === 'node' ? selection.value.node : null)
const selectedRelation = computed(() => relationById(selectedNode.value?.relationId))
const selectedRelatedTable = computed(() => relatedTable(selectedRelation.value))
const selectedRelatedLists = computed(() => relatedListsByTable.value[selectedRelatedTable.value?.tableCode] || [])
const propertyTitle = computed(() => {
  if (selection.value?.type === 'item') return '字段属性'
  if (selection.value?.type === 'tab') return '标签属性'
  return selection.value ? '组件属性' : '配置属性'
})
const allNodes = computed(() => collectNodes(structure.value))
const relationListNodes = computed(() => allNodes.value.filter(node => node.type === 'RELATION_LIST'))
const usedRelationIds = computed(() => new Set(relationListNodes.value.map(node => node.relationId).filter(Boolean)))
const availableRelations = computed(() => relations.value.filter(relation =>
  !usedRelationIds.value.has(relation.id) || relation.id === selectedNode.value?.relationId))
const fieldPaletteSections = computed(() => {
  const used = new Set((selectedBasic.value?.items || []).map(fieldIdentity))
  const candidates = displayCandidates()
  const sections: any[] = []
  const base = candidates.filter(item => item.kind === 'FIELD')
  sections.push({
    key: props.tableCode,
    tableName: tableName.value,
    tableCode: props.tableCode,
    items: base.filter(item => !used.has(fieldIdentity(item))),
    totalCount: base.length
  })
  for (const relation of relations.value) {
    if (relation.relationType !== 'ONE_TO_ONE') continue
    const items = candidates.filter(item => item.kind === 'RELATION_FIELD' && item.relationId === relation.id)
    const related = relatedTable(relation)
    sections.push({
      key: relation.id,
      tableName: related?.tableName || relationLabel(relation),
      tableCode: related?.tableCode || '',
      items: items.filter(item => !used.has(fieldIdentity(item))),
      totalCount: items.length
    })
  }
  return sections.filter(section => section.totalCount > 0)
})
const relationListCandidates = computed(() => {
  const definitions = [
    { key: 'CHILD_LIST', title: '子表列表', matches: (relation: any) => relation.relationType === 'ONE_TO_MANY' && relation.direction === 'OUTGOING' },
    { key: 'PARENT', title: '父表列表', matches: (relation: any) => relation.relationType === 'ONE_TO_MANY' && relation.direction === 'INCOMING' },
    { key: 'ONE_TO_ONE', title: '一对一关联列表', matches: (relation: any) => relation.relationType === 'ONE_TO_ONE' }
  ]
  return definitions.map(definition => ({
    key: definition.key,
    title: definition.title,
    items: relations.value.filter(relation => !usedRelationIds.value.has(relation.id) && definition.matches(relation))
      .map(relation => ({ relationId: relation.id, title: defaultRelationListTitle(relation), relatedTableCode: relatedTableCode(relation) }))
  })).filter(section => section.items.length)
})
const previewLayout = computed(() => ({ structure: serializeNodes(structure.value) }))
const previewRecord = computed(() => {
  const record = Object.fromEntries(allFields.value.map(field => [field.fieldCode, sampleValue(field)]))
  return { ...record, id: 'preview', _display: { ...record } }
})
const previewSections = computed(() => relations.value.map(relation => {
  const config = relationConfigFor(relation.id)
  const listConfig = relationListNodes.value.find(node => node.relationId === relation.id)
  const relatedCode = relatedTableCode(relation)
  const displayItems = inlineRelationItems(relation.id).map((item: any) => ({
    tableCode: item.tableCode, fieldCode: item.fieldCode, fieldType: item.fieldType,
    label: item.label || item.fieldName, key: `${item.tableCode}.${item.fieldCode}`,
    value: sampleRelationValue(item), displayValue: sampleRelationValue(item)
  }))
  const childItems = config.childItems || []
  const values = Object.fromEntries(childItems.map((item: any) => [item.key, sampleRelationValue(item)]))
  const listLayout = relationListLayouts.value[`${relatedCode}:${listConfig?.listCode || 'DEFAULT'}`]
  return {
    id: relation.id,
    kind: relationListKind(relation),
    direction: relation.direction,
    title: listConfig?.title || defaultRelationListTitle(relation),
    relatedTableCode: relatedCode,
    relatedTableName: relatedTable(relation)?.tableName,
    ...(listConfig ? { listConfig } : {}),
    ...(listConfig?.visible !== false ? { listLayout } : {}),
    displayItems,
    columns: childItems,
    rows: listConfig ? [{ id: 'preview', values, displays: values }] : [],
    total: listConfig ? 1 : 0,
    empty: false,
    truncated: false
  }
}))

function collectNodes(nodes: any[]): any[] {
  return nodes.flatMap(node => [node,
    ...(node.type === 'CONTAINER' ? collectNodes(node.children || []) : []),
    ...(node.type === 'TABS' ? (node.tabs || []).flatMap((tab: any) => collectNodes(tab.nodes || [])) : [])])
}
function serializeNodes(nodes: any[]): any[] {
  return nodes.filter(node => node?.id && structurePalette.some(definition => definition.type === node.type)).map(node => {
    const result: any = { id: node.id, type: node.type, title: String(node.title || '').trim(), height: serializeHeight(node.height) }
    if (node.type === 'CONTAINER') result.children = serializeNodes(node.children || [])
    if (node.type === 'BASIC_DATA') result.items = (node.items || []).map((item: any) => ({
      kind: item.kind, fieldCode: item.fieldCode, span: Math.min(node.columns, Math.max(1, Number(item.span) || 1)),
      ...(item.label ? { label: item.label } : {}),
      ...(item.kind === 'RELATION_FIELD' ? { relationId: item.relationId, tableCode: item.tableCode } : {})
    }))
    if (node.type === 'BASIC_DATA') result.columns = node.columns
    if (node.type === 'RELATION_LIST') Object.assign(result, {
      relationId: node.relationId, listCode: node.listCode || 'DEFAULT', visible: node.visible !== false
    })
    if (node.type === 'TABS') result.tabs = (node.tabs || []).map((tab: any) => ({
      id: tab.id, title: String(tab.title || '').trim(), nodes: serializeNodes(tab.nodes || [])
    }))
    return result
  })
}
function hydrateNodes(nodes: any[]): any[] {
  return (Array.isArray(nodes) ? nodes : [])
    .filter(node => node?.id && structurePalette.some(definition => definition.type === node.type)).map(node => {
    const result: any = { ...node, title: String(node.title || ''), height: hydrateHeight(node.height) }
    if (node.type === 'CONTAINER') result.children = hydrateNodes(node.children)
    if (node.type === 'BASIC_DATA') {
      result.columns = Math.min(7, Math.max(1, Number(node.columns) || 2))
      result.items = (node.items || []).map((item: any) => hydrateField(item)).filter(Boolean)
    }
    if (node.type === 'RELATION_LIST') Object.assign(result, {
      relationId: node.relationId || '', listCode: node.listCode || 'DEFAULT', visible: node.visible !== false
    })
    if (node.type === 'TABS') result.tabs = (node.tabs || []).map((tab: any) => ({
      ...tab, title: String(tab.title || ''), nodes: hydrateNodes(tab.nodes || [])
    }))
    return result
  })
}
function hydrateField(item: any) {
  if (item.kind === 'RELATION_FIELD') {
    const relation = relationById(item.relationId)
    const field = relationFields.value.find(candidate => candidate.tableCode === item.tableCode && candidate.fieldCode === item.fieldCode)
    if (!relation || !field) return null
    return { ...relationCandidate(relation, field), label: item.label || '', span: item.span || 1 }
  }
  const field = allFields.value.find(candidate => candidate.fieldCode === item.fieldCode)
  return field ? { ...baseCandidate(field), label: item.label || '', span: item.span || 1 } : null
}
function hydrateHeight(height: any) {
  const mode = ['FULL', 'FIXED', 'AUTO'].includes(height?.mode) ? height.mode : 'AUTO'
  return { mode, ...(mode === 'FIXED' ? { px: Math.min(10000, Math.max(1, Number(height?.px) || 200)) } : {}) }
}
function serializeHeight(height: any) {
  const normalized = hydrateHeight(height)
  return normalized.mode === 'FIXED' ? normalized : { mode: normalized.mode }
}
function makeNode(type: string, relation?: any): any {
  const node: any = { id: `node-${crypto.randomUUID()}`, type, title: '', height: { mode: 'AUTO' } }
  if (type === 'CONTAINER') node.children = []
  if (type === 'BASIC_DATA') Object.assign(node, { title: '基础数据', columns: 2, items: [] })
  if (type === 'RELATION_LIST') Object.assign(node, {
    title: relation ? defaultRelationListTitle(relation) : '', relationId: relation?.id || '',
    listCode: 'DEFAULT', visible: true
  })
  if (type === 'TABS') node.tabs = [{ id: `tab-${crypto.randomUUID()}`, title: '标签1', nodes: [] }]
  return node
}
function cloneStructure(candidate: any) { return makeNode(candidate.type) }
function cloneRelationList(candidate: any) { return makeNode('RELATION_LIST', relationById(candidate.relationId)) }
function addStructure(type: string) {
  const node = makeNode(type)
  structure.value.push(node)
  select({ type: 'node', node })
  if (type === 'BASIC_DATA') paletteTab.value = 'fields'
  structureChanged()
}
function addRelationList(candidate: any) {
  if (usedRelationIds.value.has(candidate.relationId)) return
  const node = cloneRelationList(candidate)
  structure.value.push(node)
  select({ type: 'node', node })
  structureChanged()
}
function addTabContent(payload: any) {
  if (payload.tab.nodes.length) return
  const node = makeNode(payload.type)
  payload.tab.nodes.push(node)
  select({ type: 'node', node })
  if (node.type === 'BASIC_DATA') paletteTab.value = 'fields'
  structureChanged()
}
function addTab(node: any) {
  node.tabs.push({ id: `tab-${crypto.randomUUID()}`, title: `标签${node.tabs.length + 1}`, nodes: [] })
  structureChanged()
}
function select(payload: any) {
  selection.value = payload
  if (payload.type === 'node' && payload.node.type === 'BASIC_DATA') paletteTab.value = 'fields'
}
function remove(payload: any) {
  if (payload.type === 'item') {
    payload.node.items.splice(payload.node.items.indexOf(payload.item), 1)
  } else {
    removeFromList(structure.value, payload.node)
    for (const node of allNodes.value.filter(item => item.type === 'TABS')) {
      for (const tab of node.tabs) removeFromList(tab.nodes, payload.node)
    }
  }
  selection.value = null
  structureChanged()
}
function removeFromList(list: any[], target: any) {
  const index = list.indexOf(target)
  if (index >= 0) list.splice(index, 1)
  for (const node of list) {
    if (node.type === 'CONTAINER') removeFromList(node.children || [], target)
    if (node.type === 'TABS') for (const tab of node.tabs) removeFromList(tab.nodes || [], target)
  }
}
function structureChanged() {
  const seen = new Set<string>()
  const dedupe = (nodes: any[]) => {
    for (let index = nodes.length - 1; index >= 0; index--) {
      const node = nodes[index]
      if (!node?.id || !structurePalette.some(definition => definition.type === node.type)) {
        nodes.splice(index, 1)
        continue
      }
      if (node.type === 'RELATION_LIST' && node.relationId) {
        if (seen.has(node.relationId)) nodes.splice(index, 1)
        else seen.add(node.relationId)
      }
      if (node.type === 'CONTAINER') dedupe(node.children || [])
      if (node.type === 'TABS') {
        for (const tab of node.tabs || []) {
          tab.nodes = (tab.nodes || []).filter((item: any) => ['BASIC_DATA', 'RELATION_LIST'].includes(item.type)).slice(0, 1)
          dedupe(tab.nodes)
        }
      }
    }
  }
  dedupe(structure.value)
  const current = selection.value
  if (current?.node && !allNodes.value.includes(current.node)) selection.value = null
  if (current?.item && !(current.node.items || []).includes(current.item)) selection.value = null
  if (current?.tab && !allNodes.value.some(node => (node.tabs || []).includes(current.tab))) selection.value = null
}
function fieldsChanged() {
  const current = selection.value
  if (current?.item && !(current.node.items || []).includes(current.item)) selection.value = null
}
function clampBasicSpans() {
  for (const item of selectedBasic.value?.items || []) item.span = Math.min(item.span || 1, selectedBasic.value.columns)
}
function baseCandidate(field: any) {
  return {
    kind: 'FIELD', fieldCode: field.fieldCode, field, fieldName: field.fieldName, fieldType: field.fieldType,
    label: '', itemKey: `field:${props.tableCode}.${field.fieldCode}`
  }
}
function relationCandidate(relation: any, field: any) {
  return {
    kind: 'RELATION_FIELD', relationId: relation.id, tableCode: field.tableCode, tableName: field.tableName,
    fieldCode: field.fieldCode, fieldName: field.fieldName, fieldType: field.fieldType, label: '',
    itemKey: `relation:${relation.id}:${field.tableCode}.${field.fieldCode}`
  }
}
function displayCandidates(): any[] {
  const result: any[] = allFields.value.map(baseCandidate)
  for (const relation of relations.value) {
    if (relation.relationType !== 'ONE_TO_ONE') continue
    const relatedCode = relatedTableCode(relation)
    const candidates = relationFields.value.filter(field => field.tableCode === relatedCode)
    result.push(...candidates.map(field => relationCandidate(relation, field)))
  }
  return result
}
function fieldIdentity(item: any) {
  return `${item.tableCode || props.tableCode}.${item.fieldCode}`
}

function isFieldGroupExpanded(key: string) {
  return expandedFieldGroups.value.has(key)
}

function toggleFieldGroup(key: string) {
  const expanded = new Set(expandedFieldGroups.value)
  if (expanded.has(key)) expanded.delete(key)
  else expanded.add(key)
  expandedFieldGroups.value = expanded
}

function cloneDisplayField(candidate: any) {
  return { ...candidate, span: ['TEXTAREA', 'IMAGE', 'FILE'].includes(candidate.fieldType)
    ? Math.min(2, selectedBasic.value?.columns || 2) : 1 }
}
function addDisplayField(candidate: any) {
  const basic = selectedBasic.value || allNodes.value.find(node => node.type === 'BASIC_DATA')
  if (!basic) {
    ElMessage.warning('请先添加并选择基础数据组件')
    return
  }
  if (basic.items.some((item: any) => fieldIdentity(item) === fieldIdentity(candidate))) return
  const item = cloneDisplayField(candidate)
  basic.items.push(item)
  select({ type: 'item', node: basic, item })
}
function inlineRelationItems(relationId: string) {
  return allNodes.value.filter(node => node.type === 'BASIC_DATA')
    .flatMap(node => node.items || []).filter(item => item.kind === 'RELATION_FIELD' && item.relationId === relationId)
}
function inlineRelationItemsAll() {
  return allNodes.value.filter(node => node.type === 'BASIC_DATA')
    .flatMap(node => node.items || []).filter(item => item.kind === 'RELATION_FIELD').map(item => item.relationId)
}
function relationConfigFor(id: string) {
  if (!relationConfigs.value[id]) relationConfigs.value[id] = { childItems: [] }
  return relationConfigs.value[id]
}
function relationChanged() {
  if (!selectedNode.value) return
  selectedNode.value.listCode = 'DEFAULT'
  selectedNode.value.title = defaultRelationListTitle(selectedRelation.value)
  loadSelectedListLayout()
}
async function loadSelectedListLayout() {
  const tableCode = selectedRelatedTable.value?.tableCode
  const listCode = selectedNode.value?.listCode || 'DEFAULT'
  if (!tableCode || relationListLayouts.value[`${tableCode}:${listCode}`]) return
  relationListLayouts.value[`${tableCode}:${listCode}`] = await layoutApi.getList(tableCode, listCode)
}
async function openRelatedDesigner() {
  const tableCode = selectedRelatedTable.value?.tableCode
  const listCode = selectedNode.value?.listCode || 'DEFAULT'
  if (!tableCode || saving.value) return
  await save()
  router.push(`/admin/tables/${tableCode}?tab=list&list=${encodeURIComponent(listCode)}`)
}
function relationById(id?: string) { return relations.value.find(relation => relation.id === id) }
function relationLabel(relation: any) {
  const direction = relation.direction === 'OUTGOING' ? '当前表发起' : '对方表发起'
  return `${relation.sourceTableName} → ${relation.targetTableName} · ${relation.relationType === 'ONE_TO_ONE' ? '一对一' : '一对多'} · ${direction}`
}
function relatedTable(relation?: any) {
  if (!relation) return null
  const outgoing = relation.direction === 'OUTGOING'
  return { tableCode: outgoing ? relation.targetTableCode : relation.sourceTableCode,
    tableName: outgoing ? relation.targetTableName : relation.sourceTableName }
}
function relatedTableCode(relation?: any) { return relatedTable(relation)?.tableCode || '' }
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
function nodeTypeLabel(type: string) {
  return structurePalette.find(item => item.type === type)?.label || type
}
function sampleValue(field: any) {
  if (field.fieldType === 'NUMBER') return 128
  if (field.fieldType === 'DATE') return '2026-11-27'
  if (field.fieldType === 'DATETIME') return '2026-11-27 10:30:00'
  if (field.fieldType === 'TIME') return '09:00:00'
  if (field.fieldType === 'TEXTAREA') return '这是一段较长的示例文本，用于确认详情中保持单行并在空间不足时显示省略号。'
  if (['ENUM', 'RELATION'].includes(field.fieldType)) return '示例选项'
  if (['IMAGE', 'FILE'].includes(field.fieldType)) return ''
  return '示例文本'
}
function sampleRelationValue(item: any) { return sampleValue({ fieldType: item.fieldType }) }

async function load() {
  loading.value = true
  try {
    const [detail, layout, items, detailList] = await Promise.all([
      tableApi.detail(props.tableCode), layoutApi.getDetail(props.tableCode, currentDetail.value),
      tableApi.relations(props.tableCode), layoutApi.listDetails(props.tableCode)
    ])
    tableName.value = detail.table.tableName
    expandedFieldGroups.value = new Set([props.tableCode])
    allFields.value = (detail.fields || []).filter((entry: any) =>
      !entry.field.isSystem && entry.field.status === 1 && !entry.tableRelationManaged).map((entry: any) => entry.field)
    relations.value = items
    details.value = detailList
    const tableCodes = [...new Set(items.flatMap((relation: any) => [relation.sourceTableCode, relation.targetTableCode]))]
    const relatedDetails = await Promise.all(tableCodes.map(code => tableApi.detail(code)))
    relationFields.value = relatedDetails.flatMap((related: any) => (related.fields || [])
      .filter((entry: any) => !entry.tableRelationManaged && !entry.field.isSystem && entry.field.status === 1)
      .map((entry: any) => ({
        key: `${related.table.tableCode}.${entry.field.fieldCode}`, tableCode: related.table.tableCode,
        tableName: related.table.tableName, fieldCode: entry.field.fieldCode, fieldName: entry.field.fieldName,
        fieldType: entry.field.fieldType
      })))
    const relatedListOptions = await Promise.all(tableCodes.map(code => layoutApi.listLists(code)))
    relatedListsByTable.value = Object.fromEntries(tableCodes.map((code, index) => [code, relatedListOptions[index]]))
    const requests = tableCodes.flatMap((code, index) => relatedListOptions[index].map((item: any) =>
      layoutApi.getList(code, item.listCode).then((listLayout: any) => [`${code}:${item.listCode}`, listLayout] as const)))
    relationListLayouts.value = Object.fromEntries(await Promise.all(requests))
    relationConfigs.value = Object.fromEntries(items.map((relation: any) => [relation.id, {
      childItems: (layout.relations?.[relation.id]?.childItems || []).map((item: any) => ({ ...item }))
    }]))
    structure.value = hydrateNodes(layout.structure)
    selection.value = null
    paletteTab.value = 'structure'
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
  const unconfigured = relationListNodes.value.find(node => !node.relationId)
  if (unconfigured) {
    ElMessage.warning('请先为关联列表组件选择表关联')
    selection.value = { type: 'node', node: unconfigured }
    return
  }
  const configuredRelationIds = new Set<string>([
    ...inlineRelationItemsAll(),
    ...relationListNodes.value.map(node => node.relationId)
  ])
  saving.value = true
  try {
    await layoutApi.saveDetail(props.tableCode, {
      detailName: details.value.find(item => item.detailCode === currentDetail.value)?.detailName,
      structure: serializeNodes(structure.value),
      relations: Object.fromEntries([...configuredRelationIds].map(relationId => [
        relationId, { childItems: relationConfigFor(relationId).childItems }
      ]))
    }, currentDetail.value)
    ElMessage.success('详情布局已保存')
    await load()
  } finally {
    saving.value = false
  }
}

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
.toolbar-actions { display: flex; gap: 8px; margin-left: auto; }
.pane { min-height: 480px; }
.palette-tabs :deep(.el-tabs__header) { margin-bottom: 8px; }
.palette-tabs :deep(.el-tabs__nav-prev),
.palette-tabs :deep(.el-tabs__nav-next) { display: none; }
.palette-tabs :deep(.el-tabs__nav-scroll) { overflow: hidden; }
.palette-tabs :deep(.el-tabs__nav) { display: flex; width: 100%; }
.palette-tabs :deep(.el-tabs__item) { flex: 1; justify-content: center; min-width: 0; padding: 0 4px; }
.palette-tabs :deep(.el-tabs__content) { overflow: visible; }
.palette-hint { margin-bottom: 10px; color: #909399; font-size: 12px; line-height: 1.6; }
.structure-item { display: flex; align-items: flex-start; gap: 8px; margin-bottom: 8px; padding: 10px; border: 1px dashed #dcdfe6; border-radius: 6px; background: #fff; cursor: grab; }
.structure-item:hover { border-color: #409eff; color: #409eff; }
.structure-item .el-icon { margin-top: 2px; }
.structure-item div { display: flex; flex-direction: column; gap: 3px; }
.structure-item strong { color: #303133; font-size: 13px; }
.structure-item span { color: #909399; font-size: 12px; line-height: 1.5; }
.palette-section { margin-bottom: 12px; }
.palette-section-title { margin-bottom: 6px; color: #606266; font-size: 12px; font-weight: 600; line-height: 1.5; }
.field-palette { max-height: calc(100vh - 320px); overflow-y: auto; padding-right: 4px; }
.field-tree { max-height: calc(100vh - 320px); overflow-y: auto; padding-right: 4px; }
.field-tree-group { margin-bottom: 6px; border: 1px solid #ebeef5; border-radius: 6px; background: #fff; }
.field-tree-parent { display: flex; align-items: center; gap: 6px; width: 100%; padding: 8px; border: 0; border-radius: 6px; background: #f8fafc; color: #303133; font: inherit; font-size: 12px; text-align: left; cursor: pointer; }
.field-tree-parent:hover { background: #ecf5ff; }
.field-tree-parent .el-icon { flex: none; color: #909399; font-size: 12px; }
.field-tree-parent small { max-width: 42%; overflow: hidden; color: #909399; font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.field-tree-count { flex: none; margin-left: auto; padding: 1px 5px; border-radius: 8px; background: #e9eef5; color: #606266; font-size: 10px; }
.field-tree-children { min-height: 34px; margin: 2px 6px 6px 15px; padding-left: 9px; border-left: 1px solid #dcdfe6; }
.field-tree-children.empty { display: flex; align-items: center; justify-content: center; min-height: 52px; border: 1px dashed #dcdfe6; border-radius: 5px; }
.field-tree-children.empty::after { content: '拖回此处移除字段'; color: #a8abb2; font-size: 11px; }
.field-tree-item { display: flex; align-items: center; gap: 5px; margin: 4px 0; padding: 6px; border: 1px dashed #dcdfe6; border-radius: 5px; background: #fff; font-size: 12px; cursor: grab; }
.field-tree-item .el-tag { flex: none; }
.field-tree-item small { max-width: 38%; overflow: hidden; color: #909399; font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.field-tree-item:hover { border-color: #409eff; color: #409eff; }
.field-tree-empty { padding: 0 8px 8px; color: #a8abb2; font-size: 11px; text-align: center; }
.available-field { display: flex; align-items: center; gap: 6px; margin-bottom: 7px; padding: 8px; border: 1px dashed #dcdfe6; border-radius: 5px; background: #fff; font-size: 13px; cursor: grab; }
.available-field:hover { border-color: #409eff; color: #409eff; }
.field-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.designer-main { width: 100%; }
.canvas-pane { min-height: calc(100vh - 170px); }
.canvas-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.muted { color: #909399; font-size: 12px; }
.root-canvas { display: flex; flex-direction: column; min-height: 360px; padding: 8px; border: 1px dashed #dcdfe6; border-radius: 6px; background: #f8fafc; }
.root-canvas.empty { align-items: center; justify-content: center; }
.root-canvas > :deep(.designer-node) { flex-shrink: 0; }
.designer-main :deep(.designer-node) { margin-bottom: 8px; border-radius: 6px; }
.designer-main :deep(.node-heading) { gap: 6px; min-height: 34px; padding: 5px 8px; }
.designer-main :deep(.node-heading strong) { font-size: 12px; }
.designer-main :deep(.node-heading .muted) { font-size: 11px; }
.designer-main :deep(.node-children) { min-height: 50px; padding: 7px; }
.designer-main :deep(.node-empty) { padding: 14px 8px 5px; font-size: 11px; }
.designer-main :deep(.designer-grid::after) { min-height: 30px; }
.designer-main :deep(.designer-grid.empty) { margin: 7px; }
.designer-main :deep(.relation-preview) { padding: 6px; }
.designer-main :deep(.relation-preview-empty) { min-height: 70px; font-size: 11px; }
.designer-main :deep(.tab-bar) { gap: 6px; padding: 5px 8px 0; }
.designer-main :deep(.detail-tabs .el-tabs__item) { height: 30px; line-height: 30px; }
.designer-main :deep(.designer-tab) { margin: 7px; }
.designer-main :deep(.tab-content) { min-height: 50px; padding: 6px; }
.designer-main :deep(.tab-empty) { gap: 6px; padding: 0 6px 7px; }
@media (max-width: 900px) {
  .toolbar-actions { margin-left: 0; }
  .canvas-heading .muted { display: none; }
}
</style>
