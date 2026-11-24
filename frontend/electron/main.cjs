const { app, BrowserWindow, ipcMain, dialog } = require('electron')
const path = require('node:path')
const fs = require('node:fs')
const crypto = require('node:crypto')
const http = require('node:http')
const { spawn } = require('node:child_process')

const isDev = !app.isPackaged
const dataDir = path.join(process.env.LOCALAPPDATA || path.join(app.getPath('home'), 'AppData', 'Local'), 'DataHub')
const token = crypto.randomBytes(32).toString('hex')

let backendProc = null
let backendInfo = null
let mainWindow = null
let quitting = false
let crashedOnce = false

function logFile() {
  const dir = path.join(dataDir, 'logs')
  fs.mkdirSync(dir, { recursive: true })
  return path.join(dir, 'electron-backend.log')
}

function javaBinary() {
  if (isDev) {
    const jh = process.env.JAVA_HOME
    return jh ? path.join(jh, 'bin', 'java.exe') : 'java'
  }
  return path.join(process.resourcesPath, 'jre', 'bin', 'java.exe')
}

function backendJar() {
  if (isDev) {
    return path.join(__dirname, '..', '..', 'backend', 'build', 'libs', 'datahub-backend.jar')
  }
  return path.join(process.resourcesPath, 'backend', 'datahub-backend.jar')
}

function startBackend() {
  return new Promise((resolve, reject) => {
    const jar = backendJar()
    if (!fs.existsSync(jar)) {
      reject(new Error('未找到后端程序: ' + jar + '\n请先执行 gradle bootJar 构建后端。'))
      return
    }
    const logStream = fs.createWriteStream(logFile(), { flags: 'a' })
    const proc = spawn(javaBinary(), [
      '-jar', jar,
      '--datahub.data-dir=' + dataDir,
      '--server.port=0',
      '--server.address=127.0.0.1'
    ], {
      env: { ...process.env, DATAHUB_TOKEN: token },
      windowsHide: true
    })
    backendProc = proc
    let buf = ''
    let settled = false
    const timer = setTimeout(() => {
      if (!settled) {
        settled = true
        reject(new Error('后端启动超时（30 秒），请查看日志: ' + logFile()))
      }
    }, 30000)

    proc.stdout.on('data', (d) => {
      const text = d.toString()
      logStream.write(text)
      buf += text
      const m = buf.match(/DATAHUB_READY port=(\d+)/)
      if (m && !settled) {
        settled = true
        clearTimeout(timer)
        backendInfo = { apiBase: 'http://127.0.0.1:' + m[1], token }
        resolve(backendInfo)
      }
    })
    proc.stderr.on('data', (d) => logStream.write(d))
    proc.on('error', (err) => {
      if (!settled) {
        settled = true
        clearTimeout(timer)
        reject(new Error('无法启动 Java 进程: ' + err.message))
      }
    })
    proc.on('exit', (code) => {
      logStream.end()
      backendProc = null
      if (!settled) {
        settled = true
        clearTimeout(timer)
        reject(new Error('后端进程提前退出（code=' + code + '），请查看日志: ' + logFile()))
        return
      }
      if (!quitting && mainWindow && !mainWindow.isDestroyed()) {
        if (!crashedOnce) {
          crashedOnce = true
          dialog.showErrorBox('后端异常退出', '后端服务意外退出，正在尝试重启…\n日志: ' + logFile())
          startBackend().then(() => {
            mainWindow.webContents.reload()
          }).catch((e) => {
            dialog.showErrorBox('重启失败', e.message)
            app.quit()
          })
        } else {
          dialog.showErrorBox('后端异常退出', '后端服务多次异常退出，请查看日志: ' + logFile())
          app.quit()
        }
      }
    })
  })
}

function shutdownBackend() {
  return new Promise((resolve) => {
    if (!backendInfo || !backendProc) {
      resolve()
      return
    }
    const done = () => resolve()
    const timeout = setTimeout(() => {
      if (backendProc) {
        try { backendProc.kill() } catch { /* ignore */ }
      }
      done()
    }, 5000)
    backendProc.on('exit', () => {
      clearTimeout(timeout)
      done()
    })
    try {
      const url = new URL(backendInfo.apiBase + '/api/system/shutdown')
      const req = http.request(url, {
        method: 'POST',
        headers: { 'X-Auth-Token': token }
      }, (res) => {
        res.resume()
      })
      req.on('error', () => {
        clearTimeout(timeout)
        if (backendProc) {
          try { backendProc.kill() } catch { /* ignore */ }
        }
        done()
      })
      req.end()
    } catch {
      clearTimeout(timeout)
      done()
    }
  })
}

function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1440,
    height: 900,
    minWidth: 1024,
    minHeight: 700,
    title: 'DataHub Desktop',
    icon: isDev ? path.join(__dirname, '..', 'build-tools', 'icon-256.png') : undefined,
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false
    }
  })
  mainWindow.setMenuBarVisibility(false)
  if (isDev) {
    mainWindow.loadURL('http://localhost:5173')
  } else {
    mainWindow.loadFile(path.join(__dirname, '..', 'dist', 'index.html'))
  }
  mainWindow.on('closed', () => {
    mainWindow = null
  })
}

const gotLock = app.requestSingleInstanceLock()
if (!gotLock) {
  app.quit()
} else {
  app.on('second-instance', () => {
    if (mainWindow) {
      if (mainWindow.isMinimized()) mainWindow.restore()
      mainWindow.focus()
    }
  })

  app.whenReady().then(async () => {
    ipcMain.handle('datahub:backend-info', () => backendInfo)
    try {
      await startBackend()
      createWindow()
    } catch (e) {
      dialog.showErrorBox('启动失败', e.message)
      app.quit()
    }
  })

  app.on('window-all-closed', async () => {
    quitting = true
    await shutdownBackend()
    app.quit()
  })

  app.on('before-quit', () => {
    quitting = true
  })
}