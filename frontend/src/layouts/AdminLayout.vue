<template>
  <el-container class="layout">
    <el-aside width="220px" class="aside">
      <div class="logo">DataHub 配置后台</div>
      <el-menu :default-active="activeMenu" router class="menu">
        <el-menu-item index="/admin/tables">
          <el-icon><Grid /></el-icon><span>数据表管理</span>
        </el-menu-item>
        <el-menu-item index="/admin/dictionaries">
          <el-icon><Collection /></el-icon><span>数据字典</span>
        </el-menu-item>
        <el-menu-item index="/admin/buttons">
          <el-icon><Operation /></el-icon><span>按钮管理</span>
        </el-menu-item>
        <el-menu-item index="/admin/views">
          <el-icon><Connection /></el-icon><span>视图管理</span>
        </el-menu-item>
        <el-menu-item index="/admin/reports">
          <el-icon><TrendCharts /></el-icon><span>统计报表</span>
        </el-menu-item>
        <el-menu-item index="/admin/menus">
          <el-icon><Menu /></el-icon><span>菜单管理</span>
        </el-menu-item>
        <el-menu-item index="/admin/files">
          <el-icon><FolderOpened /></el-icon><span>文件管理</span>
        </el-menu-item>
        <el-menu-item index="/admin/system">
          <el-icon><Setting /></el-icon><span>系统管理</span>
        </el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <span class="title">{{ route.meta.title || '配置后台' }}</span>
        <el-button type="primary" plain size="small" @click="$router.push('/front')">
          <el-icon><Back /></el-icon>&nbsp;返回前台
        </el-button>
      </el-header>
      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const activeMenu = computed(() => {
  const p = route.path
  if (p.startsWith('/admin/tables')) return '/admin/tables'
  if (p.startsWith('/admin/form-designer') || p.startsWith('/admin/list-designer')) return '/admin/tables'
  return p
})
</script>

<style scoped>
.layout { height: 100vh; }
.aside { background: #001529; display: flex; flex-direction: column; }
.logo { color: #fff; font-size: 16px; font-weight: 600; padding: 18px 16px; text-align: center; }
.menu { border-right: none; background: transparent; flex: 1; }
.menu :deep(.el-menu-item) { color: rgba(255, 255, 255, 0.7); }
.menu :deep(.el-menu-item:hover) { background: rgba(255, 255, 255, 0.08); color: #fff; }
.menu :deep(.el-menu-item.is-active) { background: #1677ff; color: #fff; }
.header { display: flex; align-items: center; justify-content: space-between; border-bottom: 1px solid #e4e7ed; background: #fff; }
.title { font-size: 16px; font-weight: 600; }
.main { background: #f5f7fa; padding: 16px; overflow: auto; }
</style>