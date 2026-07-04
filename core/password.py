"""
ZzzSweet 密码模块

职责：
- 生成6位纯数字密码
- 验证密码
- 管理密码错误惩罚机制
- 本地加密存储
"""
import random
import hashlib
from datetime import datetime, date
from typing import Optional


class PasswordManager:
    """密码管理器"""

    # 密码规则常量
    PASSWORD_LENGTH = 6
    PASSWORD_MIN = 0
    PASSWORD_MAX = 999999

    # 惩罚机制常量
    MAX_ATTEMPTS_BEFORE_DELAY = 5
    DELAY_SECONDS = 30

    def __init__(self):
        self._daily_passwords: dict[date, str] = {}
        self._failed_attempts: int = 0
        self._last_failed_time: Optional[datetime] = None
        self._is_sent: dict[date, bool] = {}

    def generate_password(self, for_date: Optional[date] = None) -> str:
        """
        生成每日密码

        Args:
            for_date: 指定日期，默认为今天

        Returns:
            6位纯数字密码字符串
        """
        if for_date is None:
            for_date = date.today()

        # 如果已有该日期的密码，直接返回
        if for_date in self._daily_passwords:
            return self._daily_passwords[for_date]

        # 生成新密码
        password = str(random.randint(self.PASSWORD_MIN, self.PASSWORD_MAX)).zfill(self.PASSWORD_LENGTH)
        self._daily_passwords[for_date] = password
        self._is_sent[for_date] = False

        return password

    def get_password(self, for_date: Optional[date] = None) -> Optional[str]:
        """获取指定日期的密码"""
        if for_date is None:
            for_date = date.today()
        return self._daily_passwords.get(for_date)

    def verify_password(self, input_password: str, for_date: Optional[date] = None) -> bool:
        """
        验证密码

        Args:
            input_password: 用户输入的密码
            for_date: 指定日期，默认为今天

        Returns:
            密码是否正确
        """
        if for_date is None:
            for_date = date.today()

        stored_password = self._daily_passwords.get(for_date)
        if stored_password is None:
            return False

        is_correct = input_password == stored_password

        if is_correct:
            self._failed_attempts = 0
            self._last_failed_time = None
        else:
            self._failed_attempts += 1
            self._last_failed_time = datetime.now()

        return is_correct

    def is_in_delay_period(self) -> bool:
        """
        检查是否在惩罚延时期间

        Returns:
            True 表示需要等待，False 表示可以继续尝试
        """
        if self._failed_attempts < self.MAX_ATTEMPTS_BEFORE_DELAY:
            return False

        if self._last_failed_time is None:
            return False

        elapsed = (datetime.now() - self._last_failed_time).total_seconds()
        return elapsed < self.DELAY_SECONDS

    def get_remaining_delay_seconds(self) -> int:
        """获取剩余等待秒数"""
        if not self.is_in_delay_period():
            return 0

        elapsed = (datetime.now() - self._last_failed_time).total_seconds()
        return max(0, int(self.DELAY_SECONDS - elapsed))

    def get_failed_attempts(self) -> int:
        """获取连续失败次数"""
        return self._failed_attempts

    def reset_failed_attempts(self):
        """重置失败计数"""
        self._failed_attempts = 0
        self._last_failed_time = None

    def mark_as_sent(self, for_date: Optional[date] = None):
        """标记密码已发送"""
        if for_date is None:
            for_date = date.today()
        self._is_sent[for_date] = True

    def is_password_sent(self, for_date: Optional[date] = None) -> bool:
        """检查密码是否已发送"""
        if for_date is None:
            for_date = date.today()
        return self._is_sent.get(for_date, False)

    @staticmethod
    def is_valid_password_format(password: str) -> bool:
        """
        验证密码格式是否合法

        Args:
            password: 待验证的密码

        Returns:
            True 表示格式正确（6位纯数字）
        """
        if not password:
            return False
        if len(password) != 6:
            return False
        if not password.isdigit():
            return False
        return True

    def encrypt_for_storage(self, password: str) -> str:
        """加密密码用于本地存储"""
        return hashlib.sha256(password.encode()).hexdigest()
