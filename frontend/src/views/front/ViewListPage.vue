<template>
  <div v-loading="loading">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>{{ view?.viewName }}（只读视图）</span>
          <el-button size="small" @click="exportView">导出</el-button>
        </div>
      </template>
      <el-form inline v-if="queryFields.length">
        <el-form-item v-for="f in queryFields.slice(0, 4)" :key="f.fieldCode" :label="f.fieldName">
          <el-input v-model="queryValues[f.fieldCode]" style="width: 160px" clearable placeholder="等于/包含" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="doQuery">查询</el-button>
          <el-button @click="reset">重置</el-button>
        </el-form-item>
      </el-form>
      <el-table :data="records" border stripe>
        <el-table-column v-for="f in visibleFields" :key="f.fieldCode" :prop="f.fieldCode" :label="f.fieldName" min-width="130" show-overflow-tooltip />
        <el-table-column v-if="writable" label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" link @click="openEdit(row)">修改</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        style="margin-top: 12px; justify-content: flex-end"
        v-model:current-page="page"
        :page-size="size"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="loadData"
      />
    </el-card>

    <el-dialog v-model="editVisible" title="通过视图修改数据" width="560px">
      <el-form label-width="110px">
        <el-form-item v-for="m in writableMappings" :key="m.viewFieldCode" :label="fieldLabel(m.viewFieldCode)">
          <el-input v-model="editValues[m.viewFieldCode]" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, reactive, watch, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { viewApi, excelApi, downloadBlob } from '@/api/meta'

const route = useRoute()
const code = computed(() => route.params.code as string)
const loading = ref(false)
const view = ref<any>(null)
const fields = ref<any[]>([])
const mapping = ref<any>(null)
const records = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const size = 20
const queryValues = reactive<Record<string, any>>({})
const editVisible = ref(false)
const editValues = reactive<Record<string, any>>({})
const editingPk = ref('')

const visibleFields = computed(() => fields.value.filter(f => f.visible === 1))
const queryFields = computed(() => fields.value.filter(f => f.filterable === 1))
const writable = computed(() => mapping.value && mapping.value.targetTableId)
const writableMappings = computed(() => {
  if (!mapping.value?.fieldMapping) return []
  try {
    return JSON.parse(mapping.value.fieldMapping).filter((m: any) => m.writable)
  } catch {
    return []
  }
})

function fieldLabel(fc: string) {
  return fields.value.find(f => f.fieldCode === fc)?.fieldName || fc
}

async function load() {
  loading.value = true
  try {
    const d = await viewApi.detail(code.value)
    view.value = d.view
    fields.value = d.fields
    mapping.value = d.mapping?.targetTableId ? d.mapping : null
    await loadData()
  } finally {
    loading.value = false
  }
}

async function loadData() {
  const conditions = queryFields.value
    .filter(f => queryValues[f.fieldCode])
    .map(f => ({ fieldCode: f.fieldCode, op: f.fieldType === 'NUMBER' ? 'EQ' : 'LIKE', value: queryValues[f.fieldCode] }))
  const res = await viewApi.query(code.value, { conditions, page: page.value, size })
  records.value = res.records
  total.value = res.total
}

function doQuery() {
  page.value = 1
  loadData()
}

function reset() {
  Object.keys(queryValues).forEach(k => delete queryValues[k])
  doQuery()
}

function openEdit(row: any) {
  editingPk.value = row[mapping.value.pkFieldCode]
  Object.keys(editValues).forEach(k => delete editValues[k])
  for (const m of writableMappings.value) {
    editValues[m.viewFieldCode] = row[m.viewFieldCode]
  }
  editVisible.value = true
}

async function saveEdit() {
  await viewApi.writeUpdate(code.value, editingPk.value, { ...editValues })
  ElMessage.success('修改成功')
  editVisible.value = false
  await loadData()
}

async function exportView() {
  ElMessage.info('视图导出请使用数据表导出或自定义 SQL 预览复制')
}

watch(code, () => {
  page.value = 1
  load()
})
onMounted(load)
</script>

<style scoped>
.card-header { display: flex; justify-content: space-between; align-items: center; }
</style>