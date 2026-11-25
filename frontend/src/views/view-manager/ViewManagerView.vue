<template>
  <div>
    <el-card>
      <template #header>
        <div class="card-header">
          <span>SQL 视图（默认只读，仅允许 SELECT）</span>
          <el-button type="primary" size="small" @click="openView()">
            <el-icon><Plus /></el-icon>&nbsp;新增视图
          </el-button>
        </div>
      </template>
      <el-table :data="views" v-loading="loading" border stripe>
        <el-table-column prop="viewName" label="视图名称" width="160" />
        <el-table-column prop="viewCode" label="编码" width="140" />
        <el-table-column prop="description" label="描述" min-width="160" show-overflow-tooltip />
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '禁用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="240" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" link @click="openView(row)">编辑</el-button>
            <el-button size="small" link @click="openFields(row)">字段配置</el-button>
            <el-button size="small" link @click="openMapping(row)">写入映射</el-button>
            <el-button size="small" type="danger" link @click="removeView(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="viewVisible" :title="editing ? '编辑视图' : '新增视图'" width="860px" top="5vh">
      <el-form label-width="90px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="视图名称" required>
              <el-input v-model="form.viewName" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="视图编码" required>
              <el-input v-model="form.viewCode" :disabled="!!editing"
                        @input="(v: string) => (form.viewCode = v.toUpperCase())" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="描述">
          <el-input v-model="form.description" />
        </el-form-item>
        <el-form-item label="SQL 语句" required>
          <el-input v-model="form.sqlText" type="textarea" :rows="6" style="font-family: monospace"
                    placeholder="仅允许单条 SELECT，禁止系统表与多语句" />
        </el-form-item>
        <el-form-item>
          <el-button @click="previewSql" :loading="previewing">执行预览</el-button>
          <span v-if="previewResult" style="margin-left: 12px; color: #67c23a">
            耗时 {{ previewResult.elapsedMs }}ms · {{ previewResult.rows.length }} 行
          </span>
        </el-form-item>
      </el-form>
      <el-table v-if="previewResult" :data="previewResult.rows" border size="small" max-height="260">
        <el-table-column v-for="col in previewResult.columns" :key="col.fieldCode" :prop="col.fieldCode" :label="col.fieldCode" min-width="120" show-overflow-tooltip />
      </el-table>
      <template #footer>
        <el-button @click="viewVisible = false">取消</el-button>
        <el-button type="primary" @click="saveView">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="fieldsVisible" title="视图字段配置" width="820px">
      <el-button size="small" type="primary" @click="detect" :loading="detecting" style="margin-bottom: 10px">重新识别字段</el-button>
      <el-table :data="fieldItems" border size="small">
        <el-table-column prop="fieldCode" label="字段编码" width="150" />
        <el-table-column label="字段名称" width="160">
          <template #default="{ row }">
            <el-input v-model="row.fieldName" size="small" />
          </template>
        </el-table-column>
        <el-table-column label="类型" width="120">
          <template #default="{ row }">
            <el-select v-model="row.fieldType" size="small">
              <el-option label="文本" value="TEXT" />
              <el-option label="数值" value="NUMBER" />
              <el-option label="日期" value="DATE" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="显示" width="70">
          <template #default="{ row }"><el-switch v-model="row.visible" :active-value="1" :inactive-value="0" size="small" /></template>
        </el-table-column>
        <el-table-column label="可筛选" width="80">
          <template #default="{ row }"><el-switch v-model="row.filterable" :active-value="1" :inactive-value="0" size="small" /></template>
        </el-table-column>
        <el-table-column label="可排序" width="80">
          <template #default="{ row }"><el-switch v-model="row.sortable" :active-value="1" :inactive-value="0" size="small" /></template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="fieldsVisible = false">取消</el-button>
        <el-button type="primary" @click="saveFields">保存字段配置</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="mappingVisible" title="写入映射（特殊可编辑视图）" width="720px">
      <el-alert type="warning" :closable="false" title="未配置写入映射的视图默认只读；写入仅允许映射到目标表的指定字段" style="margin-bottom: 12px" />
      <el-form label-width="100px">
        <el-form-item label="目标数据表">
          <el-select v-model="mapping.targetTableCode" style="width: 100%" @change="onMappingTable">
            <el-option v-for="t in tables" :key="t.tableCode" :label="`${t.tableName}（${t.tableCode}）`" :value="t.tableCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="主键视图字段">
          <el-select v-model="mapping.pkFieldCode" style="width: 100%">
            <el-option v-for="f in viewFields" :key="f.fieldCode" :label="f.fieldCode" :value="f.fieldCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="字段映射">
          <div v-for="(m, i) in mapping.fieldMapping" :key="i" style="display: flex; gap: 8px; margin-bottom: 6px; width: 100%">
            <el-select v-model="m.viewFieldCode" size="small" style="width: 180px" placeholder="视图字段">
              <el-option v-for="f in viewFields" :key="f.fieldCode" :label="f.fieldCode" :value="f.fieldCode" />
            </el-select>
            <el-select v-model="m.targetFieldCode" size="small" style="width: 180px" placeholder="目标表字段">
              <el-option v-for="f in targetFields" :key="f.fieldCode" :label="f.fieldCode" :value="f.fieldCode" />
            </el-select>
            <el-checkbox v-model="m.writable" label="可写" />
            <el-icon style="cursor: pointer" @click="mapping.fieldMapping.splice(i, 1)"><Close /></el-icon>
          </div>
          <el-button size="small" link type="primary" @click="mapping.fieldMapping.push({ viewFieldCode: '', targetFieldCode: '', writable: true })">+ 添加映射</el-button>
        </el-form-item>
        <el-form-item label="允许新增">
          <el-switch v-model="mapping.allowCreate" />
        </el-form-item>
        <el-form-item label="允许删除">
          <el-switch v-model="mapping.allowDelete" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="mappingVisible = false">取消</el-button>
        <el-button type="primary" @click="saveMapping">保存映射</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { viewApi, tableApi } from '@/api/meta'

