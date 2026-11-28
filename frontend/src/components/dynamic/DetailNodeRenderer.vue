<template>
  <section v-if="node.type === 'CONTAINER'" class="detail-container"
           :class="{ 'height-limited': constrainsHeight }" :style="nodeStyle">
    <h4 v-if="node.title" class="detail-node-title">{{ node.title }}</h4>
    <div class="detail-container-content">
    <DetailNodeRenderer
      v-for="child in node.children || []"
      :key="child.id"
      :node="child"
      :fields="fields"
      :record="record"
      :sections="sections"
      :file-names="fileNames"
      :preview="preview"
      :current-table-code="currentTableCode"
      :current-record-id="currentRecordId"
      :height-constrained="constrainsHeight"
    />
    </div>
  </section>

  <section v-else-if="node.type === 'BASIC_DATA'" class="detail-basic"
         :class="{ 'height-limited': constrainsHeight }" :style="nodeStyle">
    <h4 v-if="node.title" class="detail-node-title">{{ node.title }}</h4>
    <div class="detail-grid" :class="{ 'height-limited': constrainsHeight }"
         :style="{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }">
      <DetailField
        v-for="item in node.items || []"
        :key="itemKey(item)"
        :field="resolvedField(item)"
        :label="item.label || resolvedField(item).fieldName"
        :value="resolvedValue(item)"
        :display="resolvedDisplay(item)"
        :span="itemSpan(item)"
        :columns="columns"
        :file-names="fileNames"
      />
    </div>
  </section>

  <el-card v-else-if="node.type === 'RELATION_LIST' && visible" class="relation-section"
           :class="{ 'height-limited': constrainsHeight }" :style="nodeStyle" shadow="never">
    <template #header>
      <div class="relation-header">
        <span>{{ node.title || section?.listConfig?.title || section?.title }}</span>
        <el-tag size="small" :type="section?.listLayout ? 'success' : 'primary'">
          {{ section?.listLayout ? relationListLabel(section) : '关联列表' }}
        </el-tag>
      </div>
    </template>
    <RelationDataList
      v-if="section?.listLayout"
      :section="section"
      :current-table-code="currentTableCode"
      :current-record-id="currentRecordId"
      :preview="preview"
      :fill-height="effectiveHeightLimited"
    />
    <el-empty v-else-if="!section" description="关联配置不可用" :image-size="46" />
  </el-card>

  <section v-else-if="node.type === 'TABS'" class="detail-tabs"
           :class="{ 'height-limited': constrainsHeight }" :style="nodeStyle">
    <h4 v-if="node.title" class="detail-node-title">{{ node.title }}</h4>
    <el-tabs v-if="node.tabs?.length" class="detail-tabs-inner">
      <el-tab-pane v-for="tab in node.tabs" :key="tab.id" :label="tab.title || '未命名标签'">
        <DetailNodeRenderer
          v-for="child in tab.nodes || []"
          :key="child.id"
          :node="child"
          :fields="fields"
          :record="record"
          :sections="sections"
          :file-names="fileNames"
          :preview="preview"
          :current-table-code="currentTableCode"
          :current-record-id="currentRecordId"
          :height-constrained="constrainsHeight"
        />
        <el-empty v-if="!tab.nodes?.length" description="此标签尚未配置内容" :image-size="42" />
      </el-tab-pane>
    </el-tabs>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import DetailField from './DetailField.vue'
import RelationDataList from './RelationDataList.vue'

function containsFullHeight(node: any): boolean {
  if (node?.height?.mode === 'FULL') return true
  if (node?.height?.mode === 'FIXED') return false
  if (node?.type === 'RELATION_LIST' && [false, 0, 'false', '0'].includes(node.visible)) return false
  if (node?.type === 'CONTAINER') return (node.children || []).some(containsFullHeight)
  if (node?.type === 'TABS') return (node.tabs || []).some((tab: any) => (tab.nodes || []).some(containsFullHeight))
  return false
}

const props = withDefaults(defineProps<{
  node: any
  fields: any[]
  record: any
  sections: any[]
  fileNames?: Record<string, string>
  preview?: boolean
  currentTableCode: string
  currentRecordId: string
  heightConstrained?: boolean
}>(), {
  fields: () => [],
  record: () => ({}),
  sections: () => [],
  fileNames: () => ({}),
  preview: false,
  currentTableCode: '',
  currentRecordId: '',
  heightConstrained: false
})

const columns = computed(() => Math.min(7, Math.max(1, Number(props.node.columns) || 2)))
const section = computed(() => props.sections.find(item => item.id === props.node.relationId))
const visible = computed(() => ![false, 0, 'false', '0'].includes(props.node.visible))
const effectiveHeightLimited = computed(() => props.node.height?.mode === 'FIXED'
  || (props.node.height?.mode === 'FULL' && props.heightConstrained))
const fillsForFullDescendant = computed(() => props.heightConstrained
  && props.node.height?.mode === 'AUTO' && containsFullHeight(props.node))
