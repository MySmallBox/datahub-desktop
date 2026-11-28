<template>
  <el-form ref="formRef" :model="values" :class="{ 'compact-form': compact }"
           :label-position="compact ? 'top' : 'left'" :label-width="formLabelWidth" :rules="rules">
    <el-row :gutter="compact ? 12 : 16">
      <template v-for="item in layout.items" :key="item.fieldCode">
        <el-col v-if="isVisible(item)" :span="colSpan(item)">
          <el-form-item :label="item.label || item.field.fieldName" :prop="item.fieldCode">
            <DynamicField
              :type="item.field.fieldType"
              :field-code="item.fieldCode"
              :table-code="tableCode"
              :model-value="values[item.fieldCode]"
              :config="parseConfig(item.field.config)"
              :placeholder="item.placeholder"
              :disabled="isDisabled(item)"
              :readonly="isReadonly(item)"
              :initial-display="initialDisplay?.[item.fieldCode]"
              @update:model-value="(v: any) => setValue(item.fieldCode, v)"
              @relation-change="(v: string) => onRelationChange(item, v)"
            />
          </el-form-item>
        </el-col>
      </template>
    </el-row>
  </el-form>
</template>

<script setup lang="ts">
import { ref, reactive, computed, watch } from 'vue'
import type { FormInstance } from 'element-plus'
import DynamicField from './DynamicField.vue'
import { dataApi } from '@/api/meta'
import { resolveCreateDefault } from '@/utils/fieldDefaults'

const props = defineProps<{
  tableCode: string
  layout: any
  scene: 'create' | 'edit'
  initial?: Record<string, any>
  initialDisplay?: Record<string, any>
  lockedFields?: string[]
  readonly?: boolean
  labelWidth?: string
}>()

const formRef = ref<FormInstance>()
const values = reactive<Record<string, any>>({})
const compact = computed(() => Number(props.layout.columns || 2) >= 3)
const formLabelWidth = computed(() => compact.value ? undefined : props.labelWidth || '110px')

watch([() => props.initial, () => props.lockedFields], ([v]) => {
  Object.keys(values).forEach(k => delete values[k])
  if (props.scene === 'create') {
    for (const item of props.layout.items || []) {
      const dv = resolveCreateDefault(item)
      if (dv !== undefined) values[item.fieldCode] = dv
    }
  }
  if (v) Object.assign(values, JSON.parse(JSON.stringify(v)))
  for (const fieldCode of props.lockedFields || []) {
    values[fieldCode] = v?.[fieldCode] ?? null
  }
}, { immediate: true, deep: false })

function parseConfig(json?: string) {
  try { return JSON.parse(json || '{}') } catch { return {} }
}

function sceneOverride(item: any, key: string): any {
  const sc = item.sceneConfig?.[props.scene]
  return sc && key in sc ? sc[key] : undefined
}

function isVisible(item: any): boolean {
  const ov = sceneOverride(item, 'visible')
  const base = ov !== undefined ? ov : item.visible
  if (!base) return false
  const vw = item.linkageConfig?.visibleWhen
  if (vw?.fieldCode) {
    const v = values[vw.fieldCode]
    switch (vw.op) {
      case 'EQ': return String(v ?? '') === String(vw.value ?? '')
      case 'NE': return String(v ?? '') !== String(vw.value ?? '')
      case 'IS_NULL': return v === null || v === undefined || v === ''
      case 'IS_NOT_NULL': return v !== null && v !== undefined && v !== ''
      default: return true
    }
  }
  return true
}

function isReadonly(item: any): boolean {
  if (props.readonly) return true
  const ov = sceneOverride(item, 'readonly')
  return ov !== undefined ? !!ov : !!item.readonly
}

function isDisabled(item: any): boolean {
  if (props.lockedFields?.includes(item.fieldCode)) return true
  const ov = sceneOverride(item, 'disabled')
  return ov !== undefined ? !!ov : !!item.disabled
}

function isRequired(item: any): boolean {
  const ov = sceneOverride(item, 'required')
  return ov !== undefined ? !!ov : !!item.required
}

function colSpan(item: any): number {
  const columns = props.layout.columns || 2
  return Math.min(24, Math.round(24 / columns * Math.min(item.span || 1, columns)))
}

const rules = computed(() => {
  const r: Record<string, any> = {}
  for (const item of props.layout.items || []) {
    if (isRequired(item) && isVisible(item)) {
      r[item.fieldCode] = [{
        required: true,
        message: item.validationMessage || `${item.label || item.field.fieldName}不能为空`,
        trigger: 'blur'
      }]
    }
  }
  return r
})

function setValue(code: string, v: any) {
  values[code] = v
}

async function onRelationChange(item: any, targetId: string) {
  const fill = item.linkageConfig?.fill || []
  for (const m of fill) {
    if (m.to) values[m.to] = null
  }
  for (const other of props.layout.items || []) {
    if (other.fieldCode !== item.fieldCode && other.linkageConfig?.clearOn?.includes(item.fieldCode)) {
      values[other.fieldCode] = null
    }
  }
  if (!targetId || !fill.length || !item.relation?.targetTableCode) return
  try {
    const record = await dataApi.get(item.relation.targetTableCode, targetId)
    for (const m of fill) {
      if (m.from && m.to) values[m.to] = record[m.from] ?? null
    }
  } catch {
    // 目标记录读取失败时不阻断主流程
  }
}

async function validate(): Promise<boolean> {
  if (!formRef.value) return true
  try {
    await formRef.value.validate()
    return true
  } catch {
    return false
  }
}

function getValues(): Record<string, any> {
  const out: Record<string, any> = {}
  for (const item of props.layout.items || []) {
    if (isVisible(item)) {
      out[item.fieldCode] = values[item.fieldCode] ?? null
    }
  }
  for (const fieldCode of props.lockedFields || []) {
    out[fieldCode] = values[fieldCode] ?? null
  }
  return out
}

defineExpose({ validate, getValues })
</script>

<style scoped>
.compact-form :deep(.el-form-item) { margin-bottom: 12px; }
.compact-form :deep(.el-form-item__label) { justify-content: flex-start; padding: 0 0 4px; line-height: 20px; }
.compact-form :deep(.el-form-item__content) { width: 100%; min-width: 0; }
</style>