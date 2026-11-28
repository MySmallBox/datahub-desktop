<template>
  <el-upload
    :action="uploadAction"
    :headers="headers"
    :data="{ kind: kind }"
    :file-list="fileList"
    :limit="config.maxCount || 5"
    :accept="acceptStr"
    :before-upload="beforeUpload"
    :on-success="onSuccess"
    :on-remove="onRemove"
    :on-error="onError"
    :on-preview="onPreview"
    :disabled="disabled || readonly"
    :list-type="kind === 'image' ? 'picture-card' : 'text'"
  >
    <el-icon v-if="kind === 'image'"><Plus /></el-icon>
    <el-button v-else type="primary" plain size="small" :disabled="disabled || readonly">
      <el-icon><Upload /></el-icon>&nbsp;上传文件
    </el-button>
    <template #tip>
      <div class="el-upload__tip">
        {{ kind === 'image' ? '支持 jpg/jpeg/png/webp' : '附件' }}，单文件不超过 {{ config.maxSizeMB || (kind === 'image' ? 10 : 50) }}MB
      </div>
    </template>
  </el-upload>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { fileApi } from '@/api/meta'
import { getApiBase, getToken } from '@/api/http'

const props = defineProps<{
  modelValue?: string
  config: any
  kind: 'image' | 'attachment'
  disabled?: boolean
  readonly?: boolean
}>()
const emit = defineEmits(['update:modelValue'])

const fileList = ref<any[]>([])
const ids = ref<string[]>([])

const uploadAction = computed(() => getApiBase() + fileApi.uploadUrl)
const headers = computed(() => ({ 'X-Auth-Token': getToken() }))
const acceptStr = computed(() => {
  const accept: string[] = props.config?.accept || []
  return accept.length ? accept.map(e => '.' + e).join(',') : ''
})

function parseIds(v?: string): string[] {
  if (!v) return []
  try {
    const parsed = JSON.parse(v)
    return Array.isArray(parsed) ? parsed.filter(Boolean).map(String) : []
  } catch {
    return []
  }
}

async function loadFiles() {
  ids.value = parseIds(props.modelValue)
  const list: any[] = []
  for (const id of ids.value) {
    try {
      const info = await fileApi.info(id)
      list.push({
        name: info.fileName,
        url: getApiBase() + fileApi.previewUrl(id) + '?X-Auth-Token=' + getToken(),
        fileId: id,
        status: 'success'
      })
    } catch {
      list.push({ name: id, fileId: id, status: 'success' })
    }
  }
  fileList.value = list
}

function beforeUpload(file: File) {
  const maxMB = props.config?.maxSizeMB || (props.kind === 'image' ? 10 : 50)
  if (file.size > maxMB * 1024 * 1024) {
    ElMessage.error(`文件大小不能超过 ${maxMB}MB`)
    return false
  }
  return true
}

function emitIds() {
  emit('update:modelValue', ids.value.length ? JSON.stringify(ids.value) : null)
}

function onSuccess(response: any, file: any) {
  if (response?.success && response.data?.id) {
    ids.value.push(response.data.id)
    file.fileId = response.data.id
    file.url = getApiBase() + fileApi.previewUrl(response.data.id) + '?X-Auth-Token=' + getToken()
    emitIds()
  } else {
    ElMessage.error(response?.message || '上传失败')
    fileList.value = fileList.value.filter(f => f.uid !== file.uid)
  }
}

function onRemove(file: any) {
  ids.value = ids.value.filter(id => id !== file.fileId)
  emitIds()
}

function onError() {
  ElMessage.error('上传失败，请检查网络或文件类型')
}

function onPreview(file: any) {
  if (file.url) window.open(file.url, '_blank')
}

watch(() => props.modelValue, (v) => {
  const parsed = parseIds(v)
  if (JSON.stringify(parsed) !== JSON.stringify(ids.value)) loadFiles()
})
onMounted(loadFiles)
</script>