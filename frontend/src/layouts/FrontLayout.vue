<template>
  <el-container class="layout">
    <el-aside width="220px" class="aside">
      <div class="logo">DataHub Desktop</div>
      <el-scrollbar class="menu-scroll">
        <el-menu :default-active="route.path" router class="menu">
          <el-menu-item index="/front">
            <el-icon><HomeFilled /></el-icon><span>首页</span>
          </el-menu-item>
          <template v-for="m in menus" :key="m.id">
            <el-sub-menu v-if="m.children && m.children.length" :index="'dir-' + m.id">
              <template #title>
                <el-icon><component :is="m.icon || 'Folder'" /></el-icon><span>{{ m.menuName }}</span>
              </template>
              <el-menu-item v-for="c in m.children" :key="c.id" :index="menuPath(c)">
                <el-icon><component :is="c.icon || 'Document'" /></el-icon><span>{{ c.menuName }}</span>
              </el-menu-item>
            </el-sub-menu>
            <el-menu-item v-else :index="menuPath(m)">
              <el-icon><component :is="m.icon || 'Document'" /></el-icon><span>{{ m.menuName }}</span>
            </el-menu-item>
          </template>
        </el-menu>
      </el-scrollbar>
    </el-aside>
    <el-container>
      <el-header class="header">
        <span class="title">{{ route.meta.title || '展示前台' }}</span>
        <el-button type="primary" plain size="small" @click="$router.push('/admin')">
          <el-icon><Setting /></el-icon>&nbsp;配置后台
        </el-button>
      </el-header>
      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { get } from '@/api/http'

interface MenuNode {
  id: string
  menuName: string
  menuType: string
  icon?: string
  targetType?: string
  targetCode?: string
  children?: MenuNode[]
}

const route = useRoute()
const menus = ref<MenuNode[]>([])

function menuPath(m: MenuNode): string {
  if (m.menuType === 'REPORT') return '/front/report/' + m.targetCode
  if (m.targetType === 'VIEW') return '/front/view/' + m.targetCode
  return '/front/data/' + m.targetCode
}

onMounted(async () => {
  try {
    menus.value = await get<MenuNode[]>('/api/menus/tree', { enabledOnly: true }, true)
  } catch {
    menus.value = []
  }
})
</script>

<style scoped>
.layout { height: 100vh; }
.aside { background: #001529; display: flex; flex-direction: column; }
.logo { color: #fff; font-size: 16px; font-weight: 600; padding: 18px 16px; text-align: center; }
.menu-scroll { flex: 1; }
.menu { border-right: none; background: transparent; }
.menu :deep(.el-menu-item), .menu :deep(.el-sub-menu__title) { color: rgba(255, 255, 255, 0.7); }
.menu :deep(.el-menu-item:hover), .menu :deep(.el-sub-menu__title:hover) { background: rgba(255, 255, 255, 0.08); color: #fff; }
.menu :deep(.el-menu-item.is-active) { background: #1677ff; color: #fff; }
.menu :deep(.el-sub-menu .el-menu) { background: rgba(0, 0, 0, 0.25); }
.header { display: flex; align-items: center; justify-content: space-between; border-bottom: 1px solid #e4e7ed; background: #fff; }
.title { font-size: 16px; font-weight: 600; }
.main { background: #f5f7fa; padding: 16px; overflow: auto; }
</style>