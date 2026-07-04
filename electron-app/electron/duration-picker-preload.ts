import { contextBridge, ipcRenderer } from 'electron'

contextBridge.exposeInMainWorld('electronAPI', {
  durationPicker: {
    confirm: (minutes: number) => ipcRenderer.send('duration-picker:confirm', minutes),
    cancel: () => ipcRenderer.send('duration-picker:cancel')
  }
})
