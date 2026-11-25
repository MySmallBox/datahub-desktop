<template>
  <el-card>
    <template #header>
      <div class="card-header">
        <span>前台菜单配置（拖拽调整顺序与层级）</span>
        <el-button type="primary" size="small" @click="openMenu()">
          <el-icon><Plus /></el-icon>&nbsp;新增根菜单
        </el-button>
      </div>
    </template>
    <el-tree
      ref="treeRef"
      :data="tree"
      node-key="id"
      draggable
      :allow-drop="allowDrop"
      default-expand-all
      :expand-on-click-node="false"
      @node-drop="onDrop"
    >
      <template #default="{ data }">
        <div class="tree-node">
          <el-icon v-if="data.menuType === 'DIR'"><Folder /></el-icon>
          <el-icon v-else-if="data.menuType === 'REPORT'"><TrendCharts /></el-icon>
          <el-icon v-else><Document /></el-icon>
          <span class="node-name">{{ data.menuName }}</span>
          <el-tag size="small" type="info">{{ typeLabel(data.menuType) }}</el-tag>
          <span v-if="data.targetCode" class="node-target">{{ data.targetCode }}</span>
          <el-tag v-if="data.status !== 1" size="small" type="danger">禁用</el-tag>
          <span class="node-actions">
            <el-button size="small" type="primary" link @click.stop="openMenu(data)">编辑</el-button>
            <el-button v-if="data.menuType === 'DIR'" size="small" link @click.stop="openMenu(undefined, data)">添加子级</el-button>
            <el-button size="small" type="danger" link @click.stop="removeMenu(data)">删除</el-button>
          </span>
        </div>
      </template>
    </el-tree>
    <el-empty v-if="!tree.length" description="暂无菜单，点击右上角新增" />
  </el-card>

  <el-dialog v-model="visible" :title="editing ? '编辑菜单' : '新增菜单'" width="520px">
    <el-form :model="form" label-width="90px">
      <el-form-item label="菜单名称" required>
        <el-input v-model="form.menuName" />
      </el-form-item>
      <el-form-item label="菜单编码" required>
        <el-input v-model="form.menuCode" :disabled="!!editing" placeholder="如 menu_customer" />
      </el-form-item>
      <el-form-item label="菜单类型" required>
        <el-radio-group v-model="form.menuType" :disabled="!!editing">
          <el-radio value="DIR">目录</el-radio>
          <el-radio value="DATA">数据页面</el-radio>
          <el-radio value="REPORT">报表</el-radio>
        </el-radio-group>
      </el-form-item>
      <template v-if="form.menuType === 'DATA'">
        <el-form-item label="关联对象" required>
          <el-select v-model="targetKey" style="width: 100%" placeholder="选择数据表或视图" @change="onTargetChange">
            <el-option-group label="数据表">
              <el-option v-for="t in tables" :key="'T:' + t.id" :label="`${t.tableName}（${t.tableCode}）`" :value="'TABLE:' + t.id" />
            </el-option-group>
            <el-option-group label="视图">
              <el-option v-for="v in views" :key="'V:' + v.id" :label="`${v.viewName}（${v.viewCode}）`" :value="'VIEW:' + v.id" />
            </el-option-group>
          </el-select>
        </el-form-item>
      </template>
      <template v-if="form.menuType === 'REPORT'">
        <el-form-item label="关联报表" required>
          <el-select v-model="targetKey" style="width: 100%" @change="onTargetChange">
            <el-option v-for="r in reports" :key="r.id" :label="`${r.reportName}（${r.reportCode}）`" :value="'REPORT:' + r.id" />
          </el-select>
        </el-form-item>
      </template>
      <el-form-item label="图标">
        <el-select v-model="form.icon" filterable clearable placeholder="选择图标（可搜索）" style="width: 100%">
          <el-option v-for="n in iconNames" :key="n" :label="n" :value="n">
            <span style="display: flex; align-items: center; gap: 8px">
              <el-icon><component :is="n" /></el-icon>{{ n }}
            </span>
          </el-option>
        </el-select>
      </el-form-item>
      <el-form-item v-if="editing" label="状态">
        <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" @click="saveMenu">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as ElementPlusIcons from '@element-plus/icons-vue'
