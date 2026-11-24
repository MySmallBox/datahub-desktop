<template>
  <div>
    <el-card>
      <template #header>
        <div class="card-header">
          <span>统计报表（可视化配置，无需 SQL）</span>
          <el-button type="primary" size="small" @click="openReport()">
            <el-icon><Plus /></el-icon>&nbsp;新增报表
          </el-button>
        </div>
      </template>
      <el-table :data="reports" v-loading="loading" border stripe>
        <el-table-column prop="reportName" label="报表名称" width="160" />
        <el-table-column prop="reportCode" label="编码" width="140" />
        <el-table-column label="数据来源" width="120">
          <template #default="{ row }">{{ row.sourceType === 'TABLE' ? '数据表' : '视图' }}</template>
        </el-table-column>
        <el-table-column label="图表" width="100">
          <template #default="{ row }">{{ chartLabel(row.chartType) }}</template>
        </el-table-column>
        <el-table-column prop="description" label="描述" min-width="140" show-overflow-tooltip />
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" link @click="openReport(row)">编辑</el-button>
            <el-button size="small" link @click="preview(row)">预览</el-button>
            <el-button size="small" type="danger" link @click="removeReport(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="visible" :title="editing ? '编辑报表' : '新增报表'" width="820px" top="5vh">
      <el-form label-width="90px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="报表名称" required>
              <el-input v-model="form.reportName" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="报表编码" required>
              <el-input v-model="form.reportCode" :disabled="!!editing" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="来源类型">
              <el-radio-group v-model="form.sourceType" @change="form.sourceId = ''">
                <el-radio value="TABLE">数据表</el-radio>
                <el-radio value="VIEW">视图</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="数据来源" required>
              <el-select v-model="form.sourceId" style="width: 100%" @change="onSourceChange">
                <el-option v-for="s in sourceOptions" :key="s.id" :label="s.label" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="分组字段">
          <div v-for="(g, i) in form.groupConfig" :key="i" style="display: flex; gap: 8px; margin-bottom: 6px">
            <el-select v-model="g.fieldCode" size="small" style="width: 200px" placeholder="字段">
              <el-option v-for="f in sourceFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
            </el-select>
            <el-select v-model="g.granularity" size="small" style="width: 140px" clearable placeholder="时间粒度">
              <el-option label="年" value="YEAR" />
              <el-option label="季度" value="QUARTER" />
              <el-option label="月" value="MONTH" />
              <el-option label="日" value="DAY" />
            </el-select>
            <el-icon style="cursor: pointer" @click="form.groupConfig.splice(i, 1)"><Close /></el-icon>
          </div>
          <el-button size="small" link type="primary" @click="form.groupConfig.push({ fieldCode: '', granularity: '' })">+ 添加分组</el-button>
        </el-form-item>
        <el-form-item label="统计指标" required>
          <div v-for="(m, i) in form.metricConfig" :key="i" style="display: flex; gap: 8px; margin-bottom: 6px">
            <el-select v-model="m.agg" size="small" style="width: 140px">
              <el-option label="记录数 COUNT" value="COUNT" />
              <el-option label="求和 SUM" value="SUM" />
              <el-option label="平均 AVG" value="AVG" />
              <el-option label="最大 MAX" value="MAX" />
              <el-option label="最小 MIN" value="MIN" />
              <el-option label="去重计数" value="DISTINCT_COUNT" />
            </el-select>
            <el-select v-model="m.fieldCode" size="small" style="width: 180px" clearable placeholder="字段(COUNT可空)">
              <el-option v-for="f in sourceFields" :key="f.fieldCode" :label="f.fieldName" :value="f.fieldCode" />
            </el-select>
            <el-input v-model="m.alias" size="small" style="width: 140px" placeholder="指标别名" />
            <el-icon style="cursor: pointer" @click="form.metricConfig.splice(i, 1)"><Close /></el-icon>
          </div>
          <el-button size="small" link type="primary" @click="form.metricConfig.push({ agg: 'SUM', fieldCode: '', alias: '' })">+ 添加指标</el-button>
        </el-form-item>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="图表类型">
              <el-select v-model="form.chartType" style="width: 100%">
                <el-option label="柱状图" value="BAR" />
                <el-option label="折线图" value="LINE" />
                <el-option label="饼图" value="PIE" />
                <el-option label="条形图" value="HBAR" />
                <el-option label="数值卡片" value="CARD" />
                <el-option label="统计表格" value="TABLE" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="描述">
              <el-input v-model="form.description" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" @click="saveReport">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="previewVisible" :title="'报表预览：' + (previewData?.reportName || '')" width="860px">
      <template v-if="previewData">
        <DynamicChart v-if="!['TABLE', 'CARD'].includes(previewData.chartType)"
                      :type="previewData.chartType" :columns="previewData.columns" :rows="previewData.rows" :height="340" />
        <el-row v-else-if="previewData.chartType === 'CARD'" :gutter="16">
          <el-col :span="8" v-for="mc in previewData.columns.filter((c: any) => c.kind === 'metric')" :key="mc.code">
            <el-card shadow="hover">
              <div style="color: #909399; font-size: 13px">{{ mc.name }}</div>
              <div style="font-size: 28px; font-weight: 600; margin-top: 8px">
                {{ previewData.rows.reduce((s: number, r: any) => s + Number(r[mc.code] || 0), 0) }}
              </div>
            </el-card>
          </el-col>
        </el-row>
        <el-table :data="previewData.rows" border size="small" style="margin-top: 12px" max-height="300">
          <el-table-column v-for="col in previewData.columns" :key="col.code" :prop="col.code" :label="col.name" min-width="120" />
        </el-table>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { reportApi, tableApi, viewApi } from '@/api/meta'