const constrainsHeight = computed(() => effectiveHeightLimited.value || fillsForFullDescendant.value)
const nodeStyle = computed(() => {
  if (props.node.height?.mode === 'FIXED') return { height: `${props.node.height.px}px` }
  if (effectiveHeightLimited.value) return { height: '100%', minHeight: 0, flex: '1 1 auto' }
  if (fillsForFullDescendant.value) return { minHeight: 0, flex: '1 1 auto' }
  return {}
})
const fieldMap = computed<Record<string, any>>(() => Object.fromEntries(
  props.fields.map(field => [field.fieldCode, field])))
const relationItems = computed<Record<string, any>>(() => Object.fromEntries(
  props.sections.flatMap(item => (item.displayItems || []).map((field: any) => [
    `${item.id}:${field.tableCode}.${field.fieldCode}`, field
  ]))))

function itemKey(item: any) {
  return item.kind === 'RELATION_FIELD'
    ? `${item.relationId}:${item.tableCode}.${item.fieldCode}`
    : `field:${item.fieldCode}`
}

function resolvedField(item: any) {
  if (item.kind === 'RELATION_FIELD') return relationItems.value[itemKey(item)] || item
  return fieldMap.value[item.fieldCode] || item
}

function resolvedValue(item: any) {
  if (item.kind === 'RELATION_FIELD') return relationItems.value[itemKey(item)]?.value ?? null
  return props.record?.[item.fieldCode]
}

function resolvedDisplay(item: any) {
  if (item.kind === 'RELATION_FIELD') {
    const source = relationItems.value[itemKey(item)]
    return source?.displayValue ?? source?.value ?? null
  }
  const field = fieldMap.value[item.fieldCode]
  const value = props.record?.[item.fieldCode]
  if (field && ['RELATION', 'ENUM'].includes(field.fieldType)) {
    return props.record?._display?.[item.fieldCode] ?? value
  }
  return value
}

function itemSpan(item: any) {
  return Math.min(columns.value, Math.max(1, Number(item.span) || 1))
}

function relationListLabel(item: any) {
  if (item.kind === 'CHILD_LIST') return '子表列表'
  if (item.kind === 'PARENT') return '父表列表'
  return item.direction === 'OUTGOING' ? '兄弟表列表' : '一对一关联列表'
}
</script>

<style scoped>
.detail-container, .detail-basic, .detail-tabs, .relation-section { box-sizing: border-box; min-width: 0; }
.height-limited { display: flex; flex-direction: column; overflow: hidden; }
.detail-node-title { flex: none; margin: 0 0 6px; color: #303133; font-size: 14px; font-weight: 600; }
.detail-container-content { display: flex; flex: 1; flex-direction: column; min-height: 0; overflow: auto; }
.detail-container { margin-bottom: 10px; }
.detail-basic { margin-bottom: 10px; padding: 10px; border: 1px solid var(--el-border-color-lighter); border-radius: 8px; background: #fff; box-shadow: 0 2px 8px rgba(31, 45, 61, 0.04); }
.detail-basic .detail-node-title { display: flex; align-items: center; gap: 7px; margin-bottom: 9px; color: #1f2d3d; line-height: 20px; }
.detail-basic .detail-node-title::before { width: 3px; height: 14px; border-radius: 2px; background: #409eff; content: ''; }
.detail-grid { display: grid; align-content: start; overflow: hidden; border: 1px solid #e4e7ed; border-radius: 6px; background: #fff; }
.detail-grid.height-limited { flex: 1; min-height: 0; overflow: auto; }
.relation-section { margin-bottom: 10px; }
.relation-section :deep(.el-card__header) { flex: none; padding: 10px 12px; }
.relation-section :deep(.el-card__body) { flex: 1; min-height: 0; padding: 8px; overflow: auto; }
.relation-section.height-limited :deep(.el-card__body) { display: flex; overflow: hidden; }
.relation-section.height-limited :deep(.relation-data-list) { flex: 1; min-height: 0; }
.relation-section :deep(.relation-data-list > div > .el-card) { margin-top: 8px; }
.relation-section :deep(.relation-data-list > div > .el-card:first-child) { margin-top: 0; }
.relation-section :deep(.query-card .el-card__body) { padding: 10px 10px 0; }
.relation-header { display: flex; align-items: center; justify-content: space-between; gap: 12px; font-size: 14px; font-weight: 600; }
.detail-tabs { margin-bottom: 10px; }
.detail-tabs-inner { display: flex; flex: 1; flex-direction: column; min-height: 0; }
.detail-tabs-inner :deep(.el-tabs__header) { flex: none; }
.detail-tabs-inner :deep(.el-tabs__content) { flex: 1; min-height: 0; padding-top: 12px; overflow: auto; }
.detail-tabs-inner :deep(.el-tab-pane) { display: flex; flex-direction: column; height: 100%; box-sizing: border-box; }
</style>
