<template>
  <el-input
    v-if="type === 'TEXT'"
    :model-value="modelValue"
    :maxlength="config.maxLength || 255"
    :placeholder="placeholder || '请输入'"
    :disabled="disabled || readonly"
    @update:model-value="$emit('update:modelValue', $event)"
  />
  <el-input
    v-else-if="type === 'TEXTAREA'"
    type="textarea"
    :rows="3"
    :model-value="modelValue"
    :maxlength="config.maxLength || 2000"
    :placeholder="placeholder || '请输入'"
    :disabled="disabled || readonly"
    @update:model-value="$emit('update:modelValue', $event)"
  />
  <el-input-number
    v-else-if="type === 'NUMBER'"
    :model-value="numValue"
    :precision="config.scale || 0"
    :min="config.allowNegative === false ? 0 : undefined"
    :placeholder="placeholder || '请输入'"
    :disabled="disabled || readonly"
    style="width: 100%"
    controls-position="right"
    @update:model-value="$emit('update:modelValue', $event)"
  />
  <el-input
    v-else-if="type === 'SERIAL'"
    :model-value="modelValue"
    :placeholder="placeholder || '保存时自动生成'"
    :disabled="disabled || readonly || !config.allowManual"
    @update:model-value="$emit('update:modelValue', $event)"
  />
  <el-date-picker
    v-else-if="type === 'DATE'"
    type="date"
    value-format="YYYY-MM-DD"
    :shortcuts="[{ text: '今天', value: new Date() }]"
    :model-value="modelValue"
    :placeholder="placeholder || '选择日期'"
    :disabled="disabled || readonly"
    style="width: 100%"
    @update:model-value="$emit('update:modelValue', $event)"
  />
  <el-date-picker
    v-else-if="type === 'DATETIME'"
    type="datetime"
    value-format="YYYY-MM-DD HH:mm:ss"
    :shortcuts="[{ text: '此刻', value: new Date() }]"
    :model-value="modelValue"
    :placeholder="placeholder || '选择日期时间'"
    :disabled="disabled || readonly"
    style="width: 100%"
    @update:model-value="$emit('update:modelValue', $event)"
  />
  <el-time-picker
    v-else-if="type === 'TIME'"
    value-format="HH:mm:ss"
    :model-value="modelValue"
    :placeholder="placeholder || '选择时间'"
    :disabled="disabled || readonly"
    style="width: 100%"
    @update:model-value="$emit('update:modelValue', $event)"
  />
  <EnumSelect
    v-else-if="type === 'ENUM'"
    :model-value="modelValue"
    :config="config"
    :disabled="disabled"
    :readonly="readonly"
    @update:model-value="$emit('update:modelValue', $event)"
  />
  <RelationSelect
    v-else-if="type === 'RELATION'"
    :model-value="modelValue"
    :table-code="tableCode"
    :field-code="fieldCode"
    :initial-display="initialDisplay"
    :disabled="disabled"
    :readonly="readonly"
    @update:model-value="$emit('update:modelValue', $event)"
    @change="(v: string, opt: any) => $emit('relation-change', v, opt)"
  />
  <FileUpload
    v-else-if="type === 'IMAGE'"
    kind="image"
    :model-value="modelValue"
    :config="config"
    :disabled="disabled"
    :readonly="readonly"
    @update:model-value="$emit('update:modelValue', $event)"
  />
  <FileUpload
    v-else-if="type === 'FILE'"
    kind="attachment"
    :model-value="modelValue"
    :config="config"
    :disabled="disabled"
    :readonly="readonly"
    @update:model-value="$emit('update:modelValue', $event)"
  />
  <el-input v-else :model-value="modelValue" disabled />
</template>

<script setup lang="ts">
import { computed } from 'vue'
import EnumSelect from './EnumSelect.vue'
import RelationSelect from './RelationSelect.vue'
import FileUpload from './FileUpload.vue'

const props = defineProps<{
  type: string
  fieldCode: string
  tableCode: string
  modelValue?: any
  config?: any
  placeholder?: string
  disabled?: boolean
  readonly?: boolean
  initialDisplay?: string
}>()
defineEmits(['update:modelValue', 'relation-change'])

const config = computed(() => props.config || {})
const numValue = computed(() => {
  if (props.modelValue === null || props.modelValue === undefined || props.modelValue === '') return undefined
  const n = Number(props.modelValue)
  return isNaN(n) ? undefined : n
})
</script>