<template>
  <div
    class="detail-field"
    :class="{ selected, designer, multiline: isMultiline, dense: columns >= 4 }"
    :style="{ gridColumn: `span ${span}` }"
    @click.stop="designer && emit('select')"
  >
    <div class="detail-label" :title="label">{{ label }}</div>
    <div v-if="isMultiline" class="detail-value text-value multiline">{{ textValue }}</div>
    <el-tooltip
      v-else-if="isTextField"
      :content="textValue"
      placement="top"
      effect="dark"
      :show-after="180"
      :hide-after="300"
      :enterable="true"
      popper-class="selectable-detail-tooltip"
    >
      <div class="detail-value text-value">{{ textValue }}</div>
    </el-tooltip>
    <FileValue
      v-else
      :value="value"
      :type="field.fieldType"
      :names="fileNames"
      compact
    />
    <el-icon v-if="designer" class="drag-handle"><Rank /></el-icon>
    <el-icon v-if="designer" class="detail-remove" title="移除字段" @click.stop="emit('remove')"><Close /></el-icon>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import FileValue from './FileValue.vue'

const props = withDefaults(defineProps<{
  field: any
  label?: string
  value?: any
  display?: any
  span?: number
  columns?: number
  fileNames?: Record<string, string>
  selected?: boolean
  designer?: boolean
}>(), {
  span: 1,
  columns: 2,
  fileNames: () => ({}),
  selected: false,
  designer: false
})
const emit = defineEmits(['select', 'remove'])
const label = computed(() => props.label || props.field?.fieldName || props.field?.fieldCode || '')
const isTextField = computed(() => !['IMAGE', 'FILE'].includes(props.field?.fieldType))
const isMultiline = computed(() => props.field?.fieldType === 'TEXTAREA')
const textValue = computed(() => {
  const value = props.display ?? props.value
  return value === null || value === undefined || value === '' ? '-' : String(value)
})
</script>

<style scoped>
.detail-field { position: relative; display: flex; align-items: center; min-width: 0; min-height: 38px; box-sizing: border-box; border-right: 1px solid #ebeef5; border-bottom: 1px solid #ebeef5; background: #fff; font-size: 13px; transition: background-color 0.15s ease; }
.detail-field:hover { background: #f8fbff; }
.detail-field.multiline { align-items: stretch; }
.detail-label { display: flex; align-items: center; flex: none; width: 92px; min-height: 38px; padding: 7px 9px; box-sizing: border-box; color: #64748b; background: #f7f9fc; font-weight: 500; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.detail-value { display: flex; align-items: center; flex: 1; min-width: 0; padding: 6px 9px; overflow: hidden; color: #1f2d3d; font-weight: 500; line-height: 20px; white-space: nowrap; text-overflow: ellipsis; }
.detail-value.multiline { display: block; height: auto; overflow: visible; font-weight: 400; line-height: 1.65; white-space: pre-wrap; overflow-wrap: anywhere; word-break: break-word; }
.detail-field.designer { min-height: 34px; font-size: 12px; }
.detail-field.designer .detail-label { width: 80px; min-height: 34px; padding: 5px 7px; }
.detail-field.designer .detail-value { padding: 5px 7px; line-height: 18px; }
.detail-field.dense { min-height: 32px; font-size: 12px; }
.detail-field.dense .detail-label { width: 64px; min-height: 32px; padding: 4px 6px; }
.detail-field.dense .detail-value { padding: 4px 6px; line-height: 16px; }
.detail-field.designer.dense { min-height: 30px; font-size: 11px; }
.detail-field.designer.dense .detail-label { width: 60px; min-height: 30px; padding: 4px 5px; }
.detail-field.designer.dense .detail-value { padding: 4px 5px; line-height: 15px; }
.detail-field.selected { z-index: 2; outline: 2px solid var(--el-color-primary); outline-offset: -2px; }
.drag-handle { position: absolute; top: 2px; left: 2px; z-index: 3; padding: 2px; color: #909399; background: #fff; border-radius: 3px; cursor: move; opacity: 0; }
.detail-field:hover .drag-handle, .detail-field.selected .drag-handle { opacity: 1; }
.detail-remove { position: absolute; top: 2px; right: 2px; z-index: 3; padding: 2px; color: #f56c6c; background: #fff; border-radius: 3px; cursor: pointer; opacity: 0; }
.detail-field:hover .detail-remove, .detail-field.selected .detail-remove { opacity: 1; }
.detail-remove:hover { background: #fef0f0; }
:global(.selectable-detail-tooltip) { max-width: min(640px, 70vw); max-height: 50vh; overflow: auto; color: #fff; line-height: 1.6; white-space: pre-wrap; word-break: break-word; user-select: text; cursor: text; }
</style>
