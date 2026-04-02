<script setup lang="ts">
import { ref, watch, onMounted, onUnmounted } from 'vue'

const activeTab = ref('sources')
const backendStatus = ref('Connecting...')
const theme = ref(localStorage.getItem('theme') || 'light')

watch(theme, (newTheme) => {
  document.body.className = `theme-${newTheme}`;
  localStorage.setItem('theme', newTheme);
}, { immediate: true })

const setTheme = (newTheme: string) => {
  theme.value = newTheme;
}

// Custom UI States
const toasts = ref<{id: number, msg: string, type: string}[]>([])
let toastIdCtr = 0
const showToast = (msg: string, type: 'success' | 'error' = 'success') => {
  const id = toastIdCtr++
  toasts.value.push({ id, msg, type })
  setTimeout(() => {
    toasts.value = toasts.value.filter(t => t.id !== id)
  }, 3000)
}

const isTaskActive = (status?: string) => {
  if (!status) return false;
  const s = status.toUpperCase();
  return s.includes('START') || s.includes('MIGRATING') || s.includes('RUNNING') || s.includes('PAUSE') || s.includes('STOPPING');
};

const confirmDialog = ref<any>({ show: false, title: '', msg: '', resolve: null })
const showConfirm = (title: string, msg: string): Promise<boolean> => {
  return new Promise(resolve => {
    confirmDialog.value = { show: true, title, msg, resolve }
  })
}
const resolveConfirm = (val: boolean) => {
  if (confirmDialog.value.resolve) confirmDialog.value.resolve(val)
  confirmDialog.value.show = false
}

// Models
const dataSources = ref<any[]>([])
const syncTasks = ref<any[]>([])

// Forms
const newDs = ref({ name: '', dbType: 'MySQL', jdbcUrl: '', username: '', password: '' })
const editingDsId = ref<number | null>(null)
const showDsForm = ref(false)
const showTaskForm = ref(false)
const newTask = ref<any>({ id: null, taskName: '', sourceDsId: '', targetDsId: '', fetchSize: 1000, sourceTable: 'FULL_DB', targetTable: 'FULL_DB', syncMode: 'FULL', pkColumn: 'N/A' })

const cancelTaskEdit = () => {
  showTaskForm.value = false;
  newTask.value = { id: null, taskName: '', sourceDsId: '', targetDsId: '', fetchSize: 1000, sourceTable: 'FULL_DB', targetTable: 'FULL_DB', syncMode: 'FULL', pkColumn: 'N/A' }
}

const openNewTaskForm = () => {
  cancelTaskEdit();
  showTaskForm.value = true;
}

// JDBC Smart Input State
const newDsMeta = ref({
  host: '127.0.0.1',
  port: '',
  dbName: ''
})

let isSyncing = false;

watch([() => newDs.value.dbType, () => newDsMeta.value.host, () => newDsMeta.value.port, () => newDsMeta.value.dbName], () => {
  if (isSyncing) return;
  isSyncing = true;
  
  let typeStr = newDs.value.dbType.toLowerCase()
  if (typeStr === 'oracle') typeStr = 'oracle:thin'
  
  let port = newDsMeta.value.port;
  if (!port) {
    if (newDs.value.dbType === 'MySQL') port = '3306';
    else if (newDs.value.dbType === 'Oracle') port = '1521';
    else if (newDs.value.dbType === 'PostgreSQL') port = '5432';
  }

  if (newDs.value.dbType && newDs.value.dbType.toLowerCase() === 'oracle') {
    // Standard service name format
    newDs.value.jdbcUrl = `jdbc:oracle:thin:@//${newDsMeta.value.host || '127.0.0.1'}:${port}/${newDsMeta.value.dbName}`;
  } else {
    newDs.value.jdbcUrl = `jdbc:${typeStr}://${newDsMeta.value.host || '127.0.0.1'}:${port}/${newDsMeta.value.dbName}`;
  }
  isSyncing = false;
}, { deep: true, immediate: true })

