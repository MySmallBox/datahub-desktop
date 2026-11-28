<template>
  <div class="data-detail-content">
    <DetailNodeRenderer
      v-for="node in layout?.structure || []"
      :key="node.id"
      :node="node"
      :fields="fields"
      :record="record"
      :sections="sections"
      :file-names="fileNames"
      :preview="preview"
      :current-table-code="tableCode"
      :current-record-id="record?.id"
      :height-constrained="true"
    />
    <el-empty v-if="!layout?.structure?.length" description="尚未配置详情结构" :image-size="52" />
  </div>
</template>

<script setup lang="ts">
import DetailNodeRenderer from './DetailNodeRenderer.vue'

withDefaults(defineProps<{
  fields: any[]
  layout: any
  tableCode?: string
  record?: any
  sections?: any[]
  fileNames?: Record<string, string>
  preview?: boolean
}>(), {
  fields: () => [],
  tableCode: '',
  record: () => ({}),
  sections: () => [],
  fileNames: () => ({}),
  preview: false
})
</script>

<style scoped>
.data-detail-content { display: flex; flex-direction: column; min-height: 100%; }
</style>
