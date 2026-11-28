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
                <el-icon v-if="!isFileIcon(m.icon)"><component :is="m.icon || 'Folder'" /></el-icon>
                <img v-else :src="iconUrl(m.icon)" class="menu-img-icon" />
                <span>{{ m.menuName }}</span>
              </template>
              <el-menu-item v-for="c in m.children" :key="c.id" :index="menuPath(c)">
                <el-icon v-if="!isFileIcon(c.icon)"><component :is="c.icon || 'Document'" /></el-icon>
                <img v-else :src="iconUrl(c.icon)" class="menu-img-icon" />
                <span>{{ c.menuName }}</span>
              </el-menu-item>
            </el-sub-menu>
            <el-menu-item v-else :index="menuPath(m)">
              <el-icon v-if="!isFileIcon(m.icon)"><component :is="m.icon || 'Document'" /></el-icon>
              <img v-else :src="iconUrl(m.icon)" class="menu-img-icon" />
              <span>{{ m.menuName }}</span>
            </el-menu-item>
          </template>
        </el-menu>
      </el-scrollbar>
    </el-aside>
    <el-container>
      <el-header class="header">
        <span class="title">{{ pageTitle }}</span>
        <el-button type="primary" plain size="small" @click="$router.push('/admin')">
          <el-icon><Setting /></el-icon>&nbsp;配置后台
        </el-button>
      </el-header>
      <el-tabs :model-value="route.path" class="menu-tabs" @tab-change="switchTab" @tab-remove="closeTab">
        <el-tab-pane v-for="item in openedTabs" :key="item.path" :name="item.path" :label="item.title"
                     :closable="openedTabs.length > 1" />
      </el-tabs>
      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { get, getApiBase, getToken } from '@/api/http'
import { fileApi } from '@/api/meta'

interface MenuNode {
  id: string
  menuName: string
  menuType: string
  icon?: string
  targetType?: string
  targetCode?: string
  children?: MenuNode[]
}

interface MenuTab {
  path: string
  title: string
}

const route = useRoute()
const router = useRouter()
const menus = ref<MenuNode[]>([])
const openedTabs = ref<MenuTab[]>([])
const pageTitle = computed(() => {
  if (route.path === '/front') return '首页'
  const findMenu = (items: MenuNode[]): MenuNode | undefined => {
    for (const item of items) {
      if (menuPath(item) === route.path) return item
      const child = item.children ? findMenu(item.children) : undefined
      if (child) return child
    }
    return undefined
  }
  return findMenu(menus.value)?.menuName || String(route.meta.title || '展示前台')
})

function syncCurrentTab() {
  const index = openedTabs.value.findIndex(item => item.path === route.path)
  const current = { path: route.path, title: pageTitle.value }
  if (index >= 0) openedTabs.value[index] = current
  else openedTabs.value.push(current)
}

function switchTab(name: string | number) {
  const path = String(name)
  if (path !== route.path) router.push(path)
}

function closeTab(name: string | number) {
  const path = String(name)
  const index = openedTabs.value.findIndex(item => item.path === path)
  if (index < 0) return
  const next = openedTabs.value[index + 1] || openedTabs.value[index - 1]
  openedTabs.value.splice(index, 1)
  if (path === route.path && next) router.push(next.path)
}

watch(() => route.path, syncCurrentTab, { immediate: true })
watch(pageTitle, syncCurrentTab)

function menuPath(m: MenuNode): string {
  if (m.menuType === 'REPORT') return '/front/report/' + m.targetCode
  if (m.targetType === 'VIEW') return '/front/view/' + m.targetCode
  return '/front/data/' + m.targetCode
}

function isFileIcon(icon?: string): boolean {
  return !!icon && icon.startsWith('file:')
}

function iconUrl(icon?: string): string {
  if (!icon) return ''
  return getApiBase() + fileApi.previewUrl(icon.slice(5)) + '?X-Auth-Token=' + getToken()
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
.menu-img-icon { width: 16px; height: 16px; object-fit: contain; margin-right: 6px; }
.header { display: flex; align-items: center; justify-content: space-between; border-bottom: 1px solid #e4e7ed; background: #fff; }
.title { font-size: 16px; font-weight: 600; }
.menu-tabs { flex: none; padding: 6px 16px 0; border-bottom: 1px solid #e4e7ed; background: #fff; }
.menu-tabs :deep(.el-tabs__header) { margin: 0; }
.main { background: #f5f7fa; padding: 16px; overflow: auto; }
</style>