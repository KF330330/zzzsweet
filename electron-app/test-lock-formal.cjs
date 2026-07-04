/**
 * 测试正式锁屏页面（10秒后自动解锁）
 *
 * 使用方法：
 *   cd electron-app
 *   npx electron test-lock-formal.cjs
 */

const { app, BrowserWindow, screen } = require('electron')

let lockWindows = []

// 主屏幕：显示密码输入
function getMainLockScreenHTML() {
  return `
<!DOCTYPE html>
<html>
<head>
  <meta charset="UTF-8">
  <style>
    * { margin: 0; padding: 0; box-sizing: border-box; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: linear-gradient(to bottom, #0f172a, #1e1b4b, #312e81);
      min-height: 100vh;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      color: white;
      user-select: none;
      overflow: hidden;
    }

    /* 星星背景 */
    .stars-container {
      position: fixed;
      inset: 0;
      pointer-events: none;
      overflow: hidden;
    }
    .star {
      position: absolute;
      border-radius: 50%;
      background: white;
      animation: twinkle 2s ease-in-out infinite;
    }
    @keyframes twinkle {
      0%, 100% { opacity: 0.3; }
      50% { opacity: 1; }
    }

    /* 内容区域 */
    .content {
      position: relative;
      z-index: 10;
      display: flex;
      flex-direction: column;
      align-items: center;
    }

    /* 时间显示 */
    .time {
      font-size: 80px;
      font-weight: 100;
      letter-spacing: 4px;
    }
    .date {
      font-size: 18px;
      color: rgba(199, 210, 254, 0.8);
      margin-top: 8px;
    }

    /* 励志语 */
    .quote {
      color: rgba(199, 210, 254, 0.8);
      font-size: 20px;
      margin-top: 32px;
      font-style: italic;
    }

    /* 密码输入区域 */
    .password-section {
      margin-top: 64px;
    }
    .password-dots {
      display: flex;
      gap: 16px;
      justify-content: center;
    }
    .dot {
      width: 16px;
      height: 16px;
      border-radius: 50%;
      border: 2px solid rgba(255, 255, 255, 0.5);
      background: transparent;
    }
    .dot.filled {
      background: white;
      border-color: white;
    }

    /* 数字键盘 */
    .keypad {
      display: grid;
      grid-template-columns: repeat(3, 1fr);
      gap: 16px;
      margin-top: 32px;
    }
    .key {
      width: 72px;
      height: 72px;
      border-radius: 50%;
      border: 1px solid rgba(255, 255, 255, 0.3);
      background: rgba(255, 255, 255, 0.1);
      color: white;
      font-size: 28px;
      display: flex;
      align-items: center;
      justify-content: center;
      cursor: pointer;
      transition: background 0.2s;
    }
    .key:hover {
      background: rgba(255, 255, 255, 0.2);
    }
    .key.small-text {
      font-size: 14px;
    }

    /* 底部提示 */
    .bottom-hint {
      position: absolute;
      bottom: 32px;
      color: rgba(165, 180, 252, 0.5);
      font-size: 14px;
    }

    /* 倒计时 */
    .countdown {
      position: absolute;
      top: 32px;
      right: 32px;
      color: rgba(253, 224, 71, 0.8);
      font-size: 16px;
    }
  </style>
</head>
<body>
  <div class="stars-container" id="stars"></div>

  <div class="countdown">测试模式：<span id="countdown">10</span> 秒后解锁</div>

  <div class="content">
    <div class="time" id="time">00:00</div>
    <div class="date" id="date">2024年1月1日 周一</div>

    <p class="quote">早睡早起身体好</p>

    <div class="password-section">
      <div class="password-dots">
        <div class="dot"></div>
        <div class="dot"></div>
        <div class="dot"></div>
        <div class="dot"></div>
        <div class="dot"></div>
        <div class="dot"></div>
      </div>
    </div>

    <div class="keypad">
      <div class="key">1</div>
      <div class="key">2</div>
      <div class="key">3</div>
      <div class="key">4</div>
      <div class="key">5</div>
      <div class="key">6</div>
      <div class="key">7</div>
      <div class="key">8</div>
      <div class="key">9</div>
      <div class="key small-text">删除</div>
      <div class="key">0</div>
      <div class="key small-text">确认</div>
    </div>
  </div>

  <div class="bottom-hint">睡不着？写点日记吧</div>

  <script>
    // 生成星星
    const starsContainer = document.getElementById('stars');
    for (let i = 0; i < 150; i++) {
      const star = document.createElement('div');
      star.className = 'star';
      star.style.left = Math.random() * 100 + '%';
      star.style.top = Math.random() * 100 + '%';
      star.style.width = (Math.random() > 0.8 ? 3 : 2) + 'px';
      star.style.height = star.style.width;
      star.style.animationDelay = (Math.random() * 2) + 's';
      starsContainer.appendChild(star);
    }

    // 更新时间
    function updateTime() {
      const now = new Date();
      const hours = String(now.getHours()).padStart(2, '0');
      const minutes = String(now.getMinutes()).padStart(2, '0');
      document.getElementById('time').textContent = hours + ':' + minutes;

      const weekdays = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
      const dateStr = now.getFullYear() + '年' + (now.getMonth() + 1) + '月' + now.getDate() + '日 ' + weekdays[now.getDay()];
      document.getElementById('date').textContent = dateStr;
    }
    updateTime();
    setInterval(updateTime, 1000);

    // 倒计时
    let seconds = 10;
    setInterval(() => {
      seconds--;
      if (seconds >= 0) {
        document.getElementById('countdown').textContent = seconds;
      }
    }, 1000);
  </script>
</body>
</html>
  `;
}