const parseUrlToMeta = (newVal: string) => {
  try {
    let url = newVal.replace('jdbc:oracle:thin:@//', 'jdbc:oracle://')
                   .replace('jdbc:oracle:thin:@', 'jdbc:oracle://');
    
    const parts = url.split('://');
    if (parts.length === 2) {
      const typePart = parts[0].replace('jdbc:', '').toLowerCase();
      if (typePart.includes('mysql')) newDs.value.dbType = 'MySQL';
      else if (typePart.includes('postgresql')) newDs.value.dbType = 'PostgreSQL';
      else if (typePart.includes('oracle')) newDs.value.dbType = 'Oracle';
      
      const hostPortDb = parts[1].split(/[/?:]/);
      if (hostPortDb.length > 0) newDsMeta.value.host = hostPortDb[0];
      if (hostPortDb.length > 1) newDsMeta.value.port = hostPortDb[1];
      if (hostPortDb.length > 2) newDsMeta.value.dbName = hostPortDb[2];
    }
  } catch(e) {}
}

watch(() => newDs.value.jdbcUrl, (newVal) => {
  if (isSyncing) return;
  isSyncing = true;
  parseUrlToMeta(newVal);
  isSyncing = false;
})
// Polling store
const progressData = ref<Record<number, any>>({})
let pollInterval: any = null

const fetchBackendData = async () => {
  try {
    const dsRes = await fetch('http://localhost:8080/api/datasource')
    dataSources.value = await dsRes.json()
    
    const taskRes = await fetch('http://localhost:8080/api/task')
    syncTasks.value = await taskRes.json()
    backendStatus.value = 'Connected'
  } catch (error) {
    backendStatus.value = 'Disconnected'
  }
}

const createDataSource = async () => {
  await fetch('http://localhost:8080/api/datasource', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(newDs.value)
  })
  showToast('Data Source Added!', 'success')
  cancelEdit()
  fetchBackendData()
}

const updateDataSource = async () => {
  await fetch(`http://localhost:8080/api/datasource/${editingDsId.value}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(newDs.value)
  })
  showToast('Data Source Updated!', 'success')
  cancelEdit()
  fetchBackendData()
}

const cancelEdit = () => {
  editingDsId.value = null
  showDsForm.value = false
  newDs.value = { name: '', dbType: 'MySQL', jdbcUrl: '', username: '', password: '' }
  newDsMeta.value = { host: '', port: '', dbName: '' }
}

const openNewDsForm = () => {
  cancelEdit()
  showDsForm.value = true
}

const editDs = (ds: any) => {
  isSyncing = true;
  editingDsId.value = ds.id
  newDs.value = { ...ds }
  parseUrlToMeta(ds.jdbcUrl)
  showDsForm.value = true
  setTimeout(() => { isSyncing = false }, 50)
}

const deleteDs = async (id: number) => {
  const ok = await showConfirm('Delete Data Source', 'Are you sure you want to delete this Data Source? Default tasks using it will fail.')
  if (!ok) return;
  await fetch(`http://localhost:8080/api/datasource/${id}`, { method: 'DELETE' })
  if (editingDsId.value === id) cancelEdit()
  fetchBackendData()
}

const testConnection = async () => {
  if (!newDs.value.jdbcUrl || !newDs.value.username) {
    showToast('Please enter JDBC URL and Username first.', 'error');
    return;
  }
  const oldStatus = backendStatus.value
  backendStatus.value = `Testing Connection...`
  try {
    const res = await fetch(`http://localhost:8080/api/datasource/test`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(newDs.value)
    });
    const msg = await res.text();
    if (res.ok) {
      showToast('✅ ' + msg, 'success');
    } else {
      showToast('❌ Test Failed: ' + msg, 'error');
    }
  } catch (e) {
    showToast('❌ Test Failed: Could not reach backend engine.', 'error');
  } finally {
    backendStatus.value = oldStatus
  }
}

const isTaskRunning = (id: number) => {
  const status = progressData.value[id]?.status || '';
  return status.includes('RUNNING') || status.includes('MIGRATING') || status.includes('STARTING') || status.includes('PAUSED');
}

const getLogClass = (log: string) => {
  if (!log) return 'log-normal';
  const uLog = log.toUpperCase();
  if (uLog.includes('ERROR') || uLog.includes('FAILED') || uLog.includes('FAULT') || uLog.includes('EXCEPTION')) return 'log-error';
  if (uLog.includes('WARNING') || uLog.includes('DDL')) return 'log-warn';
  if (uLog.includes('SUCCESS') || uLog.includes('TRANSPORTED')) return 'log-success';
  return 'log-normal';
}

