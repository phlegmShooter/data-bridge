const { ipcRenderer, contextBridge } = require('electron')

// Expose protected methods that allow the renderer process to use
// the ipcRenderer without exposing the entire object
contextBridge.exposeInMainWorld(
  'ipcRenderer', {
    send: (channel: string, data: any) => {
      // whitelist channels
      let validChannels = ['toMain']
      if (validChannels.includes(channel)) {
        ipcRenderer.send(channel, data)
      }
    },
    receive: (channel: string, func: Function) => {
      let validChannels = ['fromMain', 'main-process-message', 'set-theme']
      if (validChannels.includes(channel)) {
        // Deliberately strip event as it includes `sender` 
        ipcRenderer.on(channel, (event: any, ...args: any[]) => func(...args))
      }
    }
  }
)
