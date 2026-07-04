/**
 * 守护进程服务（macOS launchd LaunchAgent）
 *
 * 架构：
 *   launchd（系统级保安，杀不掉）
 *     ↓ KeepAlive=true 守护
 *   watchdog.sh（"狗"，普通脚本）×2（互救 + 守 App）
 *     ↓ 每 CHECK_INTERVAL 秒轮询 + open -a 拉起
 *   ZzzSweet 主进程（运行期还会周期 ensureHealthy() 反向补装两只狗）
 *
 * 设计动机：
 * 直接让 launchd 守护 ZzzSweet 主进程会失效——
 * - launchd 只跟踪自己启动的子进程
 * - launchctl load 后 launchd 会启动一次 program 验证存活
 * - ZzzSweet 的 single-instance lock 让第二实例 exit(0) 装死
 * - launchd 看到 LastExitStatus=0 → 按 KeepAlive.SuccessfulExit=false 判定为正常退出 → 不再守护
 * - 用户那只"自己启动的"ZzzSweet 不在 launchd 花名册上，被 kill 也感知不到
 *
 * 改成守护 shell 脚本则 launchd 看到的是脚本：
 * - 脚本正常应当一直跑，不会 exit
 * - 脚本被 kill → launchd 重启脚本（KeepAlive=true 真生效）
 * - 脚本通过轮询 + open -a 来守护主进程，open -a 不触发 single-instance 锁装死
 *
 * 防卸载加固（对抗 `launchctl bootout` + `pkill -9` + 删文件 的手动移除）：
 * - 双 agent 互救：watchdog / watchdog2 各自除守 App，还互查对方 job 是否加载，
 *   对方被 bootout 但 plist 还在就 launchctl load 回来。
 * - App 周期自愈：主进程每几秒 ensureHealthy()，任一 agent 未加载/plist 缺失就重建 + load。
 * - 于是"移除任一组件"都会被秒级撤销；要全灭须在一个极短窗口内同时干掉
 *   App + 两只狗 + 三个 plist。诚实边界：一次性快脚本 / Recovery 模式仍可卸载
 *   （见 docs/PLAN-force-prevent-quit.md:19，OS 层面无法真正阻止 kill-9/手动移除）。
 *
 * 仅在 darwin 平台生效，其他平台所有方法均为 noop。
 *
 * dev 与 prod 用各自独立的 plist label / 脚本文件，互不干扰：
 * - prod: com.zzzsweet.watchdog(+2) + watchdog.sh
 * - dev:  com.zzzsweet.watchdog.dev(+2) + watchdog-dev.sh
 *
 * TODO(auto-updater)：未来若启用 electron-builder 的 auto-update，
 * 在调用 app.relaunch()/app.quit() 前需要先 uninstall()，让 installer 平稳替换文件。
 */

import { app } from 'electron'
import path from 'path'
import os from 'os'
import fs from 'fs'
import { execFile } from 'child_process'
import { promisify } from 'util'

const execFileAsync = promisify(execFile)

interface AgentSpec {
  /** launchd Label，如 com.zzzsweet.watchdog */
  label: string
  /** 互救对象的 label */
  peerLabel: string
}

export class WatchdogService {
  private isMac: boolean
  private agents: AgentSpec[]
  private uid: number

  constructor() {
    this.isMac = process.platform === 'darwin'
    const base = app.isPackaged
      ? 'com.zzzsweet.watchdog'
      : 'com.zzzsweet.watchdog.dev'
    const base2 = `${base}2`
    // 两只狗互为对方的 peer
    this.agents = [
      { label: base, peerLabel: base2 },
      { label: base2, peerLabel: base },
    ]
    // gui/<uid> domain 用；非 mac 环境 getuid 不存在
    this.uid = typeof process.getuid === 'function' ? process.getuid() : 501
  }

  private getPlistPath(label: string): string {
    return path.join(os.homedir(), 'Library', 'LaunchAgents', `${label}.plist`)
  }

