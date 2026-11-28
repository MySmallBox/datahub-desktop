<template>
  <div class="designer-workspace">
    <aside class="designer-workspace-side designer-workspace-left">
      <slot name="left" />
    </aside>
    <main class="designer-workspace-main">
      <slot />
    </main>
    <aside class="designer-workspace-side designer-workspace-right">
      <slot name="right" />
    </aside>
  </div>
</template>

<style scoped>
.designer-workspace {
  display: grid;
  grid-template-columns: minmax(0, 5fr) minmax(0, 13fr) minmax(0, 6fr);
  gap: 12px;
  width: 100%;
  align-items: start;
}

.designer-workspace-main,
.designer-workspace-side {
  min-width: 0;
}

.designer-workspace-main {
  --el-font-size-extra-small: 11px;
  --el-font-size-small: 12px;
  --el-font-size-base: 12px;
  --el-font-size-large: 14px;
  --el-component-size: 30px;
  --el-component-size-small: 28px;
  --el-card-padding: 14px;
  font-size: 12px;
  line-height: 1.5;
}

.designer-workspace-main :deep(.el-card__header) {
  padding: 10px 14px;
}

.designer-workspace-main :deep(.el-card__body) {
  padding: 12px 14px;
}

.designer-workspace-main :deep(.el-form-item) {
  margin-bottom: 6px;
}

.designer-workspace-main :deep(.el-form-item__label) {
  font-size: 12px;
  line-height: 20px;
}

.designer-workspace-main :deep(.el-tabs__header) {
  margin-bottom: 8px;
}

.designer-workspace-main :deep(.el-tabs__item),
.designer-workspace-main :deep(.el-empty__description p) {
  font-size: 12px;
}

.designer-workspace-side {
  position: sticky;
  top: 56px;
  max-height: calc(100vh - 72px);
  overflow: auto;
  scrollbar-width: thin;
}

@media (max-width: 900px) {
  .designer-workspace {
    grid-template-columns: minmax(0, 1fr);
  }

  .designer-workspace-side {
    position: static;
    max-height: none;
    overflow: visible;
  }
}
</style>
