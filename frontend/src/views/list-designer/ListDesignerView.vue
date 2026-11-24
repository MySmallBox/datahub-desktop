<template>
  <div v-loading="loading">
    <el-page-header @back="$router.push('/admin/tables')">
      <template #content>列表设计：{{ tableName }}</template>
      <template #extra>
        <el-button size="small" type="primary" :loading="saving" @click="save">保存布局</el-button>
      </template>
    </el-page-header>

    <el-card style="margin-top: 12px">
      <template #header>基础设置</template>
      <el-form inline>
        <el-form-item label="每页条数">
          <el-select v-model="layout.pageSize" style="width: 100px">
            <el-option :value="20" label="20" />
            <el-option :value="50" label="50" />
            <el-option :value="100" label="100" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词搜索字段">
          <el-select v-model="layout.keywordFields" multiple style="width: 320px">
            <el-option v-for="f in textFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
          </el-select>
        </el-form-item>
      </el-form>
      <el-form inline>
        <el-form-item label="默认排序">
          <el-select v-model="sortField" style="width: 160px">
            <el-option v-for="f in allFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
          </el-select>
          <el-select v-model="sortDir" style="width: 100px; margin-left: 8px">
            <el-option value="ASC" label="升序" />
            <el-option value="DESC" label="降序" />
          </el-select>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card style="margin-top: 12px">
      <template #header>列表列配置（拖拽排序）</template>
      <div class="col-header">
        <span style="width: 30px"></span>
        <span style="width: 160px">字段</span>
        <span style="width: 100px">列宽</span>
        <span style="width: 100px">对齐</span>
        <span style="width: 100px">固定</span>
        <span style="width: 80px">可排序</span>
        <span style="width: 80px">显示</span>
        <span style="width: 80px">可查询</span>
        <span style="width: 130px">查询操作符</span>
        <span style="flex: 1">查询默认值</span>
      </div>
      <draggable v-model="layout.items" item-key="fieldCode" handle=".drag-handle">
        <template #item="{ element }">
          <div class="col-row">
            <el-icon class="drag-handle"><Rank /></el-icon>
            <span style="width: 160px">{{ element.field.fieldName }}<br /><small style="color: #909399">{{ element.fieldCode }}</small></span>
            <el-input-number v-model="element.width" :min="60" :max="600" :step="20" size="small" style="width: 100px" controls-position="right" />
            <el-select v-model="element.align" size="small" style="width: 100px">
              <el-option value="left" label="左对齐" />
              <el-option value="center" label="居中" />
              <el-option value="right" label="右对齐" />
            </el-select>
            <el-select v-model="element.fixed" size="small" clearable style="width: 100px">
              <el-option value="left" label="左固定" />
              <el-option value="right" label="右固定" />
            </el-select>
            <el-switch v-model="element.sortable" size="small" style="width: 80px" />
            <el-switch v-model="element.visible" size="small" style="width: 80px" />
            <el-switch v-model="element.isQuery" size="small" style="width: 80px" />
            <el-select v-model="element.queryOperator" size="small" style="width: 130px" :disabled="!element.isQuery">
              <el-option v-for="op in opsForType(element.field.fieldType)" :key="op" :label="opLabel(op)" :value="op" />
            </el-select>
            <el-input v-model="element.defaultQueryValue" size="small" :disabled="!element.isQuery" placeholder="JSON 值" style="flex: 1" />
          </div>
        </template>
      </draggable>
    </el-card>

    <el-card style="margin-top: 12px">
      <template #header>操作按钮配置</template>
      <el-row :gutter="24">
        <el-col :span="12">
          <h4>顶部按钮</h4>
          <div v-for="b in layout.buttonConfig.top" :key="b.key" class="btn-row">
            <el-switch v-model="b.enabled" size="small" />
            <el-input v-model="b.label" size="small" style="width: 140px" />
            <span style="color: #909399">{{ b.key }}</span>
          </div>
        </el-col>
        <el-col :span="12">
          <h4>行操作</h4>
          <div v-for="b in layout.buttonConfig.row" :key="b.key" class="btn-row">
            <el-switch v-model="b.enabled" size="small" />
            <el-input v-model="b.label" size="small" style="width: 140px" />
            <span style="color: #909399">{{ b.key }}</span>
          </div>
        </el-col>
      </el-row>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import draggable from 'vuedraggable'
import { tableApi, layoutApi, QUERY_OPS, opsForType } from '@/api/meta'

const route = useRoute()
const code = computed(() => route.params.code as string)
const loading = ref(false)
const saving = ref(false)
const tableName = ref('')
const allFields = ref<any[]>([])
const layout = ref<any>({ pageSize: 20, keywordFields: [], items: [], buttonConfig: { top: [], row: [] } })
const sortField = ref('create_time')
const sortDir = ref('DESC')

const textFields = computed(() => allFields.value.filter(f => ['TEXT', 'TEXTAREA', 'SERIAL'].includes(f.fieldType)))

function opLabel(op: string) {
  return QUERY_OPS.find(o => o.value === op)?.label || op
}

async function load() {
  loading.value = true
  try {
    const detail = await tableApi.detail(code.value)
    tableName.value = detail.table.tableName
    allFields.value = (detail.fields || []).map((f: any) => f.field).filter((f: any) => !f.isSystem)
    const l = await layoutApi.getList(code.value)
    layout.value = l
    if (l.defaultSort?.length) {
      sortField.value = l.defaultSort[0].fieldCode
      sortDir.value = l.defaultSort[0].dir
    }
  } finally {
    loading.value = false
  }
}

async function save() {
  saving.value = true
  try {
    await layoutApi.saveList(code.value, {
      pageSize: layout.value.pageSize,
      keywordFields: layout.value.keywordFields,
      defaultSort: [{ fieldCode: sortField.value, dir: sortDir.value }],
      buttonConfig: layout.value.buttonConfig,
      items: layout.value.items.map((i: any, idx: number) => ({ ...i, sortNo: idx * 10, querySortNo: idx * 10 }))
    })
    ElMessage.success('列表布局已保存')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.col-header, .col-row { display: flex; align-items: center; gap: 8px; padding: 6px 4px; font-size: 13px; }
.col-header { font-weight: 600; border-bottom: 1px solid #ebeef5; color: #606266; }
.col-row { border-bottom: 1px solid #f2f6fc; }
.drag-handle { cursor: move; color: #909399; width: 30px; }
.btn-row { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; }
h4 { margin: 0 0 10px; }
</style>