  /**
   * watchdog.sh 源文件路径。
   * - prod: app 包里的 Contents/Resources/watchdog.sh（由 electron-builder extraResources 打包）
   * - dev:  仓库 build/watchdog.sh
   */
  private getScriptSourcePath(): string {
    if (app.isPackaged) {
      return path.join(process.resourcesPath, 'watchdog.sh')
    }
    return path.join(process.cwd(), 'build', 'watchdog.sh')
  }

  /**
   * watchdog.sh 安装目标路径（两只狗复用同一个脚本文件，靠环境变量区分角色）。
   * 使用 userData 目录，dev/prod 各自隔离。
   */
  private getScriptInstallPath(): string {
    const suffix = app.isPackaged ? '' : '-dev'
    return path.join(app.getPath('userData'), `watchdog${suffix}.sh`)
  }

  /**
   * 是否已安装（任一 plist 文件存在即视为已安装 —— 兼容旧调用点的语义）
   */
  isInstalled(): boolean {
    if (!this.isMac) return false
    try {
      return this.agents.some((a) => fs.existsSync(this.getPlistPath(a.label)))
    } catch {
      return false
    }
  }

  /**
   * 某个 launchd job 当前是否真的已加载（plist 在不等于 job 在——bootout 后 plist 还在但 job 没了）。
   */
  private async isLoaded(label: string): Promise<boolean> {
    if (!this.isMac) return false
    try {
      await execFileAsync('launchctl', ['print', `gui/${this.uid}/${label}`])
      return true
    } catch {
      return false
    }
  }

  /**
   * 把脚本复制到稳定位置（每次覆盖，支持脚本升级）。
   */
  private ensureScript(): string {
    const scriptSrc = this.getScriptSourcePath()
    const scriptDst = this.getScriptInstallPath()
    if (!fs.existsSync(scriptSrc)) {
      throw new Error(`[Watchdog] 找不到 watchdog.sh 源文件: ${scriptSrc}`)
    }
    const scriptDir = path.dirname(scriptDst)
    if (!fs.existsSync(scriptDir)) {
      fs.mkdirSync(scriptDir, { recursive: true })
    }
    fs.copyFileSync(scriptSrc, scriptDst)
    fs.chmodSync(scriptDst, 0o755)
    return scriptDst
  }

  /**
   * 安装/加载单个 agent（幂等）：写 plist → unload → load。
   */
  private async installAgent(agent: AgentSpec, scriptPath: string): Promise<void> {
    const plistPath = this.getPlistPath(agent.label)
    const plistDir = path.dirname(plistPath)
    if (!fs.existsSync(plistDir)) {
      fs.mkdirSync(plistDir, { recursive: true })
    }
    fs.writeFileSync(plistPath, this.buildPlist(agent, scriptPath), {
      encoding: 'utf-8',
      mode: 0o644,
    })
    try {
      await execFileAsync('launchctl', ['unload', plistPath])
    } catch {
      /* 未 load 时 unload 会报错，忽略 */
    }
    await execFileAsync('launchctl', ['load', plistPath])
  }

  /**
   * 安装：复制脚本 → 写两个 plist → launchctl load
   */
  async install(): Promise<void> {
    if (!this.isMac) {
      console.log('[Watchdog] 非 macOS 平台，跳过安装')
      return
    }
    const scriptDst = this.ensureScript()
    console.log(`[Watchdog] 脚本已复制: ${scriptDst}`)
    for (const agent of this.agents) {
      try {
        await this.installAgent(agent, scriptDst)
        console.log(`[Watchdog] ${agent.label} 已安装并加载`)
      } catch (err) {
        console.error(`[Watchdog] 安装 ${agent.label} 失败:`, err)
        throw err
      }
    }
  }

