<template>
  <el-tabs v-model="tab">
    <el-tab-pane label="系统设置" name="config">
      <el-card>
        <el-form label-width="140px" style="max-width: 640px">
          <el-form-item label="软件名称">
            <el-input v-model="config['app.name']" />
          </el-form-item>
          <el-form-item label="默认分页大小">
            <el-select v-model="config['page.size.default']" style="width: 160px">
              <el-option label="20" value="20" />
              <el-option label="50" value="50" />
              <el-option label="100" value="100" />
            </el-select>
          </el-form-item>
          <el-form-item label="日期显示格式">
            <el-input v-model="config['date.display.format']" />
          </el-form-item>
          <el-form-item label="图片大小上限MB">
            <el-input v-model="config['file.image.maxSizeMB']" />
          </el-form-item>
          <el-form-item label="附件大小上限MB">
            <el-input v-model="config['file.attachment.maxSizeMB']" />
          </el-form-item>
          <el-form-item label="数据存储目录">
            <el-input :model-value="config['dataDir']" disabled />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="saveConfig">保存设置</el-button>
          </el-form-item>
        </el-form>
      </el-card>
    </el-tab-pane>

    <el-tab-pane label="备份与恢复" name="backup">
      <el-card>
        <template #header>
          <div class="card-header">
            <span>备份列表（数据库 + 图片附件 + 配置，完整备份单元）</span>
            <el-button type="primary" size="small" :loading="backingUp" @click="createBackup">立即备份</el-button>
          </div>
        </template>
        <el-table :data="backups" border stripe>
          <el-table-column prop="name" label="备份文件" min-width="240" />
          <el-table-column prop="time" label="备份时间" width="180" />
          <el-table-column label="大小" width="120">
            <template #default="{ row }">{{ (row.size / 1024).toFixed(1) }} KB }}</template>
          </el-table-column>
        </el-table>
        <el-divider />
        <h4>数据恢复</h4>
        <el-alert type="warning" :closable="false"
                  title="恢复前自动校验备份完整性，并自动备份当前数据；恢复后执行完整性检查" style="margin-bottom: 12px" />
        <input type="file" accept=".zip" @change="onRestoreFile" />
        <el-button type="danger" :loading="restoring" :disabled="!restoreFile" @click="doRestore" style="margin-left: 12px">
          恢复所选备份
        </el-button>
      </el-card>
    </el-tab-pane>

    <el-tab-pane label="操作日志" name="logs">
      <el-card>
        <el-form inline>
          <el-form-item label="操作类型">
            <el-select v-model="logFilter.operType" clearable style="width: 180px">
              <el-option v-for="t in logTypes" :key="t" :label="logTypeLabels[t] || t" :value="t" />
            </el-select>
          </el-form-item>
          <el-form-item label="对象编码">
            <el-input v-model="logFilter.targetCode" style="width: 160px" clearable />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="loadLogs">查询</el-button>
          </el-form-item>
        </el-form>
        <el-table :data="logs" border stripe size="small">
          <el-table-column prop="operTime" label="时间" width="170" />
          <el-table-column prop="operType" label="操作类型" width="140" />
          <el-table-column prop="targetType" label="对象类型" width="90" />
          <el-table-column prop="targetCode" label="对象编码" width="130" />
          <el-table-column prop="detail" label="详情" min-width="200" show-overflow-tooltip />
          <el-table-column label="结果" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.result === 'SUCCESS' ? 'success' : 'danger'">{{ row.result === 'SUCCESS' ? '成功' : '失败' }}</el-tag>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination style="margin-top: 12px; justify-content: flex-end" v-model:current-page="logPage" :page-size="20"
                       :total="logTotal" layout="total, prev, pager, next" @current-change="loadLogs" />
      </el-card>
    </el-tab-pane>

    <el-tab-pane label="回收站" name="recycle">
      <el-card>
        <el-form inline>
          <el-form-item label="数据表">
            <el-select v-model="recycleTable" style="width: 220px" @change="loadRecycle">
              <el-option v-for="t in tables" :key="t.tableCode" :label="`${t.tableName}（${t.tableCode}）`" :value="t.tableCode" />
            </el-select>
          </el-form-item>
        </el-form>
        <el-table :data="recycleRecords" border stripe size="small">
          <el-table-column prop="id" label="ID" width="280" show-overflow-tooltip />
          <el-table-column label="摘要" min-width="240">
            <template #default="{ row }">{{ summarize(row) }}</template>
          </el-table-column>
          <el-table-column prop="update_time" label="删除时间" width="170" />
          <el-table-column label="操作" width="160">
            <template #default="{ row }">
              <el-button size="small" type="primary" link @click="restoreRow(row)">恢复</el-button>
              <el-button size="small" type="danger" link @click="purgeRow(row)">永久删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination style="margin-top: 12px; justify-content: flex-end" v-model:current-page="recyclePage" :page-size="20"
                       :total="recycleTotal" layout="total, prev, pager, next" @current-change="loadRecycle" />
      </el-card>
    </el-tab-pane>
  </el-tabs>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { get, put, post, http } from '@/api/http'
