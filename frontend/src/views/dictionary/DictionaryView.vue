<template>
  <el-row :gutter="16">
    <el-col :span="11">
      <el-card>
        <template #header>
          <div class="card-header">
            <span>数据字典</span>
            <el-button type="primary" size="small" @click="openDict()">
              <el-icon><Plus /></el-icon>&nbsp;新增
            </el-button>
          </div>
        </template>
        <el-table :data="dicts" v-loading="loading" border highlight-current-row @current-change="onSelect">
          <el-table-column prop="dictName" label="名称" min-width="180" show-overflow-tooltip />
          <el-table-column prop="dictCode" label="编码" min-width="180" show-overflow-tooltip />
          <el-table-column label="状态" width="70">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '禁用' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110">
            <template #default="{ row }">
              <el-button size="small" type="primary" link @click.stop="openDict(row)">编辑</el-button>
              <el-button size="small" type="danger" link @click.stop="removeDict(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </el-col>
    <el-col :span="13">
      <el-card>
        <template #header>
          <div class="card-header">
            <span>字典明细{{ current ? '：' + current.dictName : '' }}</span>
            <el-button type="primary" size="small" :disabled="!current" @click="openItem()">
              <el-icon><Plus /></el-icon>&nbsp;新增明细
            </el-button>
          </div>
        </template>
        <el-alert type="info" :closable="false" title="拖拽行可调整排序；被业务数据使用的明细不可删除" style="margin-bottom: 12px" />
        <draggable v-model="items" item-key="id" handle=".drag-handle" @end="onSortEnd" :disabled="!current">
          <template #item="{ element }">
            <div class="item-row">
              <el-icon class="drag-handle"><Rank /></el-icon>
              <span class="item-name">{{ element.itemName }}</span>
              <el-tag size="small" type="info">{{ element.itemCode }}</el-tag>
              <span class="item-desc">{{ element.description }}</span>
              <el-switch size="small" :model-value="element.status === 1" @change="(v: boolean) => toggleItem(element, v)" />
              <el-button size="small" type="primary" link @click="openItem(element)">编辑</el-button>
              <el-button size="small" type="danger" link @click="removeItem(element)">删除</el-button>
            </div>
          </template>
        </draggable>
        <el-empty v-if="!items.length" description="暂无明细" :image-size="60" />
      </el-card>
    </el-col>
  </el-row>

  <el-dialog v-model="dictVisible" :title="editingDict ? '编辑字典' : '新增字典'" width="480px">
    <el-form :model="dictForm" label-width="90px">
      <el-form-item label="字典名称" required>
        <el-input v-model="dictForm.dictName" />
      </el-form-item>
      <el-form-item label="字典编码" required>
        <el-input v-model="dictForm.dictCode" :disabled="!!editingDict" placeholder="如 YESNO（小写自动转大写）"
                  @input="(v: string) => (dictForm.dictCode = v.toUpperCase())" />
      </el-form-item>
      <el-form-item label="描述">
        <el-input v-model="dictForm.description" type="textarea" :rows="2" />
      </el-form-item>
      <el-form-item v-if="editingDict" label="状态">
        <el-switch v-model="dictForm.status" :active-value="1" :inactive-value="0" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="dictVisible = false">取消</el-button>
      <el-button type="primary" @click="saveDict">保存</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="itemVisible" :title="editingItem ? '编辑明细' : '新增明细'" width="480px">
    <el-form :model="itemForm" label-width="90px">
      <el-form-item label="明细名称" required>
        <el-input v-model="itemForm.itemName" />
      </el-form-item>
      <el-form-item label="明细编码" required>
        <el-input v-model="itemForm.itemCode" :disabled="!!editingItem" placeholder="实际存储值，如 1" />
      </el-form-item>
      <el-form-item label="描述">
        <el-input v-model="itemForm.description" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="itemVisible = false">取消</el-button>
      <el-button type="primary" @click="saveItem">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import draggable from 'vuedraggable'
import { dictApi } from '@/api/meta'

const dicts = ref<any[]>([])
const items = ref<any[]>([])
const current = ref<any>(null)
const loading = ref(false)

const dictVisible = ref(false)
const editingDict = ref<any>(null)
const dictForm = ref<any>({})
const itemVisible = ref(false)
const editingItem = ref<any>(null)
const itemForm = ref<any>({})

async function load() {
  loading.value = true
  try {
    dicts.value = await dictApi.list()
  } finally {
    loading.value = false
  }
}

async function onSelect(row: any) {
  current.value = row
  if (row) {
    items.value = await dictApi.items(row.dictCode)
  } else {
    items.value = []
  }
}

function openDict(row?: any) {
  editingDict.value = row || null
  dictForm.value = row ? { ...row } : { dictName: '', dictCode: '', description: '', status: 1 }
  dictVisible.value = true
}

async function saveDict() {
  if (editingDict.value) {
    await dictApi.update(editingDict.value.dictCode, dictForm.value)
  } else {
    await dictApi.create(dictForm.value)
  }
  ElMessage.success('已保存')
  dictVisible.value = false
  await load()
}

async function removeDict(row: any) {
  await ElMessageBox.confirm(`确认删除字典「${row.dictName}」及其全部明细？`, '提示', { type: 'warning' })
  await dictApi.remove(row.dictCode)
  ElMessage.success('已删除')
  if (current.value?.id === row.id) {
    current.value = null
    items.value = []
  }
  await load()
}

function openItem(row?: any) {
  editingItem.value = row || null
  itemForm.value = row ? { ...row } : { itemName: '', itemCode: '', description: '' }
  itemVisible.value = true
}

async function saveItem() {
  if (editingItem.value) {
    await dictApi.updateItem(current.value.dictCode, editingItem.value.id, itemForm.value)
  } else {
    await dictApi.addItem(current.value.dictCode, itemForm.value)
  }
  ElMessage.success('已保存')
  itemVisible.value = false
  items.value = await dictApi.items(current.value.dictCode)
}

async function toggleItem(row: any, v: boolean) {
  await dictApi.updateItem(current.value.dictCode, row.id, { status: v ? 1 : 0 })
  row.status = v ? 1 : 0
  ElMessage.success(v ? '已启用' : '已禁用（历史数据仍可展示）')
}

async function removeItem(row: any) {
  await ElMessageBox.confirm(`确认删除明细「${row.itemName}」？`, '提示', { type: 'warning' })
  await dictApi.removeItem(current.value.dictCode, row.id)
  ElMessage.success('已删除')
  items.value = await dictApi.items(current.value.dictCode)
}

async function onSortEnd() {
  await dictApi.sortItems(current.value.dictCode, items.value.map(i => i.id))
  ElMessage.success('排序已保存')
}

onMounted(load)
</script>

<style scoped>
.card-header { display: flex; justify-content: space-between; align-items: center; }
.item-row { display: flex; align-items: center; gap: 10px; padding: 8px 10px; border: 1px solid #ebeef5; border-radius: 4px; margin-bottom: 6px; background: #fff; }
.drag-handle { cursor: move; color: #909399; }
.item-name { font-weight: 500; min-width: 80px; }
.item-desc { flex: 1; color: #909399; font-size: 12px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>