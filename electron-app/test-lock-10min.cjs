/**
 * 测试锁屏脚本 - 锁屏 10 分钟后自动解锁
 *
 * 使用方法：
 *   cd electron-app
 *   npx electron test-lock-10min.cjs
 */

const { app, BrowserWindow, screen } = require('electron')
const path = require('path')

let lockWindow = null
const LOCK_DURATION = 10 * 60 * 1000 // 10 分钟

function createLockWindow() {
  const primaryDisplay = screen.getPrimaryDisplay()
  const { width, height } = primaryDisplay.size

  lockWindow = new BrowserWindow({
    width,
    height,
    x: 0,
    y: 0,
    fullscreen: true,
    simpleFullscreen: true,
    alwaysOnTop: true,
    closable: false,
    minimizable: false,
    maximizable: false,
    skipTaskbar: true,
    resizable: false,
    frame: false,
    transparent: false,
    backgroundColor: '#000000',
    webPreferences: {
      nodeIntegration: false,
      contextIsolation: true
    }
  })

  // 设置最高窗口级别
  lockWindow.setAlwaysOnTop(true, 'screen-saver')
  lockWindow.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true })

  // 加载锁屏界面
  lockWindow.loadURL(`data:text/html;charset=utf-8,${encodeURIComponent(getLockScreenHTML())}`)

  // 防止失去焦点
  lockWindow.on('blur', () => {
    if (lockWindow && !lockWindow.isDestroyed()) {
      setTimeout(() => {
        if (lockWindow && !lockWindow.isDestroyed()) {
          lockWindow.focus()
          lockWindow.moveTop()
        }
      }, 100)
    }
  })

  // 10 分钟后自动解锁
  console.log(`锁屏开始，${LOCK_DURATION / 1000 / 60} 分钟后自动解锁...`)
  setTimeout(() => {
    console.log('自动解锁中...')
    if (lockWindow && !lockWindow.isDestroyed()) {
      lockWindow.destroy()
      lockWindow = null
    }
    app.quit()
  }, LOCK_DURATION)
}

function getLockScreenHTML() {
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
      background: linear-gradient(135deg, #1a1a2e 0%, #16213e 50%, #0f0f23 100%);
      min-height: 100vh;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      color: white;
      overflow: hidden;
      user-select: none;
    }
    .container {
      text-align: center;
      padding: 40px;
    }
    .moon {
      font-size: 80px;
      margin-bottom: 30px;
      animation: float 3s ease-in-out infinite;
    }
    @keyframes float {
      0%, 100% { transform: translateY(0); }
      50% { transform: translateY(-10px); }
    }
    .title {
      font-size: 48px;
      font-weight: 300;
      margin-bottom: 15px;
      letter-spacing: 4px;
    }
    .subtitle {
      font-size: 18px;
      opacity: 0.7;
      margin-bottom: 50px;
    }
    .countdown {
      font-size: 72px;
      font-weight: 200;
      margin-bottom: 20px;
      font-variant-numeric: tabular-nums;
    }
    .hint {
      font-size: 14px;
      opacity: 0.5;
    }
    .stars {
      position: fixed;
      top: 0;
      left: 0;
      width: 100%;
      height: 100%;
      pointer-events: none;
      overflow: hidden;
      z-index: -1;
    }
    .star {
      position: absolute;
      width: 2px;
      height: 2px;
      background: white;
      border-radius: 50%;
      animation: twinkle 2s infinite;
    }
    @keyframes twinkle {
      0%, 100% { opacity: 0.3; }
      50% { opacity: 1; }
    }
  </style>
</head>
<body>
  <div class="stars" id="stars"></div>
  <div class="container">
    <div class="moon">🌙</div>
    <div class="title">ZzzSweet</div>
    <div class="subtitle">测试锁屏中（后台程序验证）</div>
    <div class="countdown" id="countdown">10:00</div>
    <div class="hint">屏幕将在倒计时结束后自动解锁</div>
  </div>
  <script>
    // 生成星星背景
    const starsContainer = document.getElementById('stars');
    for (let i = 0; i < 100; i++) {
      const star = document.createElement('div');
      star.className = 'star';
      star.style.left = Math.random() * 100 + '%';
      star.style.top = Math.random() * 100 + '%';
      star.style.animationDelay = Math.random() * 2 + 's';
      starsContainer.appendChild(star);
    }

    // 倒计时 10 分钟
    let totalSeconds = 10 * 60;
    const countdownEl = document.getElementById('countdown');
    setInterval(() => {
      totalSeconds--;
      if (totalSeconds >= 0) {
        const min = Math.floor(totalSeconds / 60);
        const sec = totalSeconds % 60;
        countdownEl.textContent = min + ':' + sec.toString().padStart(2, '0');
      }
    }, 1000);
  </script>
</body>
</html>
  `
}

app.whenReady().then(() => {
  console.log('========== 测试锁屏 (10分钟) ==========')
  console.log('验证：后台程序（如 ping）是否继续运行')
  createLockWindow()
})

app.on('window-all-closed', () => {
  app.quit()
})
