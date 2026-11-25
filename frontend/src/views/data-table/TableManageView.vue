<template>
  <div>
    <el-card>
      <template #header>
        <div class="card-header">
          <span>数据表列表</span>
          <el-button type="primary" @click="openCreate">
            <el-icon><Plus /></el-icon>&nbsp;新增数据表
          </el-button>
        </div>
      </template>
      <el-table :data="tables" v-loading="loading" border stripe>
        <el-table-column prop="tableName" label="表名称" min-width="140" />
        <el-table-column prop="tableCode" label="表编码" width="140" />
        <el-table-column prop="physicalName" label="物理表名" width="160" />
        <el-table-column prop="description" label="描述" min-width="160" show-overflow-tooltip />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-switch :model-value="row.status === 1" @change="(v: boolean) => toggleStatus(row, v)" />
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="170" />
        <el-table-column label="操作" width="320" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" link @click="$router.push(`/admin/tables/${row.tableCode}`)">结构配置</el-button>
            <el-button size="small" link @click="$router.push(`/admin/form-designer/${row.tableCode}`)">表单设计</el-button>
            <el-button size="small" link @click="$router.push(`/admin/list-designer/${row.tableCode}`)">列表设计</el-button>
            <el-button size="small" type="danger" link @click="removeTable(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="createVisible" title="新增数据表" width="520px">
      <el-form :model="createForm" label-width="90px">
        <el-form-item label="表名称" required>
          <el-input v-model="createForm.tableName" placeholder="如：客户信息" />
        </el-form-item>
        <el-form-item label="表编码" required>
          <el-input v-model="createForm.tableCode" placeholder="如：CUSTOMER（小写自动转大写）"
                    @input="(v: string) => (createForm.tableCode = v.toUpperCase())" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="createForm.description" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="doCreate">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { tableApi, type TableMeta } from '@/api/meta'

const tables = ref<TableMeta[]>([])
const loading = ref(false)
const createVisible = ref(false)
const saving = ref(false)
const createForm = ref({ tableName: '', tableCode: '', description: '' })

async function load() {
  loading.value = true
  try {
    tables.value = await tableApi.list()
  } finally {
    loading.value = false
  }
}

function openCreate() {
  createForm.value = { tableName: '', tableCode: '', description: '' }
  createVisible.value = true
}

async function doCreate() {
  saving.value = true
  try {
    await tableApi.create(createForm.value)
    ElMessage.success('数据表创建成功，物理表已同步生成')
    createVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row: TableMeta, v: boolean) {
  await tableApi.update(row.tableCode, { status: v ? 1 : 0 })
  ElMessage.success(v ? '已启用' : '已禁用（前台禁止新增/修改）')
  await load()
}

async function removeTable(row: TableMeta) {
  const report: any = await tableApi.remove(row.tableCode, false)
  if (report?.needConfirm) {
    await ElMessageBox.confirm(report.message, '删除数据表', { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' })
    await tableApi.remove(row.tableCode, true)
    ElMessage.success('已删除')
    await load()
  }
}

onMounted(load)
</script>

<style scoped>
.card-header { display: flex; justify-content: space-between; align-items: center; }
</style>