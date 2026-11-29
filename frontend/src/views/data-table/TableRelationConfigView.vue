<template>
  <div v-loading="loading">
    <el-card>
      <template #header>
        <div class="relation-heading">
          <span>表关联管理</span>
          <span class="muted">共 {{ relations.length }} 条关联</span>
        </div>
      </template>
      <div v-if="relations.length" class="relation-list">
        <article v-for="item in relations" :key="item.id" class="relation-card">
          <div class="relation-card-heading">
            <strong>{{ relationLabel(item) }}</strong>
            <div class="relation-actions">
              <el-button size="small" @click="openOwnerFieldEditor(item)">修改关联字段</el-button>
              <el-button size="small" type="danger" plain @click="removeRelation(item)">删除关联</el-button>
            </div>
          </div>
          <div class="relation-summary">
            <el-tag size="small" :type="item.relationType === 'ONE_TO_ONE' ? 'primary' : 'success'">
              {{ item.relationType === 'ONE_TO_ONE' ? '一对一' : '一对多' }}
            </el-tag>
            <el-tag size="small" type="info">{{ item.direction === 'OUTGOING' ? '当前表发起' : '对方表发起' }}</el-tag>
            <el-tag size="small" :type="item.managedField ? 'warning' : ''">
              {{ item.managedField ? '自动创建字段' : '已有字段' }}
            </el-tag>
            <span>{{ item.sourceTableName }}（{{ item.sourceTableCode }}）</span>
            <el-icon><Right /></el-icon>
            <span>{{ item.targetTableName }}（{{ item.targetTableCode }}）</span>
            <span class="muted">匹配关系：{{ item.relatedTableCode }}.{{ item.targetFieldCode }} = {{ item.ownerTableCode }}.{{ item.ownerFieldCode }}</span>
          </div>
        </article>
      </div>
      <el-empty v-if="!loading && !relations.length" description="尚未配置表关联，请先新增关联" :image-size="70" />
    </el-card>

    <el-dialog v-model="createVisible" title="新增表关联" width="620px">
      <el-form label-width="110px">
        <el-form-item label="关联数据表" required>
          <el-select v-model="createForm.targetTableCode" filterable style="width: 100%" placeholder="选择目标表">
            <el-option v-for="table in otherTables" :key="table.tableCode"
                       :label="`${table.tableName}（${table.tableCode}）`" :value="table.tableCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联类型" required>
          <el-radio-group v-model="createForm.relationType">
            <el-radio value="ONE_TO_ONE">一对一关联表</el-radio>
            <el-radio value="ONE_TO_MANY">一对多子表</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="对方匹配字段" required>
          <el-select v-model="createForm.targetFieldCode" filterable :loading="createTargetFieldLoading"
                     style="width: 100%" placeholder="选择对方表的唯一必填字段">
            <el-option v-for="field in createTargetFieldOptions" :key="field.fieldCode"
                       :label="`${field.fieldName}（${field.fieldCode}）`" :value="field.fieldCode" />
          </el-select>
          <div class="field-empty">维护字段保存这个字段的值，用它找到对方表的数据。</div>
        </el-form-item>
        <el-form-item label="维护字段" required>
          <el-radio-group v-model="createFieldMode">
            <el-radio value="AUTO">自动创建</el-radio>
            <el-radio value="EXISTING">选择已有字段</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="createFieldMode === 'EXISTING'" label="选择字段" required>
          <el-select v-model="createFieldCode" filterable :loading="createFieldLoading"
                     style="width: 100%" placeholder="选择用于维护关联的字段">
            <el-option v-for="field in createFieldOptions" :key="field.fieldCode"
                       :label="`${field.fieldName}（${field.fieldCode}）`" :value="field.fieldCode" />
          </el-select>
          <div v-if="!createFieldLoading && createOwnerTableCode && !createFieldOptions.length" class="field-empty">
            没有可用字段。请先在「{{ createOwnerTableName }} → 字段管理」创建指向「{{ createRelatedTableName }}.{{ createForm.targetFieldCode }}」的{{ createForm.relationType === 'ONE_TO_MANY' ? '非唯一' : '' }}关联字段。
          </div>
        </el-form-item>
        <el-alert type="info" :closable="false" show-icon :title="createHint" />
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" :disabled="!canCreate" @click="createRelation">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="ownerFieldVisible" title="修改关联维护字段" width="620px">
      <el-form label-width="110px">
        <el-form-item label="字段所属表">
          <span>{{ editOwnerTableName }}（{{ editRelation?.ownerTableCode }}）</span>
        </el-form-item>
        <el-form-item label="指向数据表">
          <span>{{ editRelatedTableName }}（{{ editRelatedTableCode }}）</span>
        </el-form-item>
        <el-form-item label="对方匹配字段" required>
          <el-select v-model="editTargetFieldCode" filterable :loading="editTargetFieldLoading"
                     style="width: 100%" placeholder="选择对方表的唯一必填字段" @change="editFieldCode = ''">
            <el-option v-for="field in editTargetFieldOptions" :key="field.fieldCode"
                       :label="`${field.fieldName}（${field.fieldCode}）`" :value="field.fieldCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="维护字段" required>
          <el-select v-model="editFieldCode" filterable :loading="editFieldLoading"
                     style="width: 100%" placeholder="选择用于维护关联的字段">
            <el-option v-for="field in editFieldOptions" :key="field.fieldCode"
                       :label="`${field.fieldName}（${field.fieldCode}）`" :value="field.fieldCode" />
          </el-select>
          <div v-if="!editFieldLoading && !editFieldOptions.length" class="field-empty">
            没有符合指向和关联类型要求的关联字段。
          </div>
        </el-form-item>
        <el-alert type="warning" :closable="false" show-icon
                  title="切换后立即按新字段匹配关联数据；已有维护字段的值也必须与新匹配字段的值一致。原自动字段无数据且无引用时自动删除；有数据则保留并解除保护。已有字段不会被删除。" />
      </el-form>
      <template #footer>
        <el-button @click="ownerFieldVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingOwnerField" :disabled="!editFieldCode || !editTargetFieldCode" @click="saveOwnerField">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { tableApi } from '@/api/meta'

