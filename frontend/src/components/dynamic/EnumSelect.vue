<template>
  <el-select
    :model-value="modelValue"
    :disabled="disabled || readonly"
    :clearable="config.allowClear !== false"
    filterable
    placeholder="请选择"
    style="width: 100%"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <el-option v-for="item in options" :key="item.itemCode" :label="item.itemName" :value="item.itemCode">
      <span>{{ item.itemName }}</span>
      <el-tag v-if="item.status !== 1" size="small" type="info" style="margin-left: 8px">已禁用</el-tag>
    </el-option>
  </el-select>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { dictApi } from '@/api/meta'

const props = defineProps<{
  modelValue?: string
  config: any
  disabled?: boolean
  readonly?: boolean
}>()
defineEmits(['update:modelValue'])

const items = ref<any[]>([])
const options = computed(() => {
  const enabled = items.value.filter(i => i.status === 1)
  const current = items.value.find(i => i.itemCode === props.modelValue && i.status !== 1)
  return current ? [current, ...enabled] : enabled
})

async function load() {
  if (!props.config?.dictCode) return
  try {
    items.value = await dictApi.items(props.config.dictCode)
  } catch {
    items.value = []
  }
}

watch(() => props.config?.dictCode, load)
onMounted(load)
</script>