#!/bin/bash
# ZzzSweet watchdog daemon - macOS only
#
# 由 launchd 守护此脚本（KeepAlive=true）。两只狗（watchdog / watchdog2）复用本脚本，
# 靠环境变量区分角色，互相守护 + 共同守 ZzzSweet 主进程。
# 通过环境变量配置（plist 的 EnvironmentVariables 段传入）：
#   APP_BUNDLE       — ZzzSweet.app bundle 路径
#   APP_BIN          — ZzzSweet 主二进制路径（pgrep 检测用）
#   SETTINGS_FILE    — settings.json 路径（用于读 forcePreventQuit）
#   CHECK_INTERVAL   — 轮询间隔（秒，默认 3）
#   SELF_LABEL       — 自己的 launchd label
#   PEER_LABEL       — 互救对象的 launchd label
#   PEER_PLIST       — 互救对象的 plist 路径
#   GUI_UID          — 当前用户 uid（gui/<uid> domain 用）
#
# 设计要点：
# - 用 pgrep -f "$APP_BIN" 检测主进程；/usr/bin/open -a 拉起（不触发 single-instance 锁装死）
# - 用 grep 匹配 forcePreventQuit:true，不依赖 jq
# - 防卸载互救：对方被 launchctl bootout 但 plist 还在 → launchctl load 复活对方
# - trap SIGTERM/SIGINT 让 launchctl unload 不会卡住
#
# 诚实边界：一次性快脚本（同时干掉 App + 两只狗 + 删所有 plist）或 Recovery 模式仍可卸载，
# OS 层面无法真正阻止 kill-9 / 手动移除。本脚本只把成本抬高到"移除任一组件都会被秒级撤销"。

set -u

APP_BUNDLE="${APP_BUNDLE:-/Applications/ZzzSweet.app}"
APP_BIN="${APP_BIN:-$APP_BUNDLE/Contents/MacOS/ZzzSweet}"
SETTINGS_FILE="${SETTINGS_FILE:-$HOME/Library/Application Support/zzzsweet/zzzsweet-settings.json}"
CHECK_INTERVAL="${CHECK_INTERVAL:-3}"
PEER_LABEL="${PEER_LABEL:-}"
PEER_PLIST="${PEER_PLIST:-}"
GUI_UID="${GUI_UID:-$(id -u)}"

trap 'exit 0' SIGTERM SIGINT

while true; do
  if [ -f "$SETTINGS_FILE" ] && grep -q '"forcePreventQuit"[[:space:]]*:[[:space:]]*true' "$SETTINGS_FILE"; then
    # 1) 守 App：不在就拉起
    if ! pgrep -f "$APP_BIN" > /dev/null 2>&1; then
      /usr/bin/open -a "$APP_BUNDLE" 2>/dev/null || true
    fi
    # 2) 守 peer：对方 job 未加载但 plist 还在 → load 复活（对抗只 bootout 一只狗）
    if [ -n "$PEER_LABEL" ] && [ -n "$PEER_PLIST" ] && [ -f "$PEER_PLIST" ]; then
      if ! launchctl print "gui/${GUI_UID}/${PEER_LABEL}" > /dev/null 2>&1; then
        launchctl load "$PEER_PLIST" 2>/dev/null || true
      fi
    fi
  fi
  sleep "$CHECK_INTERVAL"
done
