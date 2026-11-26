<template>
  <div class="file-value" :class="{ compact }">
    <template v-if="type === 'IMAGE'">
      <div v-if="!ids.length" class="image-placeholder"><el-icon><Picture /></el-icon></div>
      <el-image
        v-for="(id, index) in ids"
        :key="id"
        :src="previewUrl(id)"
        :preview-src-list="previewUrls"
        :initial-index="index"
        fit="cover"
        class="image-thumb"
        preview-teleported
        hide-on-click-modal
      />
      <span v-if="ids.length > 1" class="file-count">+{{ ids.length - 1 }}</span>
    </template>
    <template v-else>
      <el-link
        v-for="(id, index) in ids"
        :key="id"
        type="primary"
        :href="downloadUrl(id)"
        target="_blank"
        class="file-link"
      >{{ names[id] || `文件 ${index + 1}` }}</el-link>
      <span v-if="!ids.length">-</span>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { fileApi } from '@/api/meta'
import { getApiBase, getToken } from '@/api/http'

const props = withDefaults(defineProps<{
  value: any
  type: 'IMAGE' | 'FILE'
  names?: Record<string, string>
  compact?: boolean
}>(), {
  names: () => ({}),
  compact: false
})

const ids = computed(() => {
  if (!props.value) return []
  try {
    const parsed = JSON.parse(String(props.value))
    return Array.isArray(parsed) ? parsed.filter(Boolean).map(String) : [String(parsed)]
  } catch {
    return [String(props.value)]
  }
})
const previewUrls = computed(() => ids.value.map(previewUrl))
const previewUrl = (id: string) => getApiBase() + fileApi.previewUrl(id) + '?X-Auth-Token=' + getToken()
const downloadUrl = (id: string) => getApiBase() + fileApi.downloadUrl(id) + '?X-Auth-Token=' + getToken()
</script>

<style scoped>
.file-value { display: flex; align-items: center; gap: 5px; min-width: 0; }
.image-thumb { flex: none; width: 36px; height: 36px; border-radius: 4px; background: #f5f7fa; }
.compact .image-thumb { width: 30px; height: 30px; }
.image-placeholder { display: flex; align-items: center; justify-content: center; flex: none; width: 36px; height: 36px; color: #a8abb2; background: #f5f7fa; border-radius: 4px; font-size: 20px; }
.file-count { flex: none; color: #909399; font-size: 11px; }
.file-link { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
:global(.el-image-viewer__img) { width: 50vw !important; max-width: 50vw !important; max-height: 50vh !important; object-fit: contain; }
</style>
