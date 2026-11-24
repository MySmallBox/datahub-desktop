<template>
  <el-card>
    <template #header>
      <div class="card-header">
        <span>文件管理</span>
        <el-input v-model="keyword" placeholder="按文件名搜索" style="width: 240px" clearable @keyup.enter="load" />
      </div>
    </template>
    <el-table :data="files" v-loading="loading" border stripe>
      <el-table-column prop="fileName" label="文件名" min-width="200" show-overflow-tooltip />
      <el-table-column prop="extension" label="类型" width="80" />
      <el-table-column label="大小" width="110">
        <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
      </el-table-column>
      <el-table-column prop="uploadTime" label="上传时间" width="170" />
      <el-table-column prop="sha256" label="哈希" min-width="160" show-overflow-tooltip />
      <el-table-column label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <el-button size="small" type="primary" link @click="preview(row)">预览</el-button>
          <el-button size="small" link @click="download(row)">下载</el-button>
          <el-button size="small" type="danger" link @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      style="margin-top: 12px; justify-content: flex-end"
      v-model:current-page="page"
      :page-size="20"
      :total="total"
      layout="total, prev, pager, next"
      @current-change="load"
    />
  </el-card>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fileApi } from '@/api/meta'
import { getApiBase, getToken } from '@/api/http'

const files = ref<any[]>([])
const total = ref(0)
const page = ref(1)
const keyword = ref('')
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const res = await fileApi.list(keyword.value || undefined, page.value, 20)
    files.value = res.records
    total.value = res.total
  } finally {
    loading.value = false
  }
}

function formatSize(n: number): string {
  if (n > 1024 * 1024) return (n / 1024 / 1024).toFixed(2) + ' MB'
  if (n > 1024) return (n / 1024).toFixed(1) + ' KB'
  return n + ' B'
}

function withToken(url: string): string {
  return getApiBase() + url + '?X-Auth-Token=' + getToken()
}

function preview(row: any) {
  window.open(withToken(fileApi.previewUrl(row.id)), '_blank')
}

function download(row: any) {
  window.open(withToken(fileApi.downloadUrl(row.id)), '_blank')
}

async function remove(row: any) {
  await ElMessageBox.confirm(`确认删除文件「${row.fileName}」？被业务数据引用时将无法删除。`, '提示', { type: 'warning' })
  await fileApi.remove(row.id)
  ElMessage.success('已删除')
  await load()
}

onMounted(load)
</script>

<style scoped>
.card-header { display: flex; justify-content: space-between; align-items: center; }
</style>