const props = defineProps<{ tableCode: string }>()
const loading = ref(false)
const creating = ref(false)
const relations = ref<any[]>([])
const allTables = ref<any[]>([])
const createVisible = ref(false)
const createForm = ref<any>({ targetTableCode: '', relationType: 'ONE_TO_ONE', targetFieldCode: 'id' })
const createFieldMode = ref<'AUTO' | 'EXISTING'>('AUTO')
const createFieldCode = ref('')
const createFields = ref<any[]>([])
const createTargetFields = ref<any[]>([])
const createFieldLoading = ref(false)
const createTargetFieldLoading = ref(false)
const ownerFieldVisible = ref(false)
const savingOwnerField = ref(false)
const editRelation = ref<any>(null)
const editFieldCode = ref('')
const editTargetFieldCode = ref('id')
const editFields = ref<any[]>([])
const editTargetFields = ref<any[]>([])
const editFieldLoading = ref(false)
const editTargetFieldLoading = ref(false)

const otherTables = computed(() => allTables.value.filter(table => table.tableCode !== props.tableCode))
const currentTableName = computed(() => tableName(props.tableCode))
const createOwnerTableCode = computed(() => createForm.value.relationType === 'ONE_TO_ONE'
  ? props.tableCode : createForm.value.targetTableCode)
const createRelatedTableCode = computed(() => createForm.value.relationType === 'ONE_TO_ONE'
  ? createForm.value.targetTableCode : props.tableCode)
const createOwnerTableName = computed(() => tableName(createOwnerTableCode.value))
const createRelatedTableName = computed(() => tableName(createRelatedTableCode.value))
const createTargetFieldOptions = computed(() => targetFieldOptions(createTargetFields.value))
const createFieldOptions = computed(() => compatibleFields(
  createFields.value, createRelatedTableCode.value, createForm.value.targetFieldCode,
  createForm.value.relationType, ''))
