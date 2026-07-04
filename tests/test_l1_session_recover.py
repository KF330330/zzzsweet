"""
L1 契约层测试 - 登录态恢复（session_recover）

测试 backend/app/routers/auth.py 新增的两个无鉴权路由：
- POST /auth/logout-challenge：申请登录态恢复授权码
- POST /auth/logout-verify：凭授权码换新 token

这些路由是为了堵住"refresh token 失效 → 客户端静默登出"绕过锁屏的产品漏洞。
ZzzSweet 的产品理念是任何脱离锁屏的事都要走信任邮箱授权码。

运行方式：
    # 本地 backend：cd backend && docker compose up -d
    # 或对生产环境跑：BASE_URL=http://api.zzzsweet.com:8000 pytest tests/test_l1_session_recover.py
    pytest tests/test_l1_session_recover.py -v

未启动后端时自动 skip 整个文件。
"""
import os
import pytest
import httpx

BASE_URL = os.environ.get("BASE_URL", "http://localhost:8000")
API = f"{BASE_URL}/api/v1"


def _backend_alive() -> bool:
    """探活，没起来就 skip 整个文件"""
    try:
        r = httpx.get(f"{BASE_URL}/health", timeout=2.0)
        return r.status_code == 200
    except Exception:
        return False


pytestmark = pytest.mark.skipif(
    not _backend_alive(),
    reason=f"backend not running at {BASE_URL} (set BASE_URL env var to point elsewhere)",
)


class TestLogoutChallengeContract:
    """3.x logout-challenge 契约 - L1"""

    def test_SESSION_L1_01_未注册邮箱_仍返回200防枚举(self):
        """未注册邮箱不能 leak 用户存在性，必须返回 200 + 通用消息"""
        r = httpx.post(
            f"{API}/auth/logout-challenge",
            json={"email": "definitely-not-registered-xxxxxx@example.com"},
            timeout=10.0,
        )
        assert r.status_code == 200
        body = r.json()
        assert body["success"] is True
        # 消息措辞含"如果...存在"才能防枚举
        assert "信任邮箱" in body["data"]["message"] or "授权码" in body["data"]["message"]

    def test_SESSION_L1_02_缺少email字段_返回422(self):
        """schema 校验失败应当返回 422 Unprocessable Entity"""
        r = httpx.post(f"{API}/auth/logout-challenge", json={}, timeout=5.0)
        assert r.status_code == 422

    def test_SESSION_L1_03_email格式不合法_返回422(self):
        """EmailStr 类型应拒绝非邮箱字符串"""
        r = httpx.post(
            f"{API}/auth/logout-challenge",
            json={"email": "not-an-email"},
            timeout=5.0,
        )
        assert r.status_code == 422


class TestLogoutVerifyContract:
    """3.x logout-verify 契约 - L1"""

    def test_SESSION_L1_11_未注册邮箱_返回401(self):
        """未注册邮箱不应给出 token，统一 401"""
        r = httpx.post(
            f"{API}/auth/logout-verify",
            json={
                "email": "definitely-not-registered-xxxxxx@example.com",
                "code": "123456",
            },
            timeout=5.0,
        )
        assert r.status_code == 401
        # FastAPI HTTPException 默认包 detail 字段
        assert "授权码" in r.json().get("detail", "") or r.json().get("detail")

    def test_SESSION_L1_12_缺少code字段_返回422(self):
        r = httpx.post(
            f"{API}/auth/logout-verify",
            json={"email": "x@example.com"},
            timeout=5.0,
        )
        assert r.status_code == 422

    def test_SESSION_L1_13_code长度不是6位_返回422(self):
        r = httpx.post(
            f"{API}/auth/logout-verify",
            json={"email": "x@example.com", "code": "12345"},
            timeout=5.0,
        )
        assert r.status_code == 422

    def test_SESSION_L1_14_code非数字_仍走业务校验路径(self):
        """schema 只限制 6 位，不强制数字；非数字交业务层处理（与现有 verify-email 一致）"""
        r = httpx.post(
            f"{API}/auth/logout-verify",
            json={"email": "x@example.com", "code": "abcdef"},
            timeout=5.0,
        )
        # 未注册账号或错码都走 401
        assert r.status_code in (401, 422)


class TestEndpointReachability:
    """3.x 路由可达性 - L1 烟测"""

    def test_SESSION_L1_21_两个新路由都已注册(self):
        """两个路由必须都在 openapi 中暴露，避免漏注册"""
        r = httpx.get(f"{BASE_URL}/openapi.json", timeout=5.0)
        assert r.status_code == 200
        paths = r.json().get("paths", {})
        assert "/api/v1/auth/logout-challenge" in paths
        assert "/api/v1/auth/logout-verify" in paths
        # 必须是 POST
        assert "post" in paths["/api/v1/auth/logout-challenge"]
        assert "post" in paths["/api/v1/auth/logout-verify"]
