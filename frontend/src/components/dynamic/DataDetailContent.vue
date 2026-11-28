<template>
  <div class="data-detail-content">
    <section v-for="(group, index) in groups" :key="index" class="detail-group">
      <h4 class="group-title">{{ group.title || '基本信息' }}</h4>
      <div class="detail-grid" :style="{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }">
        <DetailField
          v-for="item in groupItems(group)"
          :key="groupItemKey(item)"
          :field="resolvedItem(item).field"
          :label="resolvedItem(item).label"
          :value="resolvedItem(item).value"
          :display="resolvedItem(item).display"
          :span="itemSpan(item)"
          :columns="columns"
          :file-names="fileNames"
        />
      </div>
      <el-empty v-if="!groupItems(group).length" description="尚未配置展示字段" :image-size="42" />
      <template v-for="config in groupRelationLists(group)" :key="config.relationId">
        <el-card v-if="relationSection(config.relationId) && ![false, 0, 'false', '0'].includes(config.visible)"
                 class="relation-section" shadow="never">
        <template #header>
          <div class="relation-header">
            <span>{{ config.title || relationSection(config.relationId).title }}</span>
            <el-tag size="small" :type="relationSection(config.relationId).listLayout ? 'success' : relationSection(config.relationId).kind === 'CHILD_LIST' ? 'info' : 'primary'">
              {{ relationSection(config.relationId).listLayout ? relationListLabel(relationSection(config.relationId)) : relationSection(config.relationId).kind === 'CHILD_LIST' ? '旧版子表列表' : relationSection(config.relationId).kind === 'PARENT' ? '所属主表' : '一对一关联' }}
            </el-tag>
          </div>
        </template>
        <RelationDataList
          v-if="relationSection(config.relationId).listLayout"
          :section="relationSection(config.relationId)"
          :current-table-code="tableCode"
          :current-record-id="record?.id"
          :preview="preview"
        />
        <el-alert v-if="!relationSection(config.relationId).listLayout && relationSection(config.relationId).truncated" type="info" :closable="false" class="relation-alert"
                  :title="`子表共 ${relationSection(config.relationId).total} 条，当前仅展示前 ${relationSection(config.relationId).rows.length} 条`" />
        <el-table v-if="!relationSection(config.relationId).listLayout && relationSection(config.relationId).kind === 'CHILD_LIST' && relationSection(config.relationId).rows?.length && relationSection(config.relationId).columns?.length"
                  :data="relationSection(config.relationId).rows" border stripe size="small" class="relation-table">
          <el-table-column
            v-for="column in relationSection(config.relationId).columns"
            :key="column.key"
            :label="column.label"
            min-width="120"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <FileValue
                v-if="column.fieldType === 'IMAGE' || column.fieldType === 'FILE'"
                :value="row.values?.[column.key]"
                :type="column.fieldType"
                :names="fileNames"
                compact
              />
              <span v-else class="relation-text" :title="relationCell(row, column)">{{ relationCell(row, column) }}</span>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else-if="!relationSection(config.relationId).listLayout && relationSection(config.relationId).kind === 'CHILD_LIST' && relationSection(config.relationId).rows?.length"
                  description="请配置子表展示字段" :image-size="46" />
        <el-empty v-else-if="!relationSection(config.relationId).listLayout && relationSection(config.relationId).kind === 'CHILD_LIST'" description="暂无子表数据" :image-size="46" />
        <el-empty v-else-if="!relationSection(config.relationId).listLayout && relationSection(config.relationId).empty" description="尚未关联数据" :image-size="46" />
      </el-card>
      </template>
    </section>

    <el-card v-for="section in visibleSections" :key="section.id" class="relation-section" shadow="never">
      <template #header>
        <div class="relation-header">
          <span>{{ section.listConfig?.title || section.title }}</span>
          <el-tag size="small" :type="section.listLayout ? 'success' : section.kind === 'CHILD_LIST' ? 'info' : 'primary'">
            {{ section.listLayout ? relationListLabel(section) : section.kind === 'CHILD_LIST' ? '旧版子表列表' : section.kind === 'PARENT' ? '所属主表' : '一对一关联' }}
          </el-tag>
        </div>
      </template>
      <div v-if="section.displayItems?.length && !inlineRelationIds.has(section.id)" class="detail-grid relation-grid"
           :style="{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }">
        <DetailField
          v-for="item in section.displayItems"
          :key="item.key"
          :field="item"
          :label="item.label"
          :value="item.value"
          :display="relationDisplay(item)"
          :columns="columns"
          :file-names="fileNames"
        />
      </div>
    </el-card>

    <section v-if="showSystem" class="detail-group system-group">
      <h4 class="group-title">系统信息</h4>
      <div class="detail-grid" :style="{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }">
        <DetailField :field="{ fieldName: '创建时间', fieldType: 'TEXT' }" :value="record?.create_time" :columns="columns" />
        <DetailField :field="{ fieldName: '修改时间', fieldType: 'TEXT' }" :value="record?.update_time" :columns="columns" />
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import DetailField from './DetailField.vue'
import FileValue from './FileValue.vue'
import RelationDataList from './RelationDataList.vue'

