const { contextBridge, ipcRenderer } = require('electron')

contextBridge.exposeInMainWorld('datahub', {
  getBackendInfo: () => ipcRenderer.invoke('datahub:backend-info'),
  platform: process.platform
})