const editTask = (task: any) => {
  if (isTaskRunning(task.id)) {
    showToast('Cannot edit a running task. Please stop it first.', 'error');
    return;
  }
  newTask.value = { ...task };
  showTaskForm.value = true;
}

const deleteTask = async (id: number) => {
  if (isTaskRunning(id)) {
    showToast('Cannot delete a running task. Please stop it first.', 'error');
    return;
  }
  const ok = await showConfirm('Delete Sync Task', 'Are you sure you want to delete this Task?');
  if (!ok) return;
  await fetch(`http://localhost:8080/api/task/${id}`, { method: 'DELETE' });
  if (newTask.value.id === id) cancelTaskEdit();
  fetchBackendData();
}

const createSyncTask = async () => {
  if (!newTask.value.sourceDsId || !newTask.value.targetDsId) {
    showToast('Please select both Source and Target Data Sources.', 'error');
    return;
  }
  
  if (newTask.value.sourceDsId === newTask.value.targetDsId) {
    showToast('Error: Target Database cannot be exactly the same as the Source Database.', 'error');
    return;
  }

  try {
    if (newTask.value.id) {
      const res = await fetch(`http://localhost:8080/api/task/${newTask.value.id}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(newTask.value)
      })
      if (!res.ok) throw new Error("Backend save failed");
      showToast('Task Updated!', 'success')
    } else {
      const res = await fetch('http://localhost:8080/api/task', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(newTask.value)
      })
      if (!res.ok) throw new Error("Backend insert failed");
      showToast('Task Created!', 'success')
    }
    cancelTaskEdit()
    fetchBackendData()
  } catch (err) {
    showToast('Failed to save Task API. Database constraint or backend down.', 'error')
  }
}

const startTask = async (id: number) => {
  try {
    const res = await fetch(`http://localhost:8080/api/task/${id}/start`, { method: 'POST' })
    if (!res.ok) {
        showToast('API Error: Could not trigger task.', 'error')
    }
  } catch(e) {
    showToast('Network Error: Could not reach backend.', 'error')
  }
}

const stopTask = async (id: number) => {
  await fetch(`http://localhost:8080/api/task/${id}/stop`, { method: 'POST' })
}

const conflictModal = ref<{ show: boolean, taskId: number, msg: string }>({ show: false, taskId: 0, msg: '' })

const resolveSyncConflict = async (resume: boolean) => {
  const tId = conflictModal.value.taskId;
  conflictModal.value.show = false;
  if (resume) {
    await fetch(`http://localhost:8080/api/task/${tId}/resume`, { method: 'POST' })
  } else {
    stopTask(tId);
  }
}

const getDsName = (id: number) => dataSources.value.find((d: any) => d.id === id)?.name || 'Unknown'

const pollProgress = async () => {
  if (backendStatus.value !== 'Connected') {
    await fetchBackendData()
  }
  if (activeTab.value !== 'tasks') return;
  for (const task of syncTasks.value) {
    try {
      const res = await fetch(`http://localhost:8080/api/task/${task.id}/progress`)
      const data = await res.json()
      progressData.value[task.id] = data
      
      const statusStr = data.status || '';
      if (statusStr.startsWith('PAUSED_CONFLICT')) {
         if (!conflictModal.value.show) {
            const parts = statusStr.split('|');
            const err = parts.length > 1 ? parts[1] : statusStr;
            conflictModal.value = { show: true, taskId: task.id, msg: err };
         }
      } else if (conflictModal.value.taskId === task.id && conflictModal.value.show) {
         conflictModal.value.show = false;
      }
    } catch(e) {}
  }
}

watch(activeTab, (newTab) => {
  if (newTab !== 'sources') cancelEdit()
  if (newTab !== 'tasks') cancelTaskEdit()
})

onMounted(() => {
  fetchBackendData()
  pollInterval = setInterval(pollProgress, 1000)
  if ((window as any).ipcRenderer) {
    (window as any).ipcRenderer.receive('set-theme', (themeName: string) => {
      showToast('🔧 IPC Received: ' + themeName, 'success')
      setTheme(themeName)
    })
  } else {
    showToast('⚠️ ipcRenderer not found! Desktop features disabled.', 'error')
  }
})
onUnmounted(() => clearInterval(pollInterval))
</script>

<template>
  <div class="app-container">
    <!-- Toasts -->
    <div class="toast-container">
      <div v-for="t in toasts" :key="t.id" class="toast" :class="t.type">
        {{ t.msg }}
      </div>
    </div>
    
    <!-- Confirm Modal -->
    <div v-if="confirmDialog.show" class="modal-overlay">
      <div class="modal glass">
        <h3>{{ confirmDialog.title }}</h3>
        <p>{{ confirmDialog.msg }}</p>
        <div class="actions" style="justify-content: flex-end; margin-top: 2rem;">
          <button class="btn" style="background: rgba(255,255,255,0.1); width: auto;" @click="resolveConfirm(false)">Cancel</button>
          <button class="btn btn-danger" style="width: auto;" @click="resolveConfirm(true)">Confirm Delete</button>
        </div>
      </div>
    </div>

    <!-- Conflict Overlay -->
    <div v-if="conflictModal.show" class="modal-overlay" style="z-index: 99999;">
      <div class="modal glass" style="border: 1px solid var(--danger);">
        <h3 style="color: var(--danger);">⚠️ Database Conflict Detected</h3>
        <p style="margin-bottom: 1rem;">A batch failed during fallback pure INSERT. Depending on the error, skipping might cause data loss or duplication.</p>
        <div style="background: rgba(239, 68, 68, 0.1); padding: 10px; border-radius: 6px; font-family: monospace; font-size: 0.85rem; word-break: break-all; margin-bottom: 1.5rem;">
          {{ conflictModal.msg }}
        </div>
        <p>Do you want to ignore this batch and continue syncing other rows/tables, or entirely CANCEL the operation?</p>
        <div class="actions" style="justify-content: flex-end; margin-top: 1.5rem;">
          <button class="btn" style="background: rgba(255,255,255,0.1); width: auto;" @click="resolveSyncConflict(false)">CANCEL Whole Operation</button>
          <button class="btn btn-danger" style="width: auto; background: var(--success); border-color: var(--success);" @click="resolveSyncConflict(true)">IGNORE Error & Continue</button>
        </div>
      </div>
    </div>

    <!-- DATA SOURCE MODAL -->
    <div v-if="showDsForm" class="modal-overlay">
      <div class="modal glass" style="max-width: 550px;">
        <h3>{{ editingDsId ? 'Edit Data Source' : 'Add New Data Source' }}</h3>
        <div class="form-group">
          <label>Connection Name</label>
          <input v-model="newDs.name" placeholder="e.g. Prod MySQL" />
        </div>
        <div class="form-group">
          <label>Database Type</label>
          <select v-model="newDs.dbType">
            <option value="MySQL">MySQL</option>
            <option value="Oracle">Oracle</option>
          </select>
        </div>
        <div class="form-group" style="flex-direction: row; gap: 1rem;">
          <div style="flex: 2; display: flex; flex-direction: column; gap: 0.4rem;"><label>Host / IP</label><input v-model="newDsMeta.host" placeholder="127.0.0.1" /></div>
          <div style="flex: 1; display: flex; flex-direction: column; gap: 0.4rem;"><label>Port</label><input v-model="newDsMeta.port" placeholder="Auto" /></div>
          <div style="flex: 2; display: flex; flex-direction: column; gap: 0.4rem;"><label>{{ newDs.dbType === 'Oracle' ? 'Service Name (SID)' : 'Database Name' }}</label><input v-model="newDsMeta.dbName" placeholder="e.g. mydb" /></div>
        </div>
        <div class="form-group">
          <label>JDBC URL (Auto-generated)</label>
          <input v-model="newDs.jdbcUrl" placeholder="jdbc:mysql://..." />
        </div>
        <div class="form-group" style="flex-direction: row; gap: 1rem;">
          <div style="flex: 1; display: flex; flex-direction: column; gap: 0.4rem;"><label>Username</label><input v-model="newDs.username" /></div>
          <div style="flex: 1; display: flex; flex-direction: column; gap: 0.4rem;"><label>Password</label><input type="password" v-model="newDs.password" /></div>
        </div>
        <div class="actions" style="justify-content: flex-end; margin-top: 2rem;">
          <button class="btn" style="background: rgba(255,255,255,0.1);" @click="testConnection">Test Connection</button>
          <button class="btn btn-danger" @click="cancelEdit">Cancel</button>
          <button class="btn btn-primary" @click="editingDsId ? updateDataSource() : createDataSource()">Save Source</button>
        </div>
      </div>
    </div>

    <!-- TASK MODAL -->
    <div v-if="showTaskForm" class="modal-overlay">
      <div class="modal glass" style="max-width: 450px;">
        <h3>{{ newTask.id ? 'Edit Sync Task' : 'Add New Sync Task' }}</h3>
        <div class="form-group"><label>Task Name</label><input v-model="newTask.taskName" placeholder="e.g. Nightly User Sync" /></div>
        <div class="form-group">
          <label>Source Database</label>
          <select v-model="newTask.sourceDsId">
            <option v-for="ds in dataSources" :key="ds.id" :value="ds.id">{{ ds.name }}</option>
          </select>
        </div>
        <div class="form-group">
          <label>Target Database</label>
          <select v-model="newTask.targetDsId">
            <option v-for="ds in dataSources" :key="ds.id" :value="ds.id">{{ ds.name }}</option>
          </select>
        </div>
        <div class="actions" style="justify-content: flex-end; margin-top: 2rem;">
          <button class="btn btn-danger" @click="cancelTaskEdit" style="background: rgba(255,255,255,0.1); color: var(--text-main);">Cancel</button>
          <button class="btn btn-primary" @click="createSyncTask">Save Task</button>
        </div>
      </div>
    </div>

    <nav class="sidebar">
      <div class="logo">
        <div class="logo-icon"></div>
        <h2>DataBridge</h2>
        <span class="version">v1.0.0</span>
      </div>
      
      <div class="nav-label">MAIN MENU</div>
      <div class="nav">
        <div class="nav-item" :class="{active: activeTab === 'sources'}" @click="activeTab='sources'">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="nav-icon"><ellipse cx="12" cy="5" rx="9" ry="3"></ellipse><path d="M21 12c0 1.66-4 3-9 3s-9-1.34-9-3"></path><path d="M3 5v14c0 1.66 4 3 9 3s9-1.34 9-3V5"></path></svg>
          Data Sources
        </div>
        <div class="nav-item" :class="{active: activeTab === 'tasks'}" @click="activeTab='tasks'">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="nav-icon"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12"></polyline></svg>
          Tasks Management
        </div>
      </div>
      
      <div style="margin-top: auto;">
        <div class="system-status-card" :class="{ connected: backendStatus === 'Connected' }">
          <div class="status-dot"></div>
          <div class="status-text">
            <strong>Engine Status</strong>
            <span>{{ backendStatus }}</span>
          </div>
        </div>
      </div>
    </nav>
    
    <main class="main-content">
      <!-- DATA SOURCES -->
      <div v-show="activeTab === 'sources'" class="tab-pane">
        <header style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 1.5rem;">
          <h1>Data Sources</h1>
          <button class="btn btn-primary" @click="openNewDsForm">+ Add Source</button>
        </header>
        
        <div class="ds-list">
          <div v-for="ds in dataSources" :key="ds.id" class="ds-item">
            <div class="ds-icon">{{ ds.dbType.charAt(0) }}</div>
            <div class="ds-info" style="flex:1;">
              <strong>{{ ds.name }}</strong>
              <small>{{ ds.jdbcUrl }}</small>
            </div>
            <button class="btn" @click="editDs(ds)">Edit</button>
            <button class="btn btn-danger" @click="deleteDs(ds.id)">Delete</button>
          </div>
        </div>
      </div>

      <!-- TASKS MANAGEMENT -->
      <div v-show="activeTab === 'tasks'" class="tab-pane">
        <header style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 1.5rem;">
          <h1 style="margin: 0;">Tasks Management</h1>
          <button class="btn btn-primary" @click="openNewTaskForm">+ Add Task</button>
        </header>

        <div class="dashboard-grid">
          <div class="task-card" v-for="task in syncTasks" :key="task.id">
            <div class="task-header" style="align-items: center;">
              <div style="display:flex; align-items:center; gap: 0.75rem;">
                <h3 style="margin: 0; font-size: 1.1rem; font-weight: 600; color: var(--text-main);">{{ task.taskName }}</h3>
                <span class="status-badge" :class="{running: isTaskRunning(task.id)}" style="font-size: 0.7rem;">{{ progressData[task.id]?.status || 'IDLE' }}</span>
              </div>
              <div class="actions" style="gap: 0.5rem;">
                <button class="btn" style="padding: 0.25rem 0.5rem; font-size: 0.75rem; background: var(--hover-bg);" @click="editTask(task)">Edit</button>
                <button class="btn btn-danger" style="padding: 0.25rem 0.5rem; font-size: 0.75rem;" @click="deleteTask(task.id)">Del</button>
              </div>
            </div>
            
            <div class="stats">
              <div class="stat-row"><span>Source</span><span class="val">{{ getDsName(task.sourceDsId) }}</span></div>
              <div class="stat-row"><span>Target</span><span class="val">{{ getDsName(task.targetDsId) }}</span></div>
              <div class="stat-row"><span>Rows Synced</span><span class="val count">{{ progressData[task.id]?.rows || 0 }}</span></div>
            </div>
            
            <div class="mini-console">
              <div class="mini-console-header">
                <span class="dot red"></span><span class="dot yellow"></span><span class="dot green"></span>
                <span class="title">Logs</span>
              </div>
              <div class="mini-console-logs">
                <div v-for="(log, idx) in progressData[task.id]?.logs" :key="idx" class="cli-line" :class="getLogClass(log)">
                  {{ log }}
                </div>
              </div>
            </div>

            <div class="actions" style="margin-top: 1.25rem;">
              <button v-if="isTaskActive(progressData[task.id]?.status)" class="btn btn-danger" @click="stopTask(task.id)" style="width: 100%;">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" width="16" height="16" style="margin-right:6px; vertical-align:-3px"><rect x="6" y="6" width="12" height="12"></rect></svg>
                Stop Sync
              </button>
              <button v-else class="btn btn-primary" @click="startTask(task.id)" style="width: 100%;">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" width="16" height="16" style="margin-right:6px; vertical-align:-3px"><polygon points="5 3 19 12 5 21 5 3"></polygon></svg>
                {{ progressData[task.id]?.status === 'COMPLETED' ? 'Restart Sync' : 'Start Sync' }}
              </button>
            </div>
          </div>
        </div>
      </div>
    </main>
  </div>
</template>

<style>
:root, .theme-dark {
  --bg: #0f172a;
  --panel: #1e293b;
  --border: #334155;
  --text-main: #f8fafc;
  --text-muted: #94a3b8;
  --console-bg: #020617;
  --console-hdr: #0f172a;
  --input-bg: #0f172a;
  --hover-bg: #334155;
  --dash: #334155;
  --primary: #2563eb;
  --danger: #ef4444;
  --success: #10b981;
}
.theme-light {
  --bg: #f8fafc;
  --panel: #ffffff;
  --border: #e2e8f0;
  --text-main: #0f172a;
  --text-muted: #64748b;
  --console-bg: #f1f5f9;
  --console-hdr: #ffffff;
  --input-bg: #ffffff;
  --hover-bg: #f1f5f9;
  --dash: #e2e8f0;
  --primary: #2563eb;
  --danger: #ef4444;
  --success: #10b981;
}

body {
  margin: 0; font-family: -apple-system, BlinkMacSystemFont, 'Inter', 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;
  background: var(--bg); color: var(--text-main);
  transition: background 0.3s, color 0.3s;
}

.app-container { display: flex; height: 100vh; overflow: hidden; }
.sidebar { width: 260px; background: var(--panel); border-right: 1px solid var(--border); padding: 1.5rem 1.25rem; transition: background 0.3s, border-color 0.3s; display: flex; flex-direction: column; }
.logo { display: flex; align-items: center; gap: 10px; margin-bottom: 2.5rem; }
.logo-icon { width: 28px; height: 28px; border-radius: 8px; background: linear-gradient(135deg, var(--primary), #8b5cf6); box-shadow: 0 4px 10px rgba(37, 99, 235, 0.3); }
.logo h2 { margin: 0; font-weight: 800; font-size: 1.35rem; letter-spacing: -0.5px; color: var(--text-main); }
.logo .version { font-size: 0.7rem; font-weight: 700; background: var(--hover-bg); color: var(--text-muted); padding: 2px 6px; border-radius: 4px; }

.nav-label { font-size: 0.7rem; font-weight: 700; color: var(--text-muted); margin-bottom: 0.75rem; padding-left: 0.5rem; letter-spacing: 0.8px; }
.nav { display: flex; flex-direction: column; gap: 0.4rem; }
.nav-item { padding: 0.8rem 0.85rem; border-radius: 8px; cursor: pointer; transition: all 0.2s ease; color: var(--text-muted); font-weight: 500; font-size: 0.95rem; display: flex; align-items: center; gap: 12px; }
.nav-icon { width: 18px; height: 18px; opacity: 0.7; transition: opacity 0.2s, color 0.2s; }
.nav-item:hover { background: var(--hover-bg); color: var(--text-main); transform: translateX(3px); }
.nav-item:hover .nav-icon { opacity: 1; color: var(--primary); }
.nav-item.active { background: rgba(37,99,235,0.1); color: var(--primary); font-weight: 600; border-right: 3px solid var(--primary); border-top-right-radius: 0; border-bottom-right-radius: 0; }
.nav-item.active .nav-icon { opacity: 1; color: var(--primary); }

.system-status-card { background: var(--input-bg); border: 1px solid var(--border); border-radius: 10px; padding: 0.85rem 1rem; display: flex; align-items: center; gap: 12px; transition: all 0.3s; }
.system-status-card .status-dot { width: 10px; height: 10px; border-radius: 50%; background: var(--danger); box-shadow: 0 0 0 3px rgba(239, 68, 68, 0.2); }
.system-status-card.connected .status-dot { background: var(--success); box-shadow: 0 0 0 3px rgba(16, 185, 129, 0.2); animation: pulse 2s infinite; }
.system-status-card .status-text { display: flex; flex-direction: column; gap: 2px; }
.system-status-card .status-text strong { font-size: 0.8rem; color: var(--text-main); }
.system-status-card .status-text span { font-size: 0.75rem; color: var(--text-muted); font-weight: 500; }
@keyframes pulse { 0% { box-shadow: 0 0 0 0 rgba(16, 185, 129, 0.4); } 70% { box-shadow: 0 0 0 6px rgba(16, 185, 129, 0); } 100% { box-shadow: 0 0 0 0 rgba(16, 185, 129, 0); } }

.main-content { flex: 1; padding: 2.5rem 3rem; overflow-y: auto; display: flex; flex-direction: column; }
h1 { font-size: 1.8rem; font-weight: 700; letter-spacing: -0.5px; margin-top: 0; margin-bottom: 2rem; color: var(--text-main); transition: color 0.3s; }

.dashboard-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(460px, 1fr)); gap: 1.5rem; }
.task-card { background: var(--panel); border: 1px solid var(--border); border-radius: 8px; padding: 1.5rem; display: flex; flex-direction: column; box-shadow: 0 1px 3px rgba(0,0,0,0.05); transition: background 0.3s, border-color 0.3s; }
.task-header { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 1.25rem; }
.task-header h3 { margin: 0; font-size: 1.1rem; font-weight: 600; color: var(--text-main); }
.status-badge { font-size: 0.75rem; padding: 0.2rem 0.6rem; border-radius: 4px; border: 1px solid var(--text-muted); font-weight: 600; text-transform: uppercase; letter-spacing: 0.5px; color: var(--text-muted); }
.status-badge.running { background: rgba(16, 185, 129, 0.1); color: var(--success); border-color: var(--success); }
.stats { display: flex; flex-direction: column; gap: 0.75rem; margin-bottom: 1.5rem; flex: 1; }
.stat-row { display: flex; justify-content: space-between; font-size: 0.85rem; color: var(--text-muted); border-bottom: 1px dashed var(--dash); padding-bottom: 0.25rem; }
.val { font-weight: 600; color: var(--text-main); }
.val.running { color: var(--success); }
.val.stopped { color: var(--danger); }
.val.count { color: var(--primary); font-size: 1.1rem; }

.mini-console {
  background: var(--console-bg); border: 1px solid var(--border); border-radius: 6px; overflow: hidden;
  display: flex; flex-direction: column; margin-bottom: 1.5rem; transition: background 0.3s, border-color 0.3s;
}
.mini-console-header {
  background: var(--console-hdr); padding: 0.4rem 0.75rem; display: flex; align-items: center;
  border-bottom: 1px solid var(--border); gap: 6px; transition: background 0.3s, border-color 0.3s;
}
.dot { width: 10px; height: 10px; border-radius: 50%; opacity: 0.8; }
.dot.red { background: var(--danger); }
.dot.yellow { background: #f59e0b; }
.dot.green { background: var(--success); }
.mini-console-header .title { margin-left: auto; color: var(--text-muted); font-size: 0.7rem; text-transform: uppercase; font-weight: 600; letter-spacing: 0.5px; }

.mini-console-logs {
  padding: 0.75rem; height: 200px; overflow-y: auto; overflow-x: auto;
  font-family: 'ui-monospace', 'SFMono-Regular', 'Menlo', 'Monaco', 'Consolas', monospace;
  font-size: 12.5px; line-height: 1.5;
}
.mini-console-logs::-webkit-scrollbar { width: 6px; height: 6px; }
.mini-console-logs::-webkit-scrollbar-thumb { background: var(--border); border-radius: 3px; }

.cli-line { margin-bottom: 4px; white-space: pre-wrap; word-break: break-word; }
.log-normal { color: var(--text-muted); }
.log-success { color: var(--success); font-weight: 600; }
.log-error { color: var(--danger); font-weight: 600; }
.log-warn { color: #f59e0b; }

.actions { display: flex; gap: 0.75rem; }
.ds-item { display: flex; align-items: center; gap: 1rem; padding: 1rem; background: var(--panel); border: 1px solid var(--border); border-radius: 8px; margin-bottom: 0.75rem; transition: background 0.3s, border-color 0.3s;}
.ds-icon { font-size: 1.25rem; background: var(--console-bg); color: var(--text-main); width: 44px; height: 44px; display: flex; align-items: center; justify-content: center; border-radius: 6px; }
.ds-info { display: flex; flex-direction: column; }
.ds-info strong { font-size: 1rem; font-weight: 600; color: var(--text-main); }
.ds-info small { color: var(--text-muted); font-size: 0.85rem; }

.btn { border: none; padding: 0.5rem 1.25rem; border-radius: 4px; font-weight: 500; font-size: 0.9rem; cursor: pointer; transition: background 0.15s, opacity 0.15s; outline: none; }
.btn-primary { background: var(--primary); color: white; }
.btn-primary:hover { opacity: 0.9; }
.btn-danger { background: var(--danger); color: white; }
.btn-danger:hover { opacity: 0.9; }

.form-container { padding: 1.5rem; background: var(--panel); border: 1px solid var(--border); border-radius: 8px; margin-bottom: 2rem; transition: background 0.3s, border-color 0.3s; }
.form-group { display: flex; flex-direction: column; gap: 0.4rem; margin-bottom: 1.25rem; }
.form-group label { font-size: 0.85rem; color: var(--text-muted); font-weight: 500; }
input, select { background: var(--input-bg); border: 1px solid var(--border); color: var(--text-main); padding: 0.6rem 0.75rem; border-radius: 4px; font-size: 0.95rem; outline: none; transition: border-color 0.15s, background 0.3s; width: 100%; box-sizing: border-box; }
input:focus, select:focus { border-color: var(--primary); }

.toast-container { position: fixed; bottom: 20px; right: 20px; display: flex; flex-direction: column; gap: 10px; z-index: 9999; }
.toast { background: var(--panel); border-left: 4px solid var(--primary); border-radius: 4px; padding: 1rem 1.25rem; box-shadow: 0 4px 12px rgba(0,0,0,0.15); color: var(--text-main); min-width: 200px; font-size: 0.9rem; font-weight: 500; animation: slideIn 0.2s ease forwards; transition: background 0.3s, color 0.3s; }
.toast.success { border-color: var(--success); }
.toast.error { border-color: var(--danger); }
@keyframes slideIn { from { transform: translateX(100%); opacity: 0; } to { transform: translateX(0); opacity: 1; } }

.modal-overlay { position: fixed; inset: 0; background: rgba(0, 0, 0, 0.5); backdrop-filter: blur(4px); z-index: 9998; display: flex; align-items: center; justify-content: center; animation: fadeIn 0.2s; }
.modal { background: var(--panel); border: 1px solid var(--border); padding: 2.5rem; max-width: 450px; width: 90%; animation: popIn 0.3s cubic-bezier(0.16, 1, 0.3, 1); border-radius: 12px; }
.modal h3 { margin-top: 0; font-size: 1.4rem; color: var(--text-main); margin-bottom: 1rem; }
.modal p { color: var(--text-muted); line-height: 1.5; margin: 0; }
@keyframes fadeIn { from { opacity: 0; } to { opacity: 1; } }
@keyframes popIn { from { transform: scale(0.95); opacity: 0; } to { transform: scale(1); opacity: 1; } }
</style>
