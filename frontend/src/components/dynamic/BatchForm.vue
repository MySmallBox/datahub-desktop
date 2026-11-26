<template>
  <div>
    <div style="margin-bottom: 8px; display: flex; justify-content: space-between; align-items: center">
      <el-button size="small" type="primary" plain @click="addRow">
        <el-icon><Plus /></el-icon>&nbsp;添加一行
      </el-button>
      <span style="color: #909399; font-size: 12px">一行对应一条数据；全空行自动忽略</span>
    </div>
    <el-table :data="rows" border size="small" max-height="420">
      <el-table-column type="index" label="#" width="50" />
      <el-table-column v-for="item in columns" :key="item.fieldCode" :min-width="colWidth(item)">
        <template #header>
          <span>{{ item.label || item.field.fieldName }}</span>
          <span v-if="item.required" style="color: #f56c6c"> *</span>
        </template>
        <template #default="{ row }">
          <DynamicField
            :type="item.field.fieldType"
            :field-code="item.fieldCode"
            :table-code="tableCode"
            :config="parseConfig(item.field.config)"
            :model-value="row.values[item.fieldCode]"
            :readonly="item.readonly || lockedFields?.includes(item.fieldCode)"
            :disabled="item.disabled || lockedFields?.includes(item.fieldCode)"
            :initial-display="initialDisplay?.[item.fieldCode]"
            @update:model-value="(v: any) => (row.values[item.fieldCode] = v)"
          />
        </template>
      </el-table-column>
      <el-table-column v-if="hasErrors" label="错误" min-width="160">
        <template #default="{ row }">
          <span style="color: #f56c6c; font-size: 12px">{{ row.error }}</span>
        </template>
      </el-table-column>
      <el-table-column label="" width="60">
        <template #default="{ $index }">
          <el-button size="small" type="danger" link @click="rows.splice($index, 1)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div style="margin-top: 12px; display: flex; justify-content: flex-end; gap: 8px">
      <el-button @click="$emit('cancel')">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存全部行</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import DynamicField from './DynamicField.vue'
import { dataApi } from '@/api/meta'
import { resolveCreateDefault } from '@/utils/fieldDefaults'

const props = defineProps<{
  tableCode: string
  layout: any
  initial?: Record<string, any>
  initialDisplay?: Record<string, any>
  lockedFields?: string[]
  createRow?: (values: Record<string, any>) => Promise<any>
}>()
const emit = defineEmits(['cancel', 'saved'])

interface BatchRow {
  values: Record<string, any>
  error: string
}

const columns = computed(() =>
  (props.layout.items || []).filter((i: any) => i.visible && !i.readonly && !props.lockedFields?.includes(i.fieldCode)))
const saving = ref(false)
const hasErrors = computed(() => rows.value.some(r => r.error))

function newRow(): BatchRow {
  const values: Record<string, any> = { ...(props.initial || {}) }
  for (const item of columns.value) {
    const dv = resolveCreateDefault(item)
    values[item.fieldCode] = dv === undefined ? null : dv
  }
  for (const fieldCode of props.lockedFields || []) {
    values[fieldCode] = props.initial?.[fieldCode] ?? null
  }
  return { values, error: '' }
}

const rows = ref<BatchRow[]>([newRow(), newRow(), newRow()])

function addRow() {
  rows.value.push(newRow())
}

function colWidth(item: any): number {
  const t = item.field.fieldType
  if (t === 'TEXTAREA' || t === 'IMAGE' || t === 'FILE') return 220
  if (t === 'DATETIME') return 200
  if (t === 'RELATION' || t === 'ENUM') return 170
  return 150
}

function parseConfig(json?: string) {
  try { return JSON.parse(json || '{}') } catch { return {} }
}

function isEmptyRow(r: BatchRow): boolean {
  return Object.entries(r.values).every(([key, v]) =>
    props.lockedFields?.includes(key) || v === null || v === undefined || v === '')
}

async function submit() {
  const submitted = rows.value.filter(r => !isEmptyRow(r))
  if (!submitted.length) {
    ElMessage.warning('没有可保存的行')
    return
  }
  submitted.forEach(r => (r.error = ''))
  saving.value = true
  try {
    if (props.createRow) {
      let success = 0
      for (let i = 0; i < submitted.length; i++) {
        try {
          await props.createRow({ ...submitted[i].values })
          success++
        } catch (error: any) {
          submitted[i].error = error?.response?.data?.message || error?.message || '保存失败'
        }
      }
      const failedSet = new Set(submitted.filter(r => r.error))
      rows.value = rows.value.filter(r => isEmptyRow(r) || failedSet.has(r))
      if (failedSet.size) {
        ElMessage.warning(`成功 ${success} 条，失败 ${failedSet.size} 条，失败行已保留并标注原因`)
      } else {
        ElMessage.success(`已保存 ${success} 条`)
        emit('saved')
      }
      return
    }
    const res = await dataApi.batchCreate(props.tableCode, submitted.map(r => r.values))
    for (const err of res.errors || []) {
      const target = submitted[err.row - 1]
      if (target) target.error = err.message
    }
    const failedSet = new Set(submitted.filter(r => r.error))
    rows.value = rows.value.filter(r => isEmptyRow(r) || failedSet.has(r))
    if (res.failed > 0) {
      ElMessage.warning(`成功 ${res.success} 条，失败 ${res.failed} 条，失败行已保留并标注原因`)
    } else {
      ElMessage.success(`已保存 ${res.success} 条`)
      emit('saved')
    }
  } finally {
    saving.value = false
  }
}
</script>