  /**
   * 自愈：运行期周期调用。任一 agent 未加载 / plist 缺失就重建 + load。
   * 用于对抗"运行中被 bootout 掉一只狗但没杀 App"的移除——由存活的 App 秒级补回。
   */
  async ensureHealthy(): Promise<void> {
    if (!this.isMac) return
    let scriptDst: string
    try {
      scriptDst = this.ensureScript()
    } catch (err) {
      console.error('[Watchdog] ensureHealthy 复制脚本失败:', err)
      return
    }
    for (const agent of this.agents) {
      const plistPath = this.getPlistPath(agent.label)
      const loaded = await this.isLoaded(agent.label)
      if (!loaded || !fs.existsSync(plistPath)) {
        try {
          await this.installAgent(agent, scriptDst)
          console.log(`[Watchdog] 自愈：${agent.label} 已重新加载`)
        } catch (err) {
          console.warn(`[Watchdog] 自愈 ${agent.label} 失败:`, err)
        }
      }
    }
  }

  /**
   * 卸载：两个 agent 全部 launchctl unload → 删 plist → 删脚本
   */
  async uninstall(): Promise<void> {
    if (!this.isMac) return

    for (const agent of this.agents) {
      const plistPath = this.getPlistPath(agent.label)
      if (fs.existsSync(plistPath)) {
        try {
          await execFileAsync('launchctl', ['unload', plistPath])
          console.log(`[Watchdog] ${agent.label} unload 成功`)
        } catch (err) {
          console.warn(`[Watchdog] ${agent.label} unload 警告（继续删文件）:`, err)
        }
        try {
          fs.unlinkSync(plistPath)
          console.log(`[Watchdog] ${agent.label} plist 已删除`)
        } catch (err) {
          console.error(`[Watchdog] 删除 ${agent.label} plist 失败:`, err)
        }
      }
    }

    const scriptDst = this.getScriptInstallPath()
    if (fs.existsSync(scriptDst)) {
      try {
        fs.unlinkSync(scriptDst)
        console.log('[Watchdog] 脚本已删除')
      } catch (err) {
        console.warn('[Watchdog] 删除脚本失败（不影响功能）:', err)
      }
    }
  }

  private buildPlist(agent: AgentSpec, scriptPath: string): string {
    const escape = (s: string) =>
      s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')

    // dev/prod 主进程路径不同，传给脚本作环境变量
    // app.getPath('exe'):
    //   prod = /Applications/ZzzSweet.app/Contents/MacOS/ZzzSweet
    //   dev  = .../node_modules/electron/dist/Electron.app/Contents/MacOS/Electron
    // 取 exe 路径往上三层 = .app bundle 路径
    const appBin = app.getPath('exe')
    const appBundle = app.isPackaged
      ? '/Applications/ZzzSweet.app'
      : path.dirname(path.dirname(path.dirname(appBin)))

    const settingsFile = path.join(app.getPath('userData'), 'zzzsweet-settings.json')
    const stdoutPath = path.join(app.getPath('userData'), `${agent.label}.stdout.log`)
    const stderrPath = path.join(app.getPath('userData'), `${agent.label}.stderr.log`)
    const peerPlist = this.getPlistPath(agent.peerLabel)

    return `<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key>
  <string>${agent.label}</string>
  <key>ProgramArguments</key>
  <array>
    <string>/bin/bash</string>
    <string>${escape(scriptPath)}</string>
  </array>
  <key>EnvironmentVariables</key>
  <dict>
    <key>APP_BUNDLE</key>
    <string>${escape(appBundle)}</string>
    <key>APP_BIN</key>
    <string>${escape(appBin)}</string>
    <key>SETTINGS_FILE</key>
    <string>${escape(settingsFile)}</string>
    <key>CHECK_INTERVAL</key>
    <string>3</string>
    <key>SELF_LABEL</key>
    <string>${agent.label}</string>
    <key>PEER_LABEL</key>
    <string>${agent.peerLabel}</string>
    <key>PEER_PLIST</key>
    <string>${escape(peerPlist)}</string>
    <key>GUI_UID</key>
    <string>${this.uid}</string>
  </dict>
  <key>RunAtLoad</key>
  <true/>
  <key>KeepAlive</key>
  <true/>
  <key>ThrottleInterval</key>
  <integer>10</integer>
  <key>ProcessType</key>
  <string>Background</string>
  <key>StandardOutPath</key>
  <string>${escape(stdoutPath)}</string>
  <key>StandardErrorPath</key>
  <string>${escape(stderrPath)}</string>
</dict>
</plist>
`
  }
}
