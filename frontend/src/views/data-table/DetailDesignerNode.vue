<template>
  <div v-if="node.type === 'CONTAINER'" class="designer-node container-node"
       :class="{ active: selectedId === node.id, 'height-limited': constrainsHeight }" :style="nodeStyle(node)"
       @click.stop="selectNode(node)">
    <div class="node-heading">
      <el-icon class="drag-handle"><Rank /></el-icon>
      <el-tag size="small" type="info">布局容器</el-tag>
      <strong>{{ node.title || '未命名容器' }}</strong>
      <span class="muted">{{ node.children?.length || 0 }} 个组件</span>
      <el-icon class="node-remove" title="移除容器" @click.stop="removeNode(node)"><Close /></el-icon>
    </div>
    <draggable v-model="node.children" :group="{ name: 'detail-structure', pull: true, put: true }"
               item-key="id" class="node-children" :class="{ empty: !node.children?.length }"
               @change="emit('changed')">
      <template #item="{ element }">
        <DetailDesignerNode :node="element" :relations="relations" :sections="sections" :selected-id="selectedId"
                            :height-constrained="constrainsHeight"
                            :selected-item="selectedItem" :selected-tab="selectedTab"
                            @select="emit('select', $event)" @remove="emit('remove', $event)"
                            @changed="emit('changed')" @add-tab-content="emit('add-tab-content', $event)" />
      </template>
    </draggable>
    <div v-if="!node.children?.length" class="node-empty">拖入组件；容器可继续嵌套容器</div>
  </div>

  <div v-else-if="node.type === 'BASIC_DATA'" class="designer-node basic-node"
       :class="{ active: selectedId === node.id, 'height-limited': constrainsHeight }" :style="nodeStyle(node)"
       @click.stop="selectNode(node)">
    <div class="node-heading">
      <el-icon class="drag-handle"><Rank /></el-icon>
      <el-tag size="small" type="primary">基础数据</el-tag>
      <strong>{{ node.title || '基础数据' }}</strong>
      <span class="muted">{{ node.items?.length || 0 }} 个字段 · {{ node.columns }} 列</span>
      <el-icon class="node-remove" title="移除基础数据" @click.stop="removeNode(node)"><Close /></el-icon>
    </div>
    <draggable v-model="node.items" :group="{ name: 'detail-fields', pull: true, put: true }"
               item-key="itemKey" :style="gridStyle(node)" class="designer-grid" :class="{ empty: !node.items?.length }"
               @change="emit('changed')">
      <template #item="{ element }">
        <DetailField :field="element" :label="element.label || element.fieldName"
                     :value="element.fieldType === 'TEXTAREA' ? '第一行示例内容\n第二行示例内容，用于预览多行展示效果' : '示例内容'"
                     :span="Math.min(element.span || 1, node.columns)" :columns="node.columns"
                     :selected="selectedItem === element" designer
                     @select="selectItem(node, element)" @remove="removeItem(node, element)" />
      </template>
    </draggable>
    <div v-if="!node.items?.length" class="node-empty">从左侧「基础字段」拖入字段</div>
  </div>

  <div v-else-if="node.type === 'RELATION_LIST'" class="designer-node relation-node"
       :class="{ active: selectedId === node.id, 'height-limited': constrainsHeight }" :style="nodeStyle(node)"
       @click.stop="selectNode(node)">
    <div class="node-heading">
      <el-icon class="drag-handle"><Rank /></el-icon>
      <el-tag size="small" :type="relationKind(relationById(node.relationId)) === 'CHILD_LIST' ? 'success' : 'warning'">关联列表</el-tag>
      <strong>{{ node.title || '选择关联' }}</strong>
      <span class="muted">{{ relatedTableLabel(relationById(node.relationId)) }}</span>
      <el-icon class="node-remove" title="移除关联列表" @click.stop="removeNode(node)"><Close /></el-icon>
    </div>
    <div class="relation-preview" @click.stop>
      <RelationDataList v-if="node.visible !== false && section?.listLayout" :section="section"
                        :current-table-code="''" :current-record-id="'preview'" preview
                        :fill-height="effectiveHeightLimited" />
      <div v-else class="relation-preview-empty">{{ node.visible === false ? '列表已隐藏，可在右侧重新开启' : '选择表关联后展示对应列表设计' }}</div>
    </div>
  </div>

  <div v-else-if="node.type === 'TABS'" class="designer-node tabs-node"
       :class="{ active: selectedId === node.id, 'height-limited': constrainsHeight }" :style="nodeStyle(node)"
       @click.stop="selectNode(node)">
    <div class="node-heading">
      <el-icon class="drag-handle"><Rank /></el-icon>
      <el-tag size="small" type="success">多标签栏</el-tag>
      <strong>{{ node.title || '多标签栏' }}</strong>
      <span class="muted">{{ node.tabs?.length || 0 }} 个标签</span>
      <el-icon class="node-remove" title="移除多标签栏" @click.stop="removeNode(node)"><Close /></el-icon>
    </div>
    <div class="tab-bar" @click.stop>
      <el-tabs v-model="activeTabId" class="detail-tabs" @tab-change="activateTab">
        <el-tab-pane v-for="tab in node.tabs || []" :key="tab.id" :name="tab.id">
          <template #label>
            <span class="tab-label">{{ tab.title || '未命名标签' }}</span>
            <el-icon v-if="node.tabs.length > 1" class="tab-remove" title="移除标签"
                     @click.stop.prevent="removeTab(node, tab)"><Close /></el-icon>
          </template>
        </el-tab-pane>
      </el-tabs>
      <el-button size="small" plain @click="addTab(node)">新增标签</el-button>
    </div>
    <div v-if="currentTab" class="designer-tab" :class="{ active: selectedTab === currentTab }"
         @click.stop="selectTab(node, currentTab)">
      <draggable v-model="currentTab.nodes" :group="{ name: 'detail-structure', pull: true, put: true }"
                 item-key="id" class="tab-content" :class="{ empty: !currentTab.nodes?.length }"
                 @change="emit('changed')">
        <template #item="{ element }">
          <DetailDesignerNode :node="element" :relations="relations" :sections="sections" :selected-id="selectedId"
                              :height-constrained="constrainsHeight"
                              :selected-item="selectedItem" :selected-tab="selectedTab"
                              @select="emit('select', $event)" @remove="emit('remove', $event)"
                              @changed="emit('changed')" @add-tab-content="emit('add-tab-content', $event)" />
        </template>
      </draggable>
      <div v-if="!currentTab.nodes?.length" class="tab-empty">
        <el-button size="small" plain @click.stop="emit('add-tab-content', { tab: currentTab, type: 'BASIC_DATA' })">添加基础数据</el-button>
        <el-button size="small" plain @click.stop="emit('add-tab-content', { tab: currentTab, type: 'RELATION_LIST' })">添加关联列表</el-button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import DetailField from '@/components/dynamic/DetailField.vue'
import RelationDataList from '@/components/dynamic/RelationDataList.vue'
import draggable from 'vuedraggable'

function containsFullHeight(node: any): boolean {
  if (node?.height?.mode === 'FULL') return true
  if (node?.height?.mode === 'FIXED') return false
  if (node?.type === 'RELATION_LIST' && [false, 0, 'false', '0'].includes(node.visible)) return false
  if (node?.type === 'CONTAINER') return (node.children || []).some(containsFullHeight)
  if (node?.type === 'TABS') return (node.tabs || []).some((tab: any) => (tab.nodes || []).some(containsFullHeight))
  return false
}

const props = defineProps<{
  node: any
  relations: any[]
  sections?: any[]
  selectedId?: string
  selectedItem?: any
  selectedTab?: any
  heightConstrained?: boolean
}>()
const emit = defineEmits(['select', 'remove', 'changed', 'add-tab-content'])
const activeTabId = ref(props.node.tabs?.[0]?.id)
const currentTab = computed(() => props.node.tabs?.find((tab: any) => tab.id === activeTabId.value)
  || props.node.tabs?.[0])
watch(() => props.selectedTab, tab => {
  if (tab && props.node.tabs?.some((candidate: any) => candidate.id === tab.id)) activeTabId.value = tab.id
})

const section = computed(() => props.sections?.find(item => item.id === props.node.relationId))
const effectiveHeightLimited = computed(() => props.node.height?.mode === 'FIXED'
  || (props.node.height?.mode === 'FULL' && props.heightConstrained))
const fillsForFullDescendant = computed(() => props.heightConstrained
  && props.node.height?.mode === 'AUTO' && containsFullHeight(props.node))
const constrainsHeight = computed(() => effectiveHeightLimited.value || fillsForFullDescendant.value)
function nodeStyle(node: any) {
  if (node.height?.mode === 'FIXED') return { height: `${node.height.px}px` }
  if (effectiveHeightLimited.value) return { height: '100%', minHeight: 0, flex: '1 1 auto' }
  if (fillsForFullDescendant.value) return { minHeight: 0, flex: '1 1 auto' }
  return {}
}
function selectNode(node: any) { emit('select', { type: 'node', node }) }
function selectItem(node: any, item: any) { emit('select', { type: 'item', node, item }) }
function selectTab(node: any, tab: any) { emit('select', { type: 'tab', node, tab }) }
function gridStyle(node: any) {
  const columns = Math.max(1, Number(node.columns) || 1)
  const count = node.items?.length || 0
  const rowHeight = columns >= 4 ? 30 : 34
  const rows = Math.floor(count / columns) + (count % columns === 0 ? 1 : 0)
  return {
    gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))`,
    gridAutoRows: `minmax(${rowHeight}px, auto)`,
    minHeight: `${Math.max(2, rows) * rowHeight + 1}px`
  }
}
function removeNode(node: any) { emit('remove', { type: 'node', node }) }
function removeItem(node: any, item: any) { emit('remove', { type: 'item', node, item }) }
function relationById(id?: string) { return props.relations.find(relation => relation.id === id) }
function relationKind(relation?: any) {
  if (relation?.relationType === 'ONE_TO_MANY') return relation.direction === 'OUTGOING' ? 'CHILD_LIST' : 'PARENT'
  return 'ONE_TO_ONE'
}
function relatedTableLabel(relation?: any) {
  if (!relation) return '未配置'
  const outgoing = relation.direction === 'OUTGOING'
  const name = outgoing ? relation.targetTableName : relation.sourceTableName
  const code = outgoing ? relation.targetTableCode : relation.sourceTableCode
  return `${name}（${code}）`
}
function addTab(node: any) {
  const tab = { id: `tab-${crypto.randomUUID()}`, title: `标签${node.tabs.length + 1}`, nodes: [] }
  node.tabs.push(tab)
  activeTabId.value = tab.id
  selectTab(node, tab)
  emit('changed')
}
function removeTab(node: any, tab: any) {
  if (node.tabs.length === 1) return
  const index = node.tabs.indexOf(tab)
  if (activeTabId.value === tab.id) activeTabId.value = node.tabs[index === 0 ? 1 : index - 1].id
  node.tabs.splice(index, 1)
  emit('changed')
}
function activateTab(tabId: string) {
  const tab = props.node.tabs?.find((candidate: any) => candidate.id === tabId)
  if (tab) selectTab(props.node, tab)
}
</script>

<style scoped>
.designer-node { min-width: 0; margin-bottom: 10px; border: 1px solid #dcdfe6; border-radius: 7px; background: #fff; }
.designer-node.height-limited { display: flex; flex-direction: column; overflow: hidden; }
.designer-node.active { border-color: #409eff; box-shadow: 0 0 0 1px #409eff22; }
.node-heading { display: flex; flex: none; align-items: center; gap: 8px; min-height: 38px; padding: 6px 9px; border-bottom: 1px solid #ebeef5; background: #fafafa; }
.node-heading strong { flex: 1; min-width: 0; overflow: hidden; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.muted { color: #909399; font-size: 12px; }
.drag-handle { flex: none; color: #909399; cursor: move; }
.node-remove { flex: none; padding: 3px; color: #f56c6c; border-radius: 50%; cursor: pointer; }
.node-remove:hover { background: #fef0f0; }
.node-children { min-height: 58px; padding: 9px; }
.height-limited .node-children { flex: 1; min-height: 0; overflow: auto; }
.node-children.empty, .designer-grid.empty, .tab-content.empty { border: 1px dashed #dcdfe6; border-radius: 5px; }
.node-children > :last-child, .designer-tab:last-child { margin-bottom: 0; }
.node-empty { padding: 18px 10px 7px; color: #909399; font-size: 12px; text-align: center; }
.designer-grid { display: grid; min-height: 58px; align-content: start; overflow: visible; border-top: 1px solid var(--el-border-color-lighter); border-left: 1px solid var(--el-border-color-lighter); }
.designer-grid::after { grid-column: 1 / -1; min-height: 38px; border-right: 1px solid var(--el-border-color-lighter); border-bottom: 1px solid var(--el-border-color-lighter); content: ''; }
.height-limited .designer-grid { flex: 1; min-height: 0; overflow: auto; }
.designer-grid.empty { margin: 9px; }
.designer-grid > :last-child { margin-bottom: 0; }
.relation-preview { flex: 1; min-width: 0; min-height: 0; padding: 8px; overflow: auto; }
.height-limited .relation-preview { overflow: hidden; }
.relation-preview :deep(.el-card) { margin-top: 0; }
.relation-preview-empty { display: flex; align-items: center; justify-content: center; min-height: 90px; color: #909399; font-size: 12px; }
.relation-node { padding-bottom: 2px; }
.tab-bar { display: flex; flex: none; align-items: center; gap: 8px; padding: 6px 9px 0; border-bottom: 1px solid var(--el-border-color-lighter); }
.detail-tabs { flex: 1; min-width: 0; }
.detail-tabs :deep(.el-tabs__header) { margin: 0; }
.detail-tabs :deep(.el-tabs__nav-wrap::after) { height: 1px; }
.detail-tabs :deep(.el-tabs__item) { height: 32px; line-height: 32px; }
.tab-label { display: inline-block; max-width: 140px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; vertical-align: middle; }
.tab-remove { margin-left: 6px; border-radius: 50%; color: #909399; vertical-align: middle; }
.tab-remove:hover { color: #f56c6c; background: #fef0f0; }
.designer-tab { display: flex; flex: 1; flex-direction: column; min-height: 0; margin: 9px; border: 1px solid #ebeef5; border-radius: 6px; }
.designer-tab.active { border-color: #79bbff; }
.tab-content { min-height: 55px; padding: 7px; }
.height-limited .tab-content { flex: 1; min-height: 0; overflow: auto; }
.tab-content > :last-child { margin-bottom: 0; }
.tab-empty { display: flex; justify-content: center; gap: 8px; padding: 0 7px 9px; }
@media (max-width: 1100px) {
  .node-heading .muted { display: none; }
}
</style>
