<template>
  <el-select
    :model-value="modelValue"
    :disabled="disabled || readonly"
    filterable
    remote
    clearable
    :remote-method="search"
    :loading="loading"
    placeholder="输入关键词搜索"
    style="width: 100%"
    @update:model-value="onChange"
  >
    <el-option v-for="opt in options" :key="opt.id" :label="opt.display" :value="opt.id" />
  </el-select>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { dataApi } from '@/api/meta'

const props = defineProps<{
  modelValue?: string
  tableCode: string
  fieldCode: string
  initialDisplay?: string
  disabled?: boolean
  readonly?: boolean
}>()
const emit = defineEmits(['update:modelValue', 'change'])

const options = ref<any[]>([])
const loading = ref(false)

async function search(keyword?: string) {
  loading.value = true
  try {
    options.value = await dataApi.relationOptions(props.tableCode, props.fieldCode, keyword)
    ensureCurrent()
  } finally {
    loading.value = false
  }
}

function ensureCurrent() {
  if (props.modelValue && !options.value.some(o => o.id === props.modelValue)) {
    options.value.unshift({ id: props.modelValue, display: props.initialDisplay || props.modelValue })
  }
}

function onChange(v: string) {
  emit('update:modelValue', v)
  const opt = options.value.find(o => o.id === v)
  emit('change', v, opt)
}

onMounted(() => search())
</script>