// 外接屏幕：只显示时间和星空，不显示密码输入
function getSecondaryLockScreenHTML() {
  return `
<!DOCTYPE html>
<html>
<head>
  <meta charset="UTF-8">
  <style>
    * { margin: 0; padding: 0; box-sizing: border-box; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: linear-gradient(to bottom, #0f172a, #1e1b4b, #312e81);
      min-height: 100vh;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      color: white;
      user-select: none;
      overflow: hidden;
    }

    /* 星星背景 */
    .stars-container {
      position: fixed;
      inset: 0;
      pointer-events: none;
      overflow: hidden;
    }
    .star {
      position: absolute;
      border-radius: 50%;
      background: white;
      animation: twinkle 2s ease-in-out infinite;
    }
    @keyframes twinkle {
      0%, 100% { opacity: 0.3; }
      50% { opacity: 1; }
    }

    /* 内容区域 */
    .content {
      position: relative;
      z-index: 10;
      display: flex;
      flex-direction: column;
      align-items: center;
    }

    /* 时间显示 */
    .time {
      font-size: 120px;
      font-weight: 100;
      letter-spacing: 8px;
    }
    .date {
      font-size: 24px;
      color: rgba(199, 210, 254, 0.8);
      margin-top: 16px;
    }

    /* 励志语 */
    .quote {
      color: rgba(199, 210, 254, 0.6);
      font-size: 24px;
      margin-top: 48px;
      font-style: italic;
    }

    /* 提示 */
    .hint {
      color: rgba(165, 180, 252, 0.4);
      font-size: 16px;
      margin-top: 80px;
    }
  </style>
</head>
<body>
  <div class="stars-container" id="stars"></div>

  <div class="content">
    <div class="time" id="time">00:00</div>
    <div class="date" id="date">2024年1月1日 周一</div>
    <p class="quote">早睡早起身体好</p>
    <p class="hint">请在主屏幕输入密码解锁</p>
  </div>

  <script>
    // 生成星星
    const starsContainer = document.getElementById('stars');
    for (let i = 0; i < 150; i++) {
      const star = document.createElement('div');
      star.className = 'star';
      star.style.left = Math.random() * 100 + '%';
      star.style.top = Math.random() * 100 + '%';
      star.style.width = (Math.random() > 0.8 ? 3 : 2) + 'px';
      star.style.height = star.style.width;
      star.style.animationDelay = (Math.random() * 2) + 's';
      starsContainer.appendChild(star);
    }

    // 更新时间
    function updateTime() {
      const now = new Date();
      const hours = String(now.getHours()).padStart(2, '0');
      const minutes = String(now.getMinutes()).padStart(2, '0');
      document.getElementById('time').textContent = hours + ':' + minutes;

      const weekdays = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
      const dateStr = now.getFullYear() + '年' + (now.getMonth() + 1) + '月' + now.getDate() + '日 ' + weekdays[now.getDay()];
      document.getElementById('date').textContent = dateStr;
    }
    updateTime();
    setInterval(updateTime, 1000);
  </script>
</body>
</html>
  `;
}

function createLockWindows() {
  const displays = screen.getAllDisplays()

  console.log(`检测到 ${displays.length} 个显示器`)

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
      backgroundColor: '#0f172a',
      show: false,
      webPreferences: {
        nodeIntegration: false,
        contextIsolation: true
      }
    })

    lockWindow.setAlwaysOnTop(true, 'screen-saver')
    lockWindow.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true })

    // 主屏幕显示密码输入，外接屏只显示时间
    const isPrimary = display.id === screen.getPrimaryDisplay().id
    const html = isPrimary ? getMainLockScreenHTML() : getSecondaryLockScreenHTML()
    lockWindow.loadURL(`data:text/html;charset=utf-8,${encodeURIComponent(html)}`)

    lockWindow.once('ready-to-show', () => {
      if (lockWindow && !lockWindow.isDestroyed()) {
        lockWindow.show()
        if (index === 0) lockWindow.focus()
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

  console.log('锁屏已启动，10 秒后自动解锁...')
  setTimeout(() => {
    console.log('解锁中...')
    lockWindows.forEach(win => win && !win.isDestroyed() && win.destroy())
    app.quit()
  }, 10000)
}

app.whenReady().then(() => {
  console.log('========== 正式锁屏页面测试 ==========')
  createLockWindows()
})

app.on('window-all-closed', () => app.quit())
