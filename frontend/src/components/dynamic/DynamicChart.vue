<template>
  <div ref="chartRef" :style="{ width: '100%', height: height + 'px' }"></div>
</template>

<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import * as echarts from 'echarts'

const props = defineProps<{
  type: string
  columns: any[]
  rows: any[]
  height?: number
}>()

const chartRef = ref<HTMLElement>()
let chart: echarts.ECharts | null = null

function render() {
  if (!chartRef.value) return
  if (!chart) chart = echarts.init(chartRef.value)
  const groupCol = props.columns.find(c => c.kind === 'group')
  const metricCols = props.columns.filter(c => c.kind === 'metric')
  if (!groupCol || !metricCols.length) {
    chart.clear()
    return
  }
  const categories = props.rows.map(r => String(r[groupCol.code] ?? '(空)'))
  const series = metricCols.map(mc => ({
    name: mc.name,
    type: props.type === 'LINE' ? 'line' : 'bar',
    data: props.rows.map(r => Number(r[mc.code] ?? 0)),
    ...(props.type === 'PIE' ? { radius: '60%' } : {})
  }))

  let option: any
  if (props.type === 'PIE') {
    option = {
      tooltip: { trigger: 'item' },
      legend: { bottom: 0 },
      series: [{
        type: 'pie',
        radius: '60%',
        data: props.rows.map(r => ({ name: String(r[groupCol.code] ?? '(空)'), value: Number(r[metricCols[0].code] ?? 0) }))
      }]
    }
  } else if (props.type === 'HBAR') {
    option = {
      tooltip: { trigger: 'axis' },
      legend: { bottom: 0 },
      grid: { left: 100, right: 30, top: 30, bottom: 40 },
      xAxis: { type: 'value' },
      yAxis: { type: 'category', data: categories },
      series: series.map(s => ({ ...s, type: 'bar' }))
    }
  } else {
    option = {
      tooltip: { trigger: 'axis' },
      legend: { bottom: 0 },
      grid: { left: 60, right: 30, top: 30, bottom: 40 },
      xAxis: { type: 'category', data: categories },
      yAxis: { type: 'value' },
      series
    }
  }
  chart.setOption(option, true)
}

function resize() {
  chart?.resize()
}

watch(() => [props.type, props.rows, props.columns], render, { deep: true })
onMounted(() => {
  render()
  window.addEventListener('resize', resize)
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', resize)
  chart?.dispose()
})
</script>