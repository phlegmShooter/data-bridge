import { app, BrowserWindow, Menu } from 'electron'
import { join, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { spawn, ChildProcess } from 'node:child_process'
import * as fs from 'node:fs'

const __filename = fileURLToPath(import.meta.url)
const __dirname = dirname(__filename)

process.env.DIST_ELECTRON = join(__dirname, '../')
process.env.DIST = join(__dirname, '../dist')
process.env.PUBLIC = process.env.VITE_DEV_SERVER_URL
  ? join(__dirname, '../public')
  : process.env.DIST

let win: BrowserWindow | null

function createWindow() {
  win = new BrowserWindow({
    icon: join(process.env.PUBLIC || '', 'favicon.ico'),
    width: 1200,
    height: 800,
    titleBarStyle: 'default',
    webPreferences: {
      preload: join(__dirname, 'preload.js'),
      nodeIntegration: false,
      contextIsolation: true,
    },
  })

  // Test active push message to Renderer-process.
  win.webContents.on('did-finish-load', () => {
    win?.webContents.send('main-process-message', (new Date).toLocaleString())
  })

  if (process.env.VITE_DEV_SERVER_URL) {
    win.loadURL(process.env.VITE_DEV_SERVER_URL)
    // win.webContents.openDevTools()
  } else {
    win.loadFile(join(process.env.DIST || '', 'index.html'))
  }
  
  const template: any[] = [
    {
      label: 'File',
      submenu: [
        { role: 'quit', label: 'Exit DataBridge' }
      ]
    },
    {
      label: 'Edit',
      submenu: [
        { role: 'undo' }, { role: 'redo' }, { type: 'separator' },
        { role: 'cut' }, { role: 'copy' }, { role: 'paste' }, { role: 'selectAll' }
      ]
    },
    {
      label: 'Preferences',
      submenu: [
        {
          label: 'Appearance Theme',
          submenu: [
            { label: '☀️ Switch to Light Mode', click: () => BrowserWindow.getAllWindows().forEach(w => w.webContents.send('set-theme', 'light')) },
            { label: '🌙 Switch to Dark Mode', click: () => BrowserWindow.getAllWindows().forEach(w => w.webContents.send('set-theme', 'dark')) }
          ]
        }
      ]
    },
    {
      label: 'Developer',
      submenu: [
        { role: 'reload', label: 'Reload Renderer UI' },
        { role: 'forceReload', label: 'Hard Reload' },
        { role: 'toggleDevTools', label: 'Toggle DevTools' },
        { type: 'separator' },
        { role: 'togglefullscreen' }
      ]
    },
    {
      label: 'Help',
      submenu: [
        { label: 'Documentation', click: async () => { require('electron').shell.openExternal('https://github.com') } },
        { type: 'separator' },
        { label: 'About DataBridge', click: async () => {
             require('electron').dialog.showMessageBox({ type: 'info', title: 'About DataBridge', message: 'DataBridge v1.0.0\nA High-Performance Cross-Database Migration Engine.', buttons: ['OK'] })
          } 
        }
      ]
    }
  ]
  const menu = Menu.buildFromTemplate(template)
  Menu.setApplicationMenu(menu)
}

let backendProcess: ChildProcess | null = null;

function bootJavaSubprocess() {
  if (!app.isPackaged) {
    console.log("🛠️ Dev Mode: Starting without bundled backend JVM. Start Spring Boot manually via IDE.");
    return;
  }
  
  try {
    const jrePath = join(process.resourcesPath, 'jre', 'bin', 'java.exe');
    const jarDir = join(process.resourcesPath, 'backend');
    
    if (!fs.existsSync(jarDir) || !fs.existsSync(jrePath)) {
       console.error("❌ CRITICAL: Bundled JRE or Backend directory missing!");
       return;
    }

    const jarFiles = fs.readdirSync(jarDir).filter(f => f.endsWith('.jar'));
    if (jarFiles.length === 0) {
       console.error("❌ CRITICAL: No .jar file found in resources/backend");
       return;
    }
    const jarPath = join(jarDir, jarFiles[0]);

    console.log(`🚀 Booting internal Java Engine: ${jrePath} -jar ${jarPath}`);
    backendProcess = spawn(jrePath, ['-jar', jarPath]);

    backendProcess.stdout?.on('data', (data) => console.log(`[Java DB] ${data.toString().trim()}`));
    backendProcess.stderr?.on('data', (data) => console.error(`[Java ERR] ${data.toString().trim()}`));
  } catch (err) {
    console.error("Failed to spawn background java engine", err);
  }
}

app.on('before-quit', () => {
  if (backendProcess) {
    console.log("🛑 Terminating internal Java Engine...");
    backendProcess.kill('SIGTERM');
  }
})

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') {
    app.quit()
    win = null
  }
})

app.on('activate', () => {
  if (BrowserWindow.getAllWindows().length === 0) {
    createWindow()
  }
})

app.whenReady().then(() => {
  bootJavaSubprocess();
  createWindow();
})
