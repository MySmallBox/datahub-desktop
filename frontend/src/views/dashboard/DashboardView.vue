<template>
  <div>
    <el-row :gutter="16">
      <el-col :span="8">
        <el-card>
          <template #header>后端服务</template>
          <el-descriptions :column="1" border>
            <el-descriptions-item label="状态">
              <el-tag :type="health ? 'success' : 'danger'">{{ health ? '运行中' : '未连接' }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="版本">{{ health?.version || '-' }}</el-descriptions-item>
            <el-descriptions-item label="接口地址">{{ apiBase || '（开发代理）' }}</el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>
      <el-col :span="16">
        <el-card>
          <template #header>快速开始</template>
          <el-steps :active="1" align-center>
            <el-step title="创建数据表" description="配置后台 → 数据表管理" />
            <el-step title="配置字段" description="文本/数值/日期/枚举/关联" />
            <el-step title="设计页面" description="表单与列表布局" />
            <el-step title="配置菜单" description="前台动态菜单入口" />
            <el-step title="录入数据" description="新增/导入/统计" />
          </el-steps>
          <div style="margin-top: 24px; text-align: center">
            <el-button type="primary" @click="$router.push('/admin/tables')">开始配置数据表</el-button>
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { get, getApiBase } from '@/api/http'

const health = ref<{ status: string; version: string } | null>(null)
const apiBase = getApiBase()

onMounted(async () => {
  try {
    health.value = await get('/api/system/health', undefined, true)
  } catch {
    health.value = null
  }
})
</script>