const views = ref<any[]>([])
const tables = ref<any[]>([])
const loading = ref(false)
const viewVisible = ref(false)
const editing = ref<any>(null)
const form = ref<any>({})
const previewing = ref(false)
const previewResult = ref<any>(null)

const fieldsVisible = ref(false)
const fieldItems = ref<any[]>([])
const detecting = ref(false)
const currentCode = ref('')
const viewFields = ref<any[]>([])

const mappingVisible = ref(false)
const mapping = ref<any>({ fieldMapping: [] })
const targetFields = ref<any[]>([])

async function load() {
  loading.value = true
  try {
    views.value = await viewApi.list()
    tables.value = await tableApi.list()
  } finally {
    loading.value = false
  }
}

function openView(row?: any) {
  editing.value = row || null
  form.value = row ? { ...row } : { viewName: '', viewCode: '', description: '', sqlText: '' }
  previewResult.value = null
  viewVisible.value = true
}

async function previewSql() {
  previewing.value = true
  try {
    previewResult.value = await viewApi.execute(form.value.sqlText, 100)
  } finally {
    previewing.value = false
  }
}

async function saveView() {
  if (editing.value) {
    await viewApi.update(editing.value.viewCode, form.value)
  } else {
    await viewApi.create(form.value)
  }
  ElMessage.success('已保存')
  viewVisible.value = false
  await load()
}

async function removeView(row: any) {
  await ElMessageBox.confirm(`确认删除视图「${row.viewName}」？`, '提示', { type: 'warning' })
  await viewApi.remove(row.viewCode)
  ElMessage.success('已删除')
  await load()
}

async function openFields(row: any) {
  currentCode.value = row.viewCode
  const detail = await viewApi.detail(row.viewCode)
  fieldItems.value = detail.fields
  viewFields.value = detail.fields
  fieldsVisible.value = true
}

async function detect() {
  detecting.value = true
  try {
    fieldItems.value = await viewApi.detectFields(currentCode.value)
    viewFields.value = fieldItems.value
    ElMessage.success('字段识别完成')
  } finally {
    detecting.value = false
  }
}

async function saveFields() {
  await viewApi.saveFields(currentCode.value, fieldItems.value)
  ElMessage.success('已保存')
  fieldsVisible.value = false
}

async function openMapping(row: any) {
  currentCode.value = row.viewCode
  const detail = await viewApi.detail(row.viewCode)
  viewFields.value = detail.fields
  const m = detail.mapping
  mapping.value = m && m.targetTableId
    ? { targetTableCode: tables.value.find(t => t.id === m.targetTableId)?.tableCode, pkFieldCode: m.pkFieldCode, fieldMapping: JSON.parse(m.fieldMapping || '[]'), allowCreate: m.allowCreate === 1, allowDelete: m.allowDelete === 1 }
    : { targetTableCode: '', pkFieldCode: '', fieldMapping: [], allowCreate: false, allowDelete: false }
  if (mapping.value.targetTableCode) await onMappingTable(mapping.value.targetTableCode)
  mappingVisible.value = true
}

async function onMappingTable(code: string) {
  const d = await tableApi.detail(code)
  targetFields.value = (d.fields || []).map((f: any) => f.field)
}

async function saveMapping() {
  await viewApi.saveMapping(currentCode.value, mapping.value)
  ElMessage.success('写入映射已保存')
  mappingVisible.value = false
}

onMounted(load)
</script>

<style scoped>
.card-header { display: flex; justify-content: space-between; align-items: center; }
</style>