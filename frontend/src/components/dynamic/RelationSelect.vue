<template>
  <el-select
    :model-value="selectValue"
    :disabled="disabled || readonly"
    :multiple="multiple"
    :allow-create="allowCreate"
    filterable
    remote
    clearable
    collapse-tags
    collapse-tags-tooltip
    :remote-method="search"
    :loading="loading"
    :placeholder="placeholder"
    style="width: 100%"
    @update:model-value="onChange"
  >
    <el-option v-for="opt in displayedOptions" :key="opt.id" :label="opt.display" :value="opt.id" />
  </el-select>
</template>

<script setup lang="ts">
import { computed, ref, onUnmounted, watch } from 'vue'
import { dataApi } from '@/api/meta'

const props = defineProps<{
  modelValue?: string | string[]
  tableCode: string
  fieldCode: string
  relationFieldCode?: string
  initialDisplay?: string
  disabled?: boolean
  readonly?: boolean
  multiple?: boolean
  allowCreate?: boolean
  placeholder?: string
}>()
const emit = defineEmits(['update:modelValue', 'change'])

const options = ref<any[]>([])
const selectedLabels = ref<Record<string, string>>({})
const loading = ref(false)
let requestVersion = 0

const selectedValues = computed(() => {
  const value = props.modelValue
  if (Array.isArray(value)) return value.map(String).filter(Boolean)
  if (value === undefined || value === null || value === '') return []
  const text = String(value)
  return props.multiple ? text.split(/[,，]/).map(item => item.trim()).filter(Boolean) : [text]
})

const selectValue = computed(() => props.multiple ? selectedValues.value : selectedValues.value[0])

const displayedOptions = computed(() => {
  const merged = new Map<string, { id: string; display: string }>()
  for (const option of options.value) {
    merged.set(option.id, { id: option.id, display: option.display })
  }
  for (const value of selectedValues.value) {
    if (!merged.has(value)) {
      merged.set(value, {
        id: value,
        display: selectedLabels.value[value] || (!props.multiple && props.initialDisplay) || value
      })
    }
  }
  return [...merged.values()]
})

async function search(keyword = '') {
  const version = ++requestVersion
  loading.value = true
  try {
    const result = await dataApi.relationOptions(
      props.tableCode, props.fieldCode, keyword, props.relationFieldCode
    )
    if (version === requestVersion) options.value = result
  } catch {
    if (version === requestVersion) options.value = []
  } finally {
    if (version === requestVersion) loading.value = false
  }
}

function onChange(value: string | string[] | undefined) {
  const values = Array.isArray(value) ? value.map(String) : value == null || value === '' ? [] : [String(value)]
  const labels: Record<string, string> = {}
  for (const selected of values) {
    labels[selected] = displayedOptions.value.find(option => option.id === selected)?.display || selected
  }
  selectedLabels.value = labels
  const next = props.multiple ? values : values[0]
  emit('update:modelValue', next)
  const option = values.length === 1 ? displayedOptions.value.find(item => item.id === values[0]) : undefined
  emit('change', next, option)
}

watch(
  () => [props.tableCode, props.fieldCode, props.relationFieldCode],
  () => {
    requestVersion += 1
    options.value = []
    selectedLabels.value = {}
    loading.value = false
    void search()
  },
  { immediate: true }
)

onUnmounted(() => { requestVersion += 1 })
</script>