<template>
  <div v-loading="loading">
    <div v-if="!embedded" class="designer-toolbar">
      <div class="toolbar-left">
        <el-page-header v-if="!embedded" @back="$router.push('/admin/tables')">
          <template #content>列表设计：{{ tableName }}</template>
        </el-page-header>
      </div>
      <div class="toolbar-right">
        <el-button size="small" type="primary" :loading="saving" @click="save">保存布局</el-button>
      </div>
    </div>

    <el-card style="margin-top: 12px">
      <template #header>基础设置</template>
      <el-form label-width="120px" style="max-width: 640px">
        <el-form-item label="每页条数">
          <el-select v-model="layout.pageSize" style="width: 160px">
            <el-option :value="20" label="20" />
            <el-option :value="50" label="50" />
            <el-option :value="100" label="100" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词搜索字段">
          <el-select v-model="layout.keywordFields" multiple style="width: 100%">
            <el-option v-for="f in textFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="默认排序">
          <el-select v-model="sortField" style="width: 200px">
            <el-option-group label="业务字段">
              <el-option v-for="f in allFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
            </el-option-group>
            <el-option-group label="系统字段">
              <el-option v-for="f in sysFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
            </el-option-group>
          </el-select>
          <el-select v-model="sortDir" style="width: 100px; margin-left: 8px">
            <el-option value="ASC" label="升序" />
            <el-option value="DESC" label="降序" />
          </el-select>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card style="margin-top: 12px">
      <template #header>列表列配置（拖拽排序；默认不可排序）</template>
      <div class="col-header">
        <span style="width: 30px"></span>
        <span style="width: 180px">字段</span>
        <span style="width: 110px">列宽</span>
        <span style="width: 100px">对齐</span>
        <span style="width: 100px">固定</span>
        <span style="width: 90px">可排序</span>
        <span style="width: 80px">显示</span>
      </div>
      <draggable v-model="columnItems" item-key="fieldCode" handle=".drag-handle">
        <template #item="{ element }">
          <div class="col-row">
            <el-icon class="drag-handle"><Rank /></el-icon>
            <span style="width: 180px">{{ element.field.fieldName }}<br /><small style="color: #909399">{{ element.fieldCode }}</small></span>
            <el-input-number v-model="element.width" :min="60" :max="600" :step="20" size="small" style="width: 110px" controls-position="right" />
            <el-select v-model="element.align" size="small" style="width: 100px">
              <el-option value="left" label="左对齐" />
              <el-option value="center" label="居中" />
              <el-option value="right" label="右对齐" />
            </el-select>
            <el-select v-model="element.fixed" size="small" clearable style="width: 100px">
              <el-option value="left" label="左固定" />
              <el-option value="right" label="右固定" />
            </el-select>
            <el-switch v-model="element.sortable" size="small" style="width: 90px" />
            <el-switch v-model="element.visible" size="small" style="width: 80px" />
          </div>
        </template>
      </draggable>
    </el-card>

    <el-card style="margin-top: 12px">
      <template #header>
        <div class="card-header">
          <span>搜索框配置（拖拽排序）</span>
          <div>
            <el-select v-model="addQueryCode" size="small" style="width: 180px" placeholder="添加查询字段">
              <el-option v-for="f in queryCandidates" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
            </el-select>
            <el-button size="small" @click="addQuery">添加</el-button>
          </div>
        </div>
      </template>
      <div class="col-header">
        <span style="width: 30px"></span>
        <span style="width: 180px">字段</span>
        <span style="width: 130px">操作符</span>
        <span style="flex: 1">默认值</span>
        <span style="width: 60px">移除</span>
      </div>
      <draggable v-model="queryItems" item-key="fieldCode" handle=".drag-handle">
        <template #item="{ element, index }">
          <div class="col-row">
            <el-icon class="drag-handle"><Rank /></el-icon>
            <span style="width: 180px">{{ element.field.fieldName }}</span>
            <el-select v-model="element.queryOperator" size="small" style="width: 130px">
              <el-option v-for="op in opsForType(element.field.fieldType)" :key="op" :label="opLabel(op)" :value="op" />
            </el-select>
            <template v-if="['IS_NULL', 'IS_NOT_NULL'].includes(element.queryOperator)">
              <span style="flex: 1; color: #909399; font-size: 12px">无需值</span>
            </template>
            <template v-else-if="element.queryOperator === 'BETWEEN'">
              <el-input v-model="element.defaultRange[0]" size="small" placeholder="起" style="flex: 1" />
              <span style="margin: 0 4px">~</span>
              <el-input v-model="element.defaultRange[1]" size="small" placeholder="止" style="flex: 1" />
            </template>
            <el-input v-else v-model="element.defaultRaw" size="small"
                      :placeholder="element.queryOperator === 'IN' ? '多值用逗号分隔' : '默认值（留空不预设）'" style="flex: 1" />
            <el-button size="small" type="danger" link style="width: 60px" @click="queryItems.splice(index, 1)">移除</el-button>
          </div>
        </template>
      </draggable>
      <el-empty v-if="!queryItems.length" description="未配置搜索框" :image-size="50" />
    </el-card>

    <el-card style="margin-top: 12px">
      <ButtonConfigPanel ref="buttonPanelRef" :table-code="code" hide-save />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import draggable from 'vuedraggable'
import { tableApi, layoutApi, QUERY_OPS, opsForType } from '@/api/meta'
import ButtonConfigPanel from '@/components/button/ButtonConfigPanel.vue'

