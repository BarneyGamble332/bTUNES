// Brücke zwischen Oberfläche und Linux-Teil (Dateien, Ordner, Downloads)
const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('desktop', {
  platform: process.platform,
  scan: () => ipcRenderer.invoke('scan'),
  art: (id, size) => ipcRenderer.invoke('art', id, size),
  getFolders: () => ipcRenderer.invoke('getFolders'),
  setFolders: f => ipcRenderer.invoke('setFolders', f),
  pickFolder: t => ipcRenderer.invoke('pickFolder', t),
  download: (k, u) => ipcRenderer.invoke('download', k, u),
  cancelDownload: k => ipcRenderer.invoke('cancelDownload', k),
  deleteDownload: k => ipcRenderer.invoke('deleteDownload', k),
  listDownloads: () => ipcRenderer.invoke('listDownloads'),
  openExternal: u => ipcRenderer.invoke('openExternal', u),
  icy: u => ipcRenderer.invoke('icy', u),
  saveFile: (n, t) => ipcRenderer.invoke('saveFile', n, t),
  asrPaths: () => ipcRenderer.invoke('asrPaths'),
  asrWasm: () => ipcRenderer.invoke('asrWasm'),
  onDl: cb => ipcRenderer.on('dl', (e, v) => cb(v)),
  updCheck: () => ipcRenderer.invoke('updCheck'),
  updInstall: u => ipcRenderer.invoke('updInstall', u),
  onUpd: cb => ipcRenderer.on('updProgress', (e, v) => cb(v)),
  onScan: cb => ipcRenderer.on('scanProgress', (e, v) => cb(v)),
});