const canCreate = computed(() => Boolean(createForm.value.targetTableCode)
  && createTargetFieldOptions.value.some(field => field.fieldCode === createForm.value.targetFieldCode)
  && (createFieldMode.value === 'AUTO' || createFieldCode.value))
const createHint = computed(() => createForm.value.relationType === 'ONE_TO_ONE'
  ? `当前表「${currentTableName.value}」的维护字段可空且不要求唯一；「${createRelatedTableName.value}」的匹配字段必须启用、必填且唯一。`
  : `子表「${createOwnerTableName.value}」的维护字段可空且不能唯一；当前表「${currentTableName.value}」的匹配字段必须启用、必填且唯一。`)
const editOwnerTableCode = computed(() => editRelation.value?.ownerTableCode || '')
const editRelatedTableCode = computed(() => editRelation.value?.relationType === 'ONE_TO_ONE'
  ? editRelation.value?.targetTableCode : editRelation.value?.sourceTableCode)
const editOwnerTableName = computed(() => tableName(editOwnerTableCode.value))
const editRelatedTableName = computed(() => tableName(editRelatedTableCode.value))
const editTargetFieldOptions = computed(() => targetFieldOptions(editTargetFields.value))
const editFieldOptions = computed(() => compatibleFields(
  editFields.value, editRelatedTableCode.value, editTargetFieldCode.value,
  editRelation.value?.relationType, editRelation.value?.ownerFieldCode))

function tableName(code: string) {
  return allTables.value.find(table => table.tableCode === code)?.tableName || code || '未选择'
}

function targetFieldOptions(items: any[]) {
  return items.map(item => item.field).filter(field => Number(field.status) === 1
    && Number(field.isRequired) === 1 && (Number(field.isUnique) === 1 || field.fieldCode === 'id'))
}

function compatibleFields(items: any[], relatedTableCode: string, targetFieldCode: string,
                          relationType: string, currentFieldCode: string) {
  if (!relatedTableCode || !targetFieldCode) return []
  return items.filter(item => {
    const field = item.field
    return Number(field.status) === 1
      && Number(field.isSystem) !== 1
      && field.fieldType === 'RELATION'
      && item.relation?.targetTableCode === relatedTableCode
      && item.relation?.targetFieldCode === targetFieldCode
      && (relationType !== 'ONE_TO_MANY' || Number(field.isUnique) !== 1)
      && (field.fieldCode === currentFieldCode || !item.tableRelationManaged)
  }).map(item => item.field)
}

function relationLabel(item: any) {
  const direction = item.direction === 'OUTGOING' ? '当前表发起' : '对方发起'
  return `${item.sourceTableName} → ${item.targetTableName} · ${item.relationType === 'ONE_TO_ONE' ? '一对一' : '一对多'} · ${direction}`
}

async function load() {
  loading.value = true
  try {
    const [items, tables] = await Promise.all([tableApi.relations(props.tableCode), tableApi.list()])
    relations.value = items
    allTables.value = tables
  } finally {
    loading.value = false
  }
}

watch([createVisible, createOwnerTableCode], async ([visible, code]) => {
  createFields.value = []
  createFieldCode.value = ''
  if (!visible || !code) return
  createFieldLoading.value = true
  try {
    const detail = await tableApi.detail(code)
    createFields.value = detail.fields || []
  } finally {
    createFieldLoading.value = false
  }
})

watch([createVisible, createRelatedTableCode], async ([visible, code]) => {
  createTargetFields.value = []
  createForm.value.targetFieldCode = 'id'
  if (!visible || !code) return
  createTargetFieldLoading.value = true
  try {
    const detail = await tableApi.detail(code)
    createTargetFields.value = detail.fields || []
  } finally {
    createTargetFieldLoading.value = false
  }
})

