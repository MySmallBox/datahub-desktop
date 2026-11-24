<template>
  <div v-loading="loading">
    <el-card>
      <template #header>{{ data?.reportName || '统计报表' }}</template>
      <template v-if="data">
        <DynamicChart v-if="!['TABLE', 'CARD'].includes(data.chartType)"
                      :type="data.chartType" :columns="data.columns" :rows="data.rows" :height="380" />
        <el-row v-else-if="data.chartType === 'CARD'" :gutter="16">
          <el-col :span="8" v-for="mc in data.columns.filter((c: any) => c.kind === 'metric')" :key="mc.code">
            <el-card shadow="hover">
              <div style="color: #909399; font-size: 13px">{{ mc.name }}</div>
              <div style="font-size: 30px; font-weight: 600; margin-top: 8px">
                {{ data.rows.reduce((s: number, r: any) => s + Number(r[mc.code] || 0), 0) }}
              </div>
            </el-card>
          </el-col>
        </el-row>
        <el-table :data="data.rows" border stripe style="margin-top: 16px">
          <el-table-column v-for="col in data.columns" :key="col.code" :prop="col.code" :label="col.name" min-width="140" />
        </el-table>
      </template>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { reportApi } from '@/api/meta'
import DynamicChart from '@/components/dynamic/DynamicChart.vue'

const route = useRoute()
const code = computed(() => route.params.code as string)
const loading = ref(false)
const data = ref<any>(null)

async function load() {
  loading.value = true
  try {
    data.value = await reportApi.data(code.value)
  } finally {
    loading.value = false
  }
}

watch(code, load)
onMounted(load)
</script>