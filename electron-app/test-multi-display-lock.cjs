/**
 * 测试多显示器锁屏脚本
 *
 * 使用方法：
 *   cd electron-app
 *   npx electron test-multi-display-lock.cjs
 */

const { app, BrowserWindow, screen } = require('electron')
const path = require('path')

let lockWindows = []

function createLockWindows() {
  const displays = screen.getAllDisplays()

  console.log(`检测到 ${displays.length} 个显示器：`)
  displays.forEach((display, i) => {
    console.log(`  显示器 ${i + 1}: ${display.bounds.width}x${display.bounds.height} at (${display.bounds.x}, ${display.bounds.y})`)
  })

  displays.forEach((display, index) => {
    const { x, y, width, height } = display.bounds

    const lockWindow = new BrowserWindow({
      width,
      height,
      x,
      y,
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
      show: false,
      webPreferences: {
        nodeIntegration: false,
        contextIsolation: true
      }
    })

    lockWindow.setAlwaysOnTop(true, 'screen-saver')
    lockWindow.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true })

    lockWindow.loadURL(`data:text/html;charset=utf-8,${encodeURIComponent(getLockScreenHTML(index + 1, displays.length))}`)

    lockWindow.once('ready-to-show', () => {
      if (lockWindow && !lockWindow.isDestroyed()) {
        lockWindow.show()
        if (index === 0) {
          lockWindow.focus()
        }
      }
    })

    if (index === 0) {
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
    }

    lockWindows.push(lockWindow)
  })

  // 10 秒后自动解锁
  console.log('\n锁屏已启动，10 秒后自动解锁...')
  setTimeout(() => {
    console.log('自动解锁中...')
    lockWindows.forEach(win => {
      if (win && !win.isDestroyed()) {
        win.destroy()
      }
    })
    app.quit()
  }, 10000)
}

function getLockScreenHTML(displayNum, totalDisplays) {
  return `
<!DOCTYPE html>
<html>
<head>
  <meta charset="UTF-8">
  <style>
    * { margin: 0; padding: 0; box-sizing: border-box; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: linear-gradient(135deg, #1a1a2e 0%, #16213e 50%, #0f0f23 100%);
      min-height: 100vh;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      color: white;
      user-select: none;
    }
    .moon { font-size: 80px; margin-bottom: 30px; animation: float 3s ease-in-out infinite; }
    @keyframes float { 0%, 100% { transform: translateY(0); } 50% { transform: translateY(-10px); } }
    .title { font-size: 48px; font-weight: 300; margin-bottom: 15px; letter-spacing: 4px; }
    .subtitle { font-size: 18px; opacity: 0.7; margin-bottom: 30px; }
    .display-info { font-size: 24px; color: #fde047; margin-bottom: 20px; }
    .countdown { font-size: 60px; font-weight: 200; }
    .hint { font-size: 14px; opacity: 0.5; margin-top: 30px; }
  </style>
</head>
<body>
  <div class="moon">🌙</div>
  <div class="title">ZzzSweet</div>
  <div class="subtitle">多显示器锁屏测试</div>
  <div class="display-info">显示器 ${displayNum} / ${totalDisplays}</div>
  <div class="countdown" id="countdown">10</div>
  <div class="hint">自动解锁倒计时</div>
  <script>
    let seconds = 10;
    setInterval(() => {
      seconds--;
      if (seconds >= 0) document.getElementById('countdown').textContent = seconds;
    }, 1000);
  </script>
</body>
</html>
  `
}

app.whenReady().then(() => {
  console.log('========== 多显示器锁屏测试 ==========\n')
  createLockWindows()
})

app.on('window-all-closed', () => {
  app.quit()
})
