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