const props = withDefaults(defineProps<{
  fields: any[]
  layout: any
  tableCode?: string
  record?: any
  sections?: any[]
  fileNames?: Record<string, string>
  showSystem?: boolean
  preview?: boolean
}>(), {
  fields: () => [],
  tableCode: '',
  record: () => ({}),
  sections: () => [],
  fileNames: () => ({}),
  showSystem: true,
  preview: false
})
const columns = computed(() => Math.min(7, Math.max(1, Number(props.layout?.columns) || 2)))
const groups = computed(() => props.layout?.groups || [])
const fieldMap = computed<Record<string, any>>(() => Object.fromEntries(
  props.fields.map(field => [field.fieldCode, field])))
const inlineRelationIds = computed(() => new Set<string>(groups.value.flatMap((group: any) =>
  (Array.isArray(group.items) ? group.items : []).filter((item: any) => item.kind === 'RELATION_FIELD')
    .map((item: any) => item.relationId))))
const visibleSections = computed(() => props.sections.filter(section => {
  if (section.listConfig || section.kind === 'CHILD_LIST') return false
  return Boolean(section.displayItems?.length && !inlineRelationIds.value.has(section.id))
}))
const relationItems = computed<Record<string, any>>(() => Object.fromEntries(
  props.sections.flatMap(section => (section.displayItems || []).map((item: any) => [
    `${section.id}:${item.tableCode}.${item.fieldCode}`, item
  ]))))

function groupItems(group: any) {
  if (Array.isArray(group.items)) return group.items
  return (group.fields || []).map((fieldCode: string) => ({ kind: 'FIELD', fieldCode, span: group.fieldSpans?.[fieldCode] || 1 }))
}

function groupRelationLists(group: any) {
  return Array.isArray(group.relationLists) ? group.relationLists : []
}

function relationSection(relationId: string) {
  return props.sections.find(section => section.id === relationId)
}

function groupItemKey(item: any) {
  return item.kind === 'RELATION_FIELD'
    ? `${item.relationId}:${item.tableCode}.${item.fieldCode}`
    : `field:${item.fieldCode}`
}

function resolvedItem(item: any) {
  if (item.kind === 'RELATION_FIELD') {
    const source = relationItems.value[groupItemKey(item)] || {}
    return {
      field: source,
      label: item.label || source.label || source.fieldName || item.fieldCode,
      value: source.value,
      display: relationDisplay(source)
    }
  }
  const field = fieldMap.value[item.fieldCode] || { fieldCode: item.fieldCode, fieldName: item.fieldCode }
  return {
    field,
    label: item.label || field.fieldName,
    value: props.record?.[item.fieldCode],
    display: displayValue(props.record, item.fieldCode)
  }
}

function itemSpan(item: any) {
  return Math.min(columns.value, Math.max(1, Number(item.span) || 1))
}

function displayValue(record: any, fieldCode: string) {
  const field = fieldMap.value[fieldCode]
  const value = record?.[fieldCode]
  if (field && ['RELATION', 'ENUM'].includes(field.fieldType)) return record?._display?.[fieldCode] ?? value
  return value
}

function relationDisplay(item: any) {
  return item.displayValue ?? item.value
}

function relationListLabel(section: any) {
  if (section.kind === 'CHILD_LIST') return '子表列表'
  if (section.kind === 'PARENT') return '父表列表'
  return section.direction === 'OUTGOING' ? '兄弟表列表' : '一对一关联列表'
}

function relationCell(row: any, column: any) {
  const value = row.displays?.[column.key] ?? row.values?.[column.key]
  return value === null || value === undefined || value === '' ? '-' : String(value)
}
</script>

<style scoped>
.detail-group { margin-bottom: 18px; }
.group-title { margin: 0 0 8px; color: #303133; font-size: 14px; font-weight: 600; }
.detail-grid { display: grid; overflow: hidden; border-top: 1px solid var(--el-border-color-lighter); border-left: 1px solid var(--el-border-color-lighter); border-radius: 4px; }
.relation-section { margin-bottom: 14px; }
.relation-section :deep(.el-card__body) { padding: 12px; }
.relation-header { display: flex; align-items: center; justify-content: space-between; gap: 12px; font-size: 14px; font-weight: 600; }
.relation-alert { margin-bottom: 10px; }
.relation-table { width: 100%; }
.relation-table :deep(.cell) { white-space: nowrap; }
.relation-text { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.system-group { margin-top: 18px; }
</style>