const route = useRoute()
const code = computed(() => route.params.code as string)
const props = defineProps<{ embedded?: boolean }>()
const embedded = computed(() => !!props.embedded)
const loading = ref(false)
const saving = ref(false)
const tableName = ref('')
const allFields = ref<any[]>([])
const sysFields = ref<any[]>([])
const layout = ref<any>({ pageSize: 20, keywordFields: [] })
const columnItems = ref<any[]>([])
const queryItems = ref<any[]>([])
const addQueryCode = ref('')
const buttonPanelRef = ref<any>(null)
const sortField = ref('create_time')
const sortDir = ref('DESC')

const textFields = computed(() => allFields.value.filter(f => ['TEXT', 'TEXTAREA', 'SERIAL'].includes(f.fieldType)))
const queryCandidates = computed(() =>
  allFields.value.filter(f => !queryItems.value.some(q => q.fieldCode === f.fieldCode)))

function opLabel(op: string) {
  return QUERY_OPS.find(o => o.value === op)?.label || op
}

async function load() {
  loading.value = true
  try {
    const detail = await tableApi.detail(code.value)
    tableName.value = detail.table.tableName
    const raw = (detail.fields || []).map((f: any) => f.field)
    allFields.value = raw.filter((f: any) => !f.isSystem)
    sysFields.value = raw.filter((f: any) => f.isSystem && f.fieldCode !== 'is_deleted')
    const l = await layoutApi.getList(code.value)
    layout.value = l
    columnItems.value = [...l.items].sort((a: any, b: any) => a.sortNo - b.sortNo)
    queryItems.value = l.items.filter((i: any) => i.isQuery)
      .sort((a: any, b: any) => a.querySortNo - b.querySortNo)
      .map((i: any) => {
        let range = ['', '']
        let raw = ''
        if (i.defaultQueryValue) {
          try {
            const parsed = JSON.parse(i.defaultQueryValue)
            if (Array.isArray(parsed)) {
              if (i.queryOperator === 'BETWEEN') range = [String(parsed[0] ?? ''), String(parsed[1] ?? '')]
              else raw = parsed.join(',')
            } else {
              raw = String(parsed)
            }
          } catch {
            raw = String(i.defaultQueryValue)
          }
        }
        return { ...i, defaultRange: range, defaultRaw: raw }
      })
    if (l.defaultSort?.length) {
      sortField.value = l.defaultSort[0].fieldCode
      sortDir.value = l.defaultSort[0].dir
    }
  } finally {
    loading.value = false
  }
}

function addQuery() {
  const f = allFields.value.find(x => x.fieldCode === addQueryCode.value)
  if (!f) return
  queryItems.value.push({
    fieldCode: f.fieldCode, field: f,
    queryOperator: opsForType(f.fieldType)[0] || 'EQ',
    defaultRaw: '', defaultRange: ['', '']
  })
  addQueryCode.value = ''
}

async function save() {
  saving.value = true
  try {
    const queryMap = new Map(queryItems.value.map((q, idx) => [q.fieldCode, { ...q, querySortNo: idx * 10 }]))
    const items = columnItems.value.map((c, idx) => {
      const q = queryMap.get(c.fieldCode)
      let defaultValue: string | null = null
      if (q) {
        if (q.queryOperator === 'BETWEEN') {
          defaultValue = (q.defaultRange[0] || q.defaultRange[1])
            ? JSON.stringify([q.defaultRange[0] || '', q.defaultRange[1] || '']) : null
        } else if (q.queryOperator === 'IN') {
          const arr = String(q.defaultRaw || '').split(/[,，]/).map(s => s.trim()).filter(Boolean)
          defaultValue = arr.length ? JSON.stringify(arr) : null
        } else if (!['IS_NULL', 'IS_NOT_NULL'].includes(q.queryOperator)) {
          defaultValue = q.defaultRaw === '' ? null : q.defaultRaw
        }
      }
      return {
        ...c,
        sortNo: idx * 10,
        isQuery: !!q,
        queryOperator: q?.queryOperator || null,
        querySortNo: q?.querySortNo ?? idx * 10,
        queryWidth: null,
        defaultQueryValue: defaultValue
      }
    })
    await layoutApi.saveList(code.value, {
      pageSize: layout.value.pageSize,
      keywordFields: layout.value.keywordFields,
      defaultSort: [{ fieldCode: sortField.value, dir: sortDir.value }],
      items
    })
    await buttonPanelRef.value?.saveButtons(true)
    ElMessage.success('布局与按钮配置已保存')
  } finally {
    saving.value = false
  }
}

defineExpose({ save, saving })

onMounted(load)
</script>

<style scoped>
.designer-toolbar { position: sticky; top: 0; z-index: 20; display: flex; align-items: flex-start; gap: 12px; background: #f5f7fa; padding: 10px 0; margin: 0; }
.toolbar-left { flex: 1; display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.toolbar-right { display: flex; gap: 8px; margin-left: auto; flex-shrink: 0; }
.card-header { display: flex; justify-content: space-between; align-items: center; }
.col-header, .col-row { display: flex; align-items: center; gap: 8px; padding: 6px 4px; font-size: 13px; }
.col-header { font-weight: 600; border-bottom: 1px solid #ebeef5; color: #606266; }
.col-row { border-bottom: 1px solid #f2f6fc; }
.drag-handle { cursor: move; color: #909399; width: 30px; }
</style>