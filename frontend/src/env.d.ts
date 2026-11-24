/// <reference types="vite/client" />

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<{}, {}, any>
  export default component
}

interface DataHubBridge {
  getBackendInfo: () => Promise<{ apiBase: string; token: string }>
  platform: string
}

declare global {
  interface Window {
    datahub?: DataHubBridge
  }
}

export {}