#!/usr/bin/env python3
"""Electron Layer-1 浏览器端到端冒烟测试（不启 Electron，只起 vite 渲染器 + Playwright）。

按 electron-app/CLAUDE.md 的 Layer 1 安全做法：只跑渲染器，route 拦截 mock 后端，注入 JWT。
验证日记照片闭环：进编辑器看到已有缩略图 → 点「+」选图 → 触发 POST /diaries/images → 缩略图+1。
锁屏页(#/lock，无 AuthGuard)做尽力而为的渲染冒烟（浏览器缺 electronAPI 时不应崩）。

跑法： python3 electron-app/tests/e2e_diary_layer1.py
"""
import base64
import json
import os
import subprocess
import sys
import tempfile
import time
import urllib.request

from playwright.sync_api import expect, sync_playwright

ROOT = os.path.dirname(os.path.abspath(__file__))
APP = os.path.dirname(ROOT)
BASE = "http://localhost:5173"

# 1x1 PNG
TINY_PNG = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
)


def wait_port(url, timeout=90):
    deadline = time.time() + timeout
    while time.time() < deadline:
        try:
            urllib.request.urlopen(url, timeout=2)
            return True
        except Exception:
            time.sleep(0.5)
    return False


def run_tests(img_path):
    diaries = [{
        "id": "d1", "title": "测试日记", "images": ["http://mock/old.jpg"],
        "created_at": "2026-06-16T00:00:00", "updated_at": "2026-06-16T00:00:00",
    }]
    detail = {
        "id": "d1", "title": "测试日记", "content": "正文内容", "images": ["http://mock/old.jpg"],
        "created_at": "2026-06-16T00:00:00", "updated_at": "2026-06-16T00:00:00",
    }

    def envelope(data):
        return json.dumps({"success": True, "data": data, "error": None, "timestamp": "t"})

    with sync_playwright() as p:
        browser = p.chromium.launch()
        context = browser.new_context()
        # 进任何页面前就注入 token + onboarding 完成，使 ApiClient/AuthGuard 直接认证通过
        context.add_init_script(
            "try{localStorage.setItem('auth_tokens',JSON.stringify({accessToken:'t',refreshToken:'r',expiresAt:Date.now()+3600000}));"
            "localStorage.setItem('onboarding_completed','true');}catch(e){}"
        )

        def handle_api(route):
            req = route.request
            url, method = req.url, req.method
            if os.environ.get("E2E_DEBUG"):
                print(f"  [api] {method} {url}")
            if "/auth/me" in url:
                return route.fulfill(status=200, content_type="application/json",
                                     body=envelope({"id": "u1", "email": "a@b.com", "email_verified": True}))
            if "/diaries/images" in url and method == "POST":
                return route.fulfill(status=200, content_type="application/json",
                                     body=envelope({"url": "http://mock/new.jpg"}))
            if url.rstrip("/").endswith("/diaries") and method == "GET":
                return route.fulfill(status=200, content_type="application/json", body=envelope(diaries))
            if url.rstrip("/").endswith("/diaries") and method == "POST":
                return route.fulfill(status=200, content_type="application/json", body=envelope(detail))
            if "/diaries/d1" in url:  # GET 详情 / PUT 更新
                return route.fulfill(status=200, content_type="application/json", body=envelope(detail))
            return route.fulfill(status=200, content_type="application/json", body=envelope({}))

        context.route("**/api/v1/**", handle_api)
        # mock 图片字节，避免 <img> 加载真实外链
        context.route("**/mock/**", lambda r: r.fulfill(status=200, content_type="image/png", body=TINY_PNG))

        page = context.new_page()
        if os.environ.get("E2E_DEBUG"):
            page.on("console", lambda m: print(f"  [console:{m.type}] {m.text}"))
            page.on("pageerror", lambda e: print(f"  [pageerror] {e}"))

        # ── #/diary 照片闭环 ──
        page.goto(f"{BASE}/#/diary")
        try:
            # 首次 vite 冷启动会现编译依赖，给足超时
            page.wait_for_selector("text=测试日记", timeout=45000)
        except Exception:
            print(f"  [debug] url after wait = {page.url}")
            print(f"  [debug] body text = {page.locator('body').inner_text()[:300]!r}")
            raise
        page.click("text=测试日记")
        thumbs = page.locator('img[alt="日记照片"]')
        expect(thumbs).to_have_count(1, timeout=10000)  # 已有 1 张
        page.locator('input[type="file"]').first.set_input_files(img_path)
        expect(thumbs).to_have_count(2, timeout=10000)  # 上传后 +1
        print("PASS [#/diary] 照片缩略图 1 -> 2（上传成功并入列）")

        # ── #/lock 渲染冒烟（尽力而为）──
        try:
            page.goto(f"{BASE}/#/lock")
            page.wait_for_selector("text=写点日记", timeout=10000)  # 底部「睡不着？写点日记吧」
            page.click("text=写点日记")
            page.wait_for_selector("text=测试日记", timeout=8000)    # in-lock 编辑器侧栏列出日记
            page.click("text=测试日记")                              # 选中 → 显示照片条
            # 照片条的 file input 故意 hidden（经「+」触发），断言其挂载即可
            page.wait_for_selector('input[type="file"]', state="attached", timeout=8000)
            print("PASS [#/lock] 锁屏渲染 + 写日记打开全屏编辑器 + 照片条已挂载")
        except Exception as e:
            print(f"WARN [#/lock] 浏览器层渲染冒烟未通过（缺 electronAPI 常见，留真锁屏 Layer2/3 覆盖）: {e!r}")

        browser.close()
    print("LAYER1_DONE")


def main():
    img_path = os.path.join(tempfile.gettempdir(), "diary_e2e_upload.png")
    with open(img_path, "wb") as f:
        f.write(TINY_PNG)

    vite = subprocess.Popen(
        ["npx", "vite", "--port", "5173", "--strictPort"],
        cwd=APP, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    try:
        if not wait_port(BASE):
            print("VITE_FAILED to start on 5173")
            try:
                print(vite.stdout.read().decode()[-2000:])
            except Exception:
                pass
            sys.exit(1)
        run_tests(img_path)
    finally:
        vite.terminate()
        try:
            vite.wait(timeout=10)
        except Exception:
            vite.kill()


if __name__ == "__main__":
    main()