import { tableApi, dataApi } from '@/api/meta'

const tab = ref('config')
const config = ref<Record<string, string>>({})
const backups = ref<any[]>([])
const backingUp = ref(false)
const restoring = ref(false)
const restoreFile = ref<File | null>(null)
const logs = ref<any[]>([])
const logTotal = ref(0)
const logPage = ref(1)
const logFilter = reactive({ operType: '', targetCode: '' })
const logTypes = ['DATA_CREATE', 'DATA_UPDATE', 'DATA_DELETE', 'DATA_IMPORT', 'DATA_EXPORT', 'TABLE_CREATE', 'TABLE_ALTER', 'TABLE_DELETE', 'FORM_ALTER', 'LIST_ALTER', 'TEMPLATE_ALTER', 'DICT_ALTER', 'MENU_ALTER', 'VIEW_ALTER', 'REPORT_ALTER', 'BACKUP', 'RESTORE']
const logTypeLabels: Record<string, string> = {
  DATA_CREATE: '新增数据',
  DATA_UPDATE: '修改数据',
  DATA_DELETE: '删除数据',
  DATA_IMPORT: '导入数据',
  DATA_EXPORT: '导出数据',
  TABLE_CREATE: '新增数据表',
  TABLE_ALTER: '修改数据表',
  TABLE_DELETE: '删除数据表',
  FORM_ALTER: '修改表单',
  LIST_ALTER: '修改列表',
  TEMPLATE_ALTER: '修改导入导出模板',
  DICT_ALTER: '修改字典',
  MENU_ALTER: '修改菜单',
  VIEW_ALTER: '修改视图',
  REPORT_ALTER: '修改报表',
  BACKUP: '备份系统',
  RESTORE: '恢复系统'
}
const tables = ref<any[]>([])
const recycleTable = ref('')
const recycleRecords = ref<any[]>([])
const recycleTotal = ref(0)
const recyclePage = ref(1)

async function loadConfig() {
  config.value = await get('/api/system/config')
}

async function saveConfig() {
  const payload: Record<string, string> = {}
  for (const [k, v] of Object.entries(config.value)) {
    if (k !== 'dataDir') payload[k] = v
  }
  await put('/api/system/config', payload)
  ElMessage.success('设置已保存')
}

async function loadBackups() {
  backups.value = await get('/api/system/backups')
}

async function createBackup() {
  backingUp.value = true
  try {
    const res = await post('/api/system/backup')
    ElMessage.success('备份完成：' + res.name)
    await loadBackups()
  } finally {
    backingUp.value = false
  }
}

function onRestoreFile(e: Event) {
  restoreFile.value = (e.target as HTMLInputElement).files?.[0] || null
}

async function doRestore() {
  await ElMessageBox.confirm('恢复将覆盖当前全部数据（恢复前会自动备份当前数据）。确认继续？', '数据恢复', { type: 'warning' })
  restoring.value = true
  try {
    const form = new FormData()
    form.append('file', restoreFile.value!)
    const res: any = await http.post('/api/system/restore', form, { headers: { 'Content-Type': 'multipart/form-data' } })
    ElMessage.success(`恢复成功，完整性：${res.integrity}；恢复前备份：${res.autoBackup}`)
    await loadBackups()
  } finally {
    restoring.value = false
  }
}

async function loadLogs() {
  const res = await get('/api/system/logs', { operType: logFilter.operType || undefined, targetCode: logFilter.targetCode || undefined, page: logPage.value, size: 20 })
  logs.value = res.records
  logTotal.value = res.total
}

async function loadRecycle() {
  if (!recycleTable.value) return
  const res = await dataApi.recycle(recycleTable.value, recyclePage.value, 20)
  recycleRecords.value = res.records
  recycleTotal.value = res.total
}

function summarize(row: any): string {
  return Object.entries(row)
    .filter(([k]) => !['id', 'create_time', 'update_time', 'create_by', 'update_by', 'is_deleted', '_display'].includes(k))
    .slice(0, 3)
    .map(([k, v]) => `${k}=${v}`)
    .join('，')
}

async function restoreRow(row: any) {
  await dataApi.restore(recycleTable.value, row.id)
  ElMessage.success('已恢复（唯一性重新校验通过）')
  await loadRecycle()
}

async function purgeRow(row: any) {
  await ElMessageBox.confirm('永久删除后不可恢复，确认？', '提示', { type: 'warning' })
  await dataApi.purge(recycleTable.value, row.id)
  ElMessage.success('已永久删除')
  await loadRecycle()
}

onMounted(async () => {
  await loadConfig()
  await loadBackups()
  await loadLogs()
  tables.value = await tableApi.list()
  if (tables.value.length) {
    recycleTable.value = tables.value[0].tableCode
    await loadRecycle()
  }
})
</script>

<style scoped>
.card-header { display: flex; justify-content: space-between; align-items: center; }
h4 { margin: 0 0 10px; }
</style>