/**
 * 测试提醒窗口脚本
 *
 * 使用方法：
 *   cd electron-app
 *   npx electron test-reminder.cjs
 */

const { app, BrowserWindow } = require('electron')
const path = require('path')

let reminderWindow = null

function createReminderWindow() {
  reminderWindow = new BrowserWindow({
    width: 420,
    height: 360,
    resizable: false,
    minimizable: false,
    maximizable: false,
    alwaysOnTop: true,
    skipTaskbar: false,
    frame: false,
    transparent: true,
    webPreferences: {
      nodeIntegration: false,
      contextIsolation: true
    }
  })

  // 居中显示
  reminderWindow.center()

  // 加载提醒界面
  reminderWindow.loadURL(`data:text/html;charset=utf-8,${encodeURIComponent(getReminderHTML())}`)

  reminderWindow.on('closed', () => {
    reminderWindow = null
    app.quit()
  })

  console.log('提醒窗口已打开，点击"知道了"或等待 30 秒后自动关闭')
}

function getReminderHTML() {
  return `
<!DOCTYPE html>
<html>
<head>
  <meta charset="UTF-8">
  <style>
    * {
      margin: 0;
      padding: 0;
      box-sizing: border-box;
    }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: linear-gradient(135deg, #312e81 0%, #581c87 100%);
      min-height: 100vh;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      color: white;
      border-radius: 16px;
      padding: 24px;
      user-select: none;
    }
    .moon {
      font-size: 60px;
      margin-bottom: 16px;
      animation: bounce 1s ease infinite;
    }
    @keyframes bounce {
      0%, 100% { transform: translateY(0); }
      50% { transform: translateY(-8px); }
    }
    h1 {
      font-size: 24px;
      font-weight: bold;
      margin-bottom: 8px;
    }
    .countdown {
      color: #c4b5fd;
      font-size: 18px;
      margin-bottom: 24px;
    }
    .countdown span {
      color: #fde047;
      font-weight: bold;
      font-size: 30px;
      margin: 0 4px;
    }
    .tip {
      color: #a5b4fc;
      font-size: 14px;
      text-align: center;
      margin-bottom: 24px;
    }
    button {
      padding: 10px 32px;
      background: rgba(255, 255, 255, 0.2);
      border: 1px solid rgba(255, 255, 255, 0.2);
      border-radius: 9999px;
      color: white;
      font-size: 16px;
      font-weight: 500;
      cursor: pointer;
      transition: background 0.2s;
      backdrop-filter: blur(4px);
    }
    button:hover {
      background: rgba(255, 255, 255, 0.3);
    }
  </style>
</head>
<body>
  <div class="moon">🌙</div>
  <h1>睡眠时间快到了</h1>
  <p class="countdown">还有 <span id="minutes">15</span> 分钟锁屏</p>
  <p class="tip">请保存好工作内容，准备休息吧</p>
  <button onclick="window.close()">知道了</button>

  <script>
    // 30 秒后自动关闭
    setTimeout(() => window.close(), 30000)
  </script>
</body>
</html>
  `
}

app.whenReady().then(() => {
  console.log('========== 测试提醒窗口 ==========')
  createReminderWindow()
})

app.on('window-all-closed', () => {
  app.quit()
})