watch(() => createForm.value.targetFieldCode, () => {
  createFieldCode.value = ''
})

watch(() => createForm.value.relationType, () => {
  createFieldCode.value = ''
})

watch([ownerFieldVisible, editOwnerTableCode], async ([visible, code]) => {
  editFields.value = []
  if (!visible || !code) return
  editFieldLoading.value = true
  try {
    const detail = await tableApi.detail(code)
    editFields.value = detail.fields || []
  } finally {
    editFieldLoading.value = false
  }
})

watch([ownerFieldVisible, editRelatedTableCode], async ([visible, code]) => {
  editTargetFields.value = []
  if (!visible || !code) return
  editTargetFieldLoading.value = true
  try {
    const detail = await tableApi.detail(code)
    editTargetFields.value = detail.fields || []
  } finally {
    editTargetFieldLoading.value = false
  }
})

function openCreate() {
  createForm.value = { targetTableCode: '', relationType: 'ONE_TO_ONE', targetFieldCode: 'id' }
  createFieldMode.value = 'AUTO'
  createFieldCode.value = ''
  createVisible.value = true
}

async function createRelation() {
  if (!canCreate.value) return
  creating.value = true
  try {
    const payload: any = { ...createForm.value }
    if (createFieldMode.value === 'EXISTING') payload.ownerFieldCode = createFieldCode.value
    const created = await tableApi.createRelation(props.tableCode, payload)
    createVisible.value = false
    await load()
    ElMessage.success(created.relationType === 'ONE_TO_ONE'
      ? '表关联已创建，可到列表设计配置对方表字段，也可到详情设计配置关联展示'
      : '表关联已创建，请到详情设计 → 关联列表配置展示')
  } finally {
    creating.value = false
  }
}

function openOwnerFieldEditor(relation: any) {
  if (!relation) return
  editRelation.value = relation
  editFieldCode.value = relation.ownerFieldCode || ''
  editTargetFieldCode.value = relation.targetFieldCode || 'id'
  ownerFieldVisible.value = true
}

async function saveOwnerField() {
  const relation = editRelation.value
  if (!relation || !editFieldCode.value || !editTargetFieldCode.value) return
  savingOwnerField.value = true
  try {
    await tableApi.updateRelationOwnerField(props.tableCode, relation.id, {
      ownerFieldCode: editFieldCode.value,
      targetFieldCode: editTargetFieldCode.value
    })
    ownerFieldVisible.value = false
    ElMessage.success('关联维护字段已更新')
    await load()
  } finally {
    savingOwnerField.value = false
  }
}

async function removeRelation(relation: any) {
  if (!relation) return
  await ElMessageBox.confirm(
    `确认删除「${relation.sourceTableName} → ${relation.targetTableName}」关联？${relation.managedField
      ? '自动维护字段已有数据时将禁止删除。'
      : '关联将移除，已有维护字段会保留。'}`,
    '删除表关联', { type: 'warning' })
  await tableApi.removeRelation(props.tableCode, relation.id)
  ElMessage.success('表关联已删除')
  await load()
}

defineExpose({ openCreate })
onMounted(load)
</script>

<style scoped>
.relation-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.relation-list { display: grid; gap: 12px; }
.relation-card { padding: 14px; border: 1px solid var(--el-border-color-lighter); border-radius: 6px; background: #fff; }
.relation-card-heading { display: flex; align-items: center; gap: 12px; }
.relation-card-heading strong { flex: 1; min-width: 0; color: #303133; font-size: 14px; line-height: 1.6; }
.relation-actions { display: flex; flex: none; gap: 8px; }
.relation-actions .el-button { margin-left: 0; }
.relation-summary { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-top: 12px; font-size: 13px; }
.muted { color: #909399; font-size: 12px; }
.field-empty { margin-top: 6px; color: #909399; font-size: 12px; line-height: 1.6; }
@media (max-width: 760px) {
  .relation-card-heading { align-items: flex-start; flex-direction: column; }
  .relation-actions { width: 100%; }
}
</style>
