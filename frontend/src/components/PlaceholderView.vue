<template>
  <el-empty :description="title + '（建设中）'">
    <template #image>
      <el-icon :size="60" color="#c0c4cc"><Box /></el-icon>
    </template>
  </el-empty>
</template>

<script setup lang="ts">
defineProps<{ title: string }>()
</script>