import DynamicChart from '@/components/dynamic/DynamicChart.vue'

const reports = ref<any[]>([])
const tables = ref<any[]>([])
const views = ref<any[]>([])
const loading = ref(false)
const visible = ref(false)
const editing = ref<any>(null)
const form = ref<any>({})
const sourceFields = ref<any[]>([])
const previewVisible = ref(false)
const previewData = ref<any>(null)

const sourceOptions = computed(() =>
  form.value.sourceType === 'VIEW'
    ? views.value.map(v => ({ id: v.id, label: `${v.viewName}（${v.viewCode}）` }))
    : tables.value.map(t => ({ id: t.id, label: `${t.tableName}（${t.tableCode}）` })))

function chartLabel(t: string) {
  return { BAR: '柱状图', LINE: '折线图', PIE: '饼图', HBAR: '条形图', CARD: '数值卡片', TABLE: '表格' }[t] || t
}

async function load() {
  loading.value = true
  try {
    reports.value = await reportApi.list()
    tables.value = await tableApi.list()
    views.value = await viewApi.list()
  } finally {
    loading.value = false
  }
}

function openReport(row?: any) {
  editing.value = row || null
  if (row) {
    form.value = {
      ...row,
      groupConfig: row.groupConfig ? JSON.parse(row.groupConfig) : [],
      metricConfig: JSON.parse(row.metricConfig || '[]')
    }
    onSourceChange(row.sourceId)
  } else {
    form.value = { reportName: '', reportCode: '', description: '', sourceType: 'TABLE', sourceId: '', groupConfig: [], metricConfig: [{ agg: 'COUNT', fieldCode: '', alias: '' }], chartType: 'BAR' }
    sourceFields.value = []
  }
  visible.value = true
}

async function onSourceChange(sourceId: string) {
  if (!sourceId) {
    sourceFields.value = []
    return
  }
  if (form.value.sourceType === 'VIEW') {
    const v = views.value.find(x => x.id === sourceId)
    if (v) {
      const d = await viewApi.detail(v.viewCode)
      sourceFields.value = d.fields
    }
  } else {
    const t = tables.value.find(x => x.id === sourceId)
    if (t) {
      const d = await tableApi.detail(t.tableCode)
      sourceFields.value = (d.fields || []).map((f: any) => f.field).filter((f: any) => !f.isSystem)
    }
  }
}

async function saveReport() {
  const payload = { ...form.value }
  if (editing.value) {
    await reportApi.update(editing.value.reportCode, payload)
  } else {
    await reportApi.create(payload)
  }
  ElMessage.success('已保存')
  visible.value = false
  await load()
}

async function preview(row: any) {
  previewData.value = await reportApi.data(row.reportCode)
  previewVisible.value = true
}

async function removeReport(row: any) {
  await ElMessageBox.confirm(`确认删除报表「${row.reportName}」？`, '提示', { type: 'warning' })
  await reportApi.remove(row.reportCode)
  ElMessage.success('已删除')
  await load()
}

onMounted(load)
</script>

<style scoped>
.card-header { display: flex; justify-content: space-between; align-items: center; }
</style>