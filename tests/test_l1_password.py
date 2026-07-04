"""
L1 契约层测试 - 密码模块
来源：ZzzSweet_完整测试用例手册_v1.0.md 章节 1.1, 1.2
"""
import pytest
import sys
sys.path.insert(0, str(__file__).rsplit('/', 2)[0])

from core.password import PasswordManager


class TestPasswordFormat:
    """1.1 密码生成 - L1 契约层"""

    def test_PWD_L1_01_format(self, password_manager):
        """PWD_L1_01: 密码格式正确 - 6位纯数字（000000-999999）"""
        password = password_manager.generate_password()

        # 文档定义：6位纯数字
        assert len(password) == 6, f"密码长度应为6，实际为{len(password)}"
        assert password.isdigit(), f"密码应为纯数字，实际为{password}"
        assert 0 <= int(password) <= 999999, f"密码范围应为000000-999999"

    def test_PWD_L1_02_length(self, password_manager):
        """PWD_L1_02: 密码长度正确 - 长度=6"""
        password = password_manager.generate_password()
        assert len(password) == 6, f"文档定义：密码长度=6，实际为{len(password)}"

    def test_PWD_L1_03_numeric(self, password_manager):
        """PWD_L1_03: 密码纯数字 - 只包含0-9，无字母/符号"""
        password = password_manager.generate_password()
        assert password.isdigit(), f"文档定义：只包含0-9，实际为{password}"
        # 额外验证：不含字母和符号
        assert not any(c.isalpha() for c in password), "不应包含字母"
        assert password.isalnum(), "不应包含符号"

    def test_PWD_L1_04_random(self, password_manager):
        """PWD_L1_04: 密码随机性 - 连续生成10次结果不完全相同"""
        # 注意：每次生成会缓存，需要为不同日期生成
        from datetime import date, timedelta

        passwords = []
        base_date = date(2026, 1, 1)
        for i in range(10):
            test_date = base_date + timedelta(days=i)
            pwd = password_manager.generate_password(for_date=test_date)
            passwords.append(pwd)

        # 文档定义：10次结果不完全相同
        unique_passwords = set(passwords)
        assert len(unique_passwords) > 1, "文档定义：10次生成结果不应完全相同"


class TestPasswordStorage:
    """1.2 密码存储 - L1 契约层"""

    def test_PWD_L1_05_encrypt(self, password_manager):
        """PWD_L1_05: 加密存储 - 密码以加密形式存储，非明文"""
        password = password_manager.generate_password()
        encrypted = password_manager.encrypt_for_storage(password)

        # 文档定义：加密形式存储，非明文
        assert encrypted != password, "存储形式不应为明文"
        assert len(encrypted) > len(password), "加密后长度应大于原密码"

    def test_PWD_L1_06_persist(self, password_manager):
        """PWD_L1_06: 持久化存储 - 重启App后密码仍然存在"""
        from datetime import date

        # 生成密码
        today = date.today()
        original_password = password_manager.generate_password(for_date=today)

        # 模拟重启：再次获取同一天的密码
        retrieved_password = password_manager.get_password(for_date=today)

        # 文档定义：密码仍然存在
        assert retrieved_password == original_password, "重启后密码应保持不变"

    def test_PWD_L1_07_date(self, password_manager):
        """PWD_L1_07: 日期关联 - 密码与日期绑定存储"""
        from datetime import date, timedelta

        today = date.today()
        tomorrow = today + timedelta(days=1)

        # 为不同日期生成密码
        pwd_today = password_manager.generate_password(for_date=today)
        pwd_tomorrow = password_manager.generate_password(for_date=tomorrow)

        # 文档定义：密码与日期绑定
        assert password_manager.get_password(for_date=today) == pwd_today
        assert password_manager.get_password(for_date=tomorrow) == pwd_tomorrow
        # 不同日期的密码可能相同也可能不同，但应独立存储
