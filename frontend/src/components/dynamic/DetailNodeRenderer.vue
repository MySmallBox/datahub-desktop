<template>
  <section v-if="node.type === 'CONTAINER'" class="detail-container">
    <h4 v-if="node.title" class="detail-node-title">{{ node.title }}</h4>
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
    />
  </section>

  <section v-else-if="node.type === 'BASIC_DATA'" class="detail-basic">
    <h4 v-if="node.title" class="detail-node-title">{{ node.title }}</h4>
    <div class="detail-grid" :style="{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }">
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

  <el-card v-else-if="node.type === 'RELATION_LIST' && visible" class="relation-section" shadow="never">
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
    />
    <el-empty v-else-if="!section" description="关联配置不可用" :image-size="46" />
  </el-card>

  <section v-else-if="node.type === 'TABS'" class="detail-tabs">
    <h4 v-if="node.title" class="detail-node-title">{{ node.title }}</h4>
    <el-tabs v-if="node.tabs?.length">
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

const props = withDefaults(defineProps<{
  node: any
  fields: any[]
  record: any
  sections: any[]
  fileNames?: Record<string, string>
  preview?: boolean
  currentTableCode: string
  currentRecordId: string
}>(), {
  fields: () => [],
  record: () => ({}),
  sections: () => [],
  fileNames: () => ({}),
  preview: false,
  currentTableCode: '',
  currentRecordId: ''
})

const columns = computed(() => Math.min(7, Math.max(1, Number(props.node.columns) || 2)))
const section = computed(() => props.sections.find(item => item.id === props.node.relationId))
const visible = computed(() => ![false, 0, 'false', '0'].includes(props.node.visible))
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
.detail-container { margin-bottom: 14px; }
.detail-node-title { margin: 0 0 8px; color: #303133; font-size: 14px; font-weight: 600; }
.detail-basic { margin-bottom: 14px; }
.detail-grid { display: grid; overflow: hidden; border-top: 1px solid var(--el-border-color-lighter); border-left: 1px solid var(--el-border-color-lighter); border-radius: 4px; }
.relation-section { margin-bottom: 14px; }
.relation-section :deep(.el-card__body) { padding: 12px; }
.relation-header { display: flex; align-items: center; justify-content: space-between; gap: 12px; font-size: 14px; font-weight: 600; }
.detail-tabs { margin-bottom: 14px; }
.detail-tabs :deep(.el-tabs__content) { padding-top: 12px; }
</style>