import { menuApi, tableApi } from '@/api/meta'
import { get } from '@/api/http'

const iconNames = Object.keys(ElementPlusIcons)

const tree = ref<any[]>([])
const treeRef = ref()
const tables = ref<any[]>([])
const views = ref<any[]>([])
const reports = ref<any[]>([])
const visible = ref(false)
const editing = ref<any>(null)
const parentId = ref<string | null>(null)
const form = ref<any>({})
const targetKey = ref('')

function typeLabel(t: string) {
  return t === 'DIR' ? '目录' : t === 'REPORT' ? '报表' : '数据'
}

async function load() {
  tree.value = await menuApi.tree()
  tables.value = await tableApi.list()
  try { views.value = await get<any[]>('/api/views', undefined, true) } catch { views.value = [] }
  try { reports.value = await get<any[]>('/api/reports', undefined, true) } catch { reports.value = [] }
}

function allowDrop(dragging: any, drop: any, type: string) {
  if (type === 'inner') {
    return drop.data.menuType === 'DIR'
  }
  return true
}

async function onDrop() {
  const moves: any[] = []
  const walk = (nodes: any[], pid: string | null) => {
    nodes.forEach((n, idx) => {
      moves.push({ id: n.id, parentId: pid, sortNo: idx * 10 })
      if (n.children?.length) walk(n.children, n.id)
    })
  }
  walk(tree.value, null)
  await menuApi.sort(moves)
  ElMessage.success('菜单结构已保存')
  await load()
}

function openMenu(row?: any, parent?: any) {
  editing.value = row || null
  parentId.value = parent?.id || null
  if (row) {
    form.value = { ...row }
    targetKey.value = row.targetType && row.targetId ? row.targetType + ':' + row.targetId : ''
  } else {
    form.value = { menuName: '', menuCode: '', menuType: parent ? 'DATA' : 'DIR', icon: '', status: 1 }
    targetKey.value = ''
  }
  visible.value = true
}

function onTargetChange(key: string) {
  if (editing.value || !key) return
  const [tt, tid] = key.split(':')
  const src: any = tt === 'TABLE' ? tables.value.find(t => t.id === tid)
    : tt === 'VIEW' ? views.value.find(v => v.id === tid)
      : reports.value.find(r => r.id === tid)
  if (!src) return
  form.value.menuName = src.tableName ?? src.viewName ?? src.reportName
  form.value.menuCode = src.tableCode ?? src.viewCode ?? src.reportCode
}

async function saveMenu() {
  const payload: any = { ...form.value }
  if (payload.menuType !== 'DIR') {
    const [tt, tid] = targetKey.value.split(':')
    if (!tt || !tid) {
      ElMessage.warning('请选择关联对象')
      return
    }
    payload.targetType = tt
    payload.targetId = tid
  }
  if (editing.value) {
    await menuApi.update(editing.value.id, payload)
  } else {
    payload.parentId = parentId.value
    await menuApi.create(payload)
  }
  ElMessage.success('已保存')
  visible.value = false
  await load()
}

async function removeMenu(row: any) {
  await ElMessageBox.confirm(`确认删除菜单「${row.menuName}」？不影响关联的数据表/视图/报表。`, '提示', { type: 'warning' })
  await menuApi.remove(row.id)
  ElMessage.success('已删除')
  await load()
}

onMounted(load)
</script>

<style scoped>
.card-header { display: flex; justify-content: space-between; align-items: center; }
.tree-node { display: flex; align-items: center; gap: 8px; flex: 1; font-size: 14px; padding-right: 8px; }
.node-name { font-weight: 500; }
.node-target { color: #909399; font-size: 12px; }
.node-actions { margin-left: auto; }
</style>