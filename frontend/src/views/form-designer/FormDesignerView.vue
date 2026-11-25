<template>
  <div v-loading="loading">
    <el-page-header @back="$router.push('/admin/tables')">
      <template #content>表单设计：{{ tableName }}</template>
      <template #extra>
        <el-radio-group v-model="createMode" size="small" style="margin-right: 12px">
          <el-radio-button value="SINGLE">单条表单</el-radio-button>
          <el-radio-button value="BATCH">批量多行</el-radio-button>
        </el-radio-group>
        <el-radio-group v-model="columns" size="small" style="margin-right: 12px">
          <el-radio-button :value="1">一列</el-radio-button>
          <el-radio-button :value="2">两列</el-radio-button>
          <el-radio-button :value="3">三列</el-radio-button>
          <el-radio-button :value="4">四列</el-radio-button>
        </el-radio-group>
        <el-button size="small" @click="preview = !preview">{{ preview ? '退出预览' : '预览' }}</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="save">保存布局</el-button>
      </template>
    </el-page-header>

    <el-row :gutter="12" style="margin-top: 12px" v-if="!preview">
      <el-col :span="5">
        <el-card class="pane">
          <template #header>可用字段</template>
          <div v-for="f in availableFields" :key="f.fieldCode" class="avail-field" @click="addField(f)">
            <el-icon><Plus /></el-icon>
            <span>{{ f.fieldName }}</span>
            <el-tag size="small" type="info">{{ fieldTypeLabel(f.fieldType) }}</el-tag>
          </div>
          <el-empty v-if="!availableFields.length" description="全部字段已加入" :image-size="50" />
        </el-card>
      </el-col>
      <el-col :span="13">
        <el-card class="pane">
          <template #header>设计画布（拖拽排序）</template>
          <draggable v-model="items" item-key="fieldCode" handle=".drag-handle" class="canvas">
            <template #item="{ element }">
              <div class="canvas-item" :class="{ active: selected?.fieldCode === element.fieldCode }"
                   :style="{ width: (element.span / columns * 100) + '%' }" @click="selected = element">
                <div class="canvas-item-inner">
                  <el-icon class="drag-handle"><Rank /></el-icon>
                  <span class="ci-label">{{ element.label || element.field.fieldName }}</span>
                  <span class="ci-type">{{ fieldTypeLabel(element.field.fieldType) }}</span>
                  <el-select v-model="element.span" size="small" style="width: 70px" @click.stop>
                    <el-option v-for="n in columns" :key="n" :label="n + '列'" :value="n" />
                  </el-select>
                  <el-icon class="ci-remove" @click.stop="removeItem(element)"><Close /></el-icon>
                </div>
              </div>
            </template>
          </draggable>
          <el-empty v-if="!items.length" description="从左侧点击字段加入画布" :image-size="60" />
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card class="pane">
          <template #header>字段属性</template>
          <template v-if="selected">
            <el-form label-width="80px" size="small">
              <el-form-item label="字段标签">
                <el-input v-model="selected.label" />
              </el-form-item>
              <el-form-item label="提示文字">
                <el-input v-model="selected.placeholder" />
              </el-form-item>
              <el-form-item label="默认值">
                <el-input v-model="selected.defaultValue" />
              </el-form-item>
              <el-form-item label="校验提示">
                <el-input v-model="selected.validationMessage" />
              </el-form-item>
              <el-form-item label="显示">
                <el-switch v-model="selected.visible" />
              </el-form-item>
              <el-form-item label="只读">
                <el-switch v-model="selected.readonly" />
              </el-form-item>
              <el-form-item label="必填">
                <el-switch v-model="selected.required" />
              </el-form-item>
              <el-form-item label="禁用">
                <el-switch v-model="selected.disabled" />
              </el-form-item>
              <el-divider content-position="left">显示条件</el-divider>
              <el-form-item label="依赖字段">
                <el-select v-model="visibleWhenField" clearable style="width: 100%">
                  <el-option v-for="f in allFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
                </el-select>
              </el-form-item>
              <template v-if="visibleWhenField">
                <el-form-item label="条件">
                  <el-select v-model="selected.linkageConfig.visibleWhen.op" style="width: 100%">
                    <el-option label="等于" value="EQ" />
                    <el-option label="不等于" value="NE" />
                    <el-option label="不为空" value="IS_NOT_NULL" />
                    <el-option label="为空" value="IS_NULL" />
                  </el-select>
                </el-form-item>
                <el-form-item label="值">
                  <el-input v-model="selected.linkageConfig.visibleWhen.value" />
                </el-form-item>
              </template>
              <template v-if="selected.field.fieldType === 'RELATION'">
                <el-divider content-position="left">关联带出</el-divider>
                <div v-for="(m, i) in selected.linkageConfig.fill" :key="i" class="fill-row">
                  <el-input v-model="m.from" placeholder="目标字段" size="small" />
                  <span>→</span>
                  <el-select v-model="m.to" size="small" style="width: 110px">
                    <el-option v-for="f in allFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
                  </el-select>
                  <el-icon @click="selected.linkageConfig.fill.splice(i, 1)"><Close /></el-icon>
                </div>
                <el-button size="small" link type="primary" @click="selected.linkageConfig.fill.push({ from: '', to: '' })">
                  + 添加带出映射
                </el-button>
              </template>
            </el-form>
          </template>
          <el-empty v-else description="点击画布中的字段" :image-size="50" />
        </el-card>
      </el-col>
    </el-row>

    <el-card v-else style="margin-top: 12px">
      <template #header>表单预览</template>
      <el-form label-width="110px">
        <el-row :gutter="16">
          <el-col v-for="item in visibleItems" :key="item.fieldCode" :span="Math.round(24 / columns * item.span)">
            <el-form-item :label="item.label || item.field.fieldName" :required="item.required">
              <el-input :placeholder="item.placeholder || '请输入'" :disabled="item.disabled || item.readonly" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import draggable from 'vuedraggable'
import { tableApi, layoutApi, fieldTypeLabel } from '@/api/meta'

const route = useRoute()
const code = computed(() => route.params.code as string)
const loading = ref(false)
const saving = ref(false)
const preview = ref(false)
const tableName = ref('')
const columns = ref(2)
const createMode = ref('SINGLE')
const items = ref<any[]>([])
const allFields = ref<any[]>([])
const selected = ref<any>(null)

const availableFields = computed(() =>
  allFields.value.filter(f => !items.value.some(i => i.fieldCode === f.fieldCode)))
const visibleItems = computed(() => items.value.filter(i => i.visible))

const visibleWhenField = computed({
  get: () => selected.value?.linkageConfig?.visibleWhen?.fieldCode || '',
  set: (v: string) => {
    if (!selected.value) return
    if (!selected.value.linkageConfig) selected.value.linkageConfig = {}
    if (v) {
      selected.value.linkageConfig.visibleWhen = { fieldCode: v, op: 'EQ', value: '' }
    } else {
      delete selected.value.linkageConfig.visibleWhen
    }
  }
})

async function load() {
  loading.value = true
  try {
    const detail = await tableApi.detail(code.value)
    tableName.value = detail.table.tableName
    allFields.value = (detail.fields || []).map((f: any) => f.field).filter((f: any) => !f.isSystem && f.status === 1)
    const layout = await layoutApi.getForm(code.value)
    columns.value = layout.columns
    createMode.value = layout.createMode || 'SINGLE'
    items.value = layout.items.map((i: any) => ({
      ...i,
      linkageConfig: { fill: [], ...i.linkageConfig }
    }))
  } finally {
    loading.value = false
  }
}

function addField(f: any) {
  items.value.push({
    fieldCode: f.fieldCode, field: f, label: f.fieldName,
    span: ['TEXTAREA', 'IMAGE', 'FILE'].includes(f.fieldType) ? columns.value : 1,
    sortNo: items.value.length * 10, visible: true, readonly: false,
    required: f.isRequired === 1, disabled: false, placeholder: '', defaultValue: f.defaultValue || '',
    validationMessage: '', sceneConfig: {}, linkageConfig: { fill: [] }
  })
}

function removeItem(item: any) {
  items.value = items.value.filter(i => i.fieldCode !== item.fieldCode)
  if (selected.value?.fieldCode === item.fieldCode) selected.value = null
}

async function save() {
  saving.value = true
  try {
    await layoutApi.saveForm(code.value, {
      columns: columns.value,
      createMode: createMode.value,
      items: items.value.map((i, idx) => ({
        fieldCode: i.fieldCode, label: i.label, span: Math.min(i.span, columns.value), sortNo: idx * 10,
        visible: i.visible, readonly: i.readonly, required: i.required, disabled: i.disabled,
        placeholder: i.placeholder, defaultValue: i.defaultValue, validationMessage: i.validationMessage,
        sceneConfig: i.sceneConfig, linkageConfig: i.linkageConfig
      }))
    })
    ElMessage.success('表单布局已保存')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.pane { height: calc(100vh - 160px); overflow: auto; }
.avail-field { display: flex; align-items: center; gap: 6px; padding: 7px 8px; border: 1px dashed #dcdfe6; border-radius: 4px; margin-bottom: 6px; cursor: pointer; font-size: 13px; }
.avail-field:hover { border-color: #409eff; color: #409eff; }
.canvas { display: flex; flex-wrap: wrap; }
.canvas-item { padding: 4px; box-sizing: border-box; }
.canvas-item-inner { display: flex; align-items: center; gap: 6px; border: 1px solid #e4e7ed; border-radius: 4px; padding: 8px; background: #fafafa; cursor: pointer; font-size: 13px; }
.canvas-item.active .canvas-item-inner { border-color: #409eff; background: #ecf5ff; }
.drag-handle { cursor: move; color: #909399; }
.ci-label { font-weight: 500; }
.ci-type { color: #909399; font-size: 12px; flex: 1; }
.ci-remove { cursor: pointer; color: #f56c6c; }
.fill-row { display: flex; align-items: center; gap: 4px; margin-bottom: 6px; }
</style>