<template>
  <div v-if="node.type === 'CONTAINER'" class="designer-node container-node"
       :class="{ active: selectedId === node.id }" @click.stop="selectNode(node)">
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
        <DetailDesignerNode :node="element" :relations="relations" :selected-id="selectedId"
                            :selected-item="selectedItem" :selected-tab="selectedTab"
                            @select="emit('select', $event)" @remove="emit('remove', $event)"
                            @changed="emit('changed')" @add-tab-content="emit('add-tab-content', $event)" />
      </template>
    </draggable>
    <div v-if="!node.children?.length" class="node-empty">拖入组件；容器可继续嵌套容器</div>
  </div>

  <div v-else-if="node.type === 'BASIC_DATA'" class="designer-node basic-node"
       :class="{ active: selectedId === node.id }" @click.stop="selectNode(node)">
    <div class="node-heading">
      <el-icon class="drag-handle"><Rank /></el-icon>
      <el-tag size="small" type="primary">基础数据</el-tag>
      <strong>{{ node.title || '基础数据' }}</strong>
      <span class="muted">{{ node.items?.length || 0 }} 个字段 · {{ node.columns }} 列</span>
      <el-icon class="node-remove" title="移除基础数据" @click.stop="removeNode(node)"><Close /></el-icon>
    </div>
    <draggable v-model="node.items" :group="{ name: 'detail-fields', pull: true, put: true }"
               item-key="itemKey" class="designer-grid" :class="{ empty: !node.items?.length }"
               :style="gridStyle(node)"
               @change="emit('changed')">
      <template #item="{ element }">
        <DetailField :field="element" :label="element.label || element.fieldName" value="示例内容"
                     :span="Math.min(element.span || 1, node.columns)" :columns="node.columns"
                     :selected="selectedItem === element" designer
                     @select="selectItem(node, element)" @remove="removeItem(node, element)" />
      </template>
    </draggable>
    <div v-if="!node.items?.length" class="node-empty">从左侧「基础字段」拖入字段</div>
  </div>

  <div v-else-if="node.type === 'RELATION_LIST'" class="designer-node relation-node"
       :class="{ active: selectedId === node.id }" @click.stop="selectNode(node)">
    <div class="node-heading">
      <el-icon class="drag-handle"><Rank /></el-icon>
      <el-tag size="small" :type="relationKind(relationById(node.relationId)) === 'CHILD_LIST' ? 'success' : 'warning'">关联列表</el-tag>
      <strong>{{ node.title || '选择关联' }}</strong>
      <span class="muted">{{ relatedTableCode(relationById(node.relationId)) || '未配置' }}</span>
      <el-switch v-model="node.visible" size="small" @click.stop />
      <el-icon class="node-remove" title="移除关联列表" @click.stop="removeNode(node)"><Close /></el-icon>
    </div>
  </div>

  <div v-else-if="node.type === 'TABS'" class="designer-node tabs-node"
       :class="{ active: selectedId === node.id }" @click.stop="selectNode(node)">
    <div class="node-heading">
      <el-icon class="drag-handle"><Rank /></el-icon>
      <el-tag size="small" type="success">多标签栏</el-tag>
      <strong>{{ node.title || '多标签栏' }}</strong>
      <span class="muted">{{ node.tabs?.length || 0 }} 个标签</span>
      <el-icon class="node-remove" title="移除多标签栏" @click.stop="removeNode(node)"><Close /></el-icon>
    </div>
    <div v-for="tab in node.tabs || []" :key="tab.id" class="designer-tab"
         :class="{ active: selectedTab === tab }" @click.stop="selectTab(node, tab)">
      <div class="tab-heading">
        <el-input v-model="tab.title" size="small" placeholder="标签名称" @click.stop />
        <span class="muted">一个标签仅一种内容</span>
        <el-icon class="node-remove" title="移除标签" @click.stop="removeTab(node, tab)"><Close /></el-icon>
      </div>
      <draggable v-model="tab.nodes" :group="{ name: 'detail-structure', pull: true, put: true }"
                 item-key="id" class="tab-content" :class="{ empty: !tab.nodes?.length }"
                 @change="emit('changed')">
        <template #item="{ element }">
          <DetailDesignerNode :node="element" :relations="relations" :selected-id="selectedId"
                              :selected-item="selectedItem" :selected-tab="selectedTab"
                              @select="emit('select', $event)" @remove="emit('remove', $event)"
                              @changed="emit('changed')" @add-tab-content="emit('add-tab-content', $event)" />
        </template>
      </draggable>
      <div v-if="!tab.nodes?.length" class="tab-empty">
        <el-button size="small" plain @click.stop="emit('add-tab-content', { tab, type: 'BASIC_DATA' })">添加基础数据</el-button>
        <el-button size="small" plain @click.stop="emit('add-tab-content', { tab, type: 'RELATION_LIST' })">添加关联列表</el-button>
      </div>
    </div>
    <el-button size="small" plain class="add-tab" @click.stop="addTab(node)">新增标签</el-button>
  </div>
</template>

<script setup lang="ts">
import DetailField from '@/components/dynamic/DetailField.vue'
import draggable from 'vuedraggable'

const props = defineProps<{
  node: any
  relations: any[]
  selectedId?: string
  selectedItem?: any
  selectedTab?: any
}>()
const emit = defineEmits(['select', 'remove', 'changed', 'add-tab-content'])

function selectNode(node: any) { emit('select', { type: 'node', node }) }
function selectItem(node: any, item: any) { emit('select', { type: 'item', node, item }) }
function selectTab(node: any, tab: any) { emit('select', { type: 'tab', node, tab }) }
function gridStyle(node: any) {
  const columns = Math.max(1, Number(node.columns) || 1)
  const count = node.items?.length || 0
  const rows = Math.floor(count / columns) + (count % columns === 0 ? 1 : 0)
  const rowHeight = columns >= 4 ? 32 : 38
  return {
    gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))`,
    gridAutoRows: `minmax(${rowHeight}px, auto)`,
    minHeight: `${Math.max(58, rows * rowHeight + 1)}px`
  }
}
function removeNode(node: any) { emit('remove', { type: 'node', node }) }
function removeItem(node: any, item: any) { emit('remove', { type: 'item', node, item }) }
function relationById(id?: string) { return props.relations.find(relation => relation.id === id) }
function relationKind(relation?: any) {
  if (relation?.relationType === 'ONE_TO_MANY') return relation.direction === 'OUTGOING' ? 'CHILD_LIST' : 'PARENT'
  return 'ONE_TO_ONE'
}
function relatedTableCode(relation?: any) {
  return relation?.direction === 'OUTGOING' ? relation.targetTableCode : relation?.sourceTableCode
}
function addTab(node: any) {
  node.tabs.push({ id: `tab-${crypto.randomUUID()}`, title: `标签${node.tabs.length + 1}`, nodes: [] })
  emit('changed')
}
function removeTab(node: any, tab: any) {
  if (node.tabs.length === 1) return
  node.tabs.splice(node.tabs.indexOf(tab), 1)
  emit('changed')
}
</script>

<style scoped>
.designer-node { margin-bottom: 10px; border: 1px solid #dcdfe6; border-radius: 7px; background: #fff; }
.designer-node.active { border-color: #409eff; box-shadow: 0 0 0 1px #409eff22; }
.node-heading { display: flex; align-items: center; gap: 8px; min-height: 38px; padding: 6px 9px; border-bottom: 1px solid #ebeef5; background: #fafafa; }
.node-heading strong { flex: 1; min-width: 0; overflow: hidden; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.muted { color: #909399; font-size: 12px; }
.drag-handle { flex: none; color: #909399; cursor: move; }
.node-remove { flex: none; padding: 3px; color: #f56c6c; border-radius: 50%; cursor: pointer; }
.node-remove:hover { background: #fef0f0; }
.node-children { min-height: 58px; padding: 9px; }
.node-children.empty, .designer-grid.empty, .tab-content.empty { border: 1px dashed #dcdfe6; border-radius: 5px; }
.node-children > :last-child, .designer-tab:last-child { margin-bottom: 0; }
.node-empty { padding: 18px 10px 7px; color: #909399; font-size: 12px; text-align: center; }
.designer-grid { display: grid; min-height: 58px; align-content: start; overflow: visible; border-top: 1px solid var(--el-border-color-lighter); border-left: 1px solid var(--el-border-color-lighter); }
.designer-grid.empty { margin: 9px; }
.designer-grid > :last-child { margin-bottom: 0; }
.relation-node { padding-bottom: 2px; }
.designer-tab { margin: 9px; border: 1px solid #ebeef5; border-radius: 6px; }
.designer-tab.active { border-color: #79bbff; }
.tab-heading { display: flex; align-items: center; gap: 8px; padding: 6px; border-bottom: 1px solid #ebeef5; }
.tab-heading .el-input { width: 180px; }
.tab-heading .muted { flex: 1; }
.tab-content { min-height: 55px; padding: 7px; }
.tab-content > :last-child { margin-bottom: 0; }
.tab-empty { display: flex; justify-content: center; gap: 8px; padding: 0 7px 9px; }
.add-tab { margin: 0 9px 9px; }
@media (max-width: 1100px) {
  .node-heading .muted { display: none; }
}
</style>
