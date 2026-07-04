"""
ZzzSweet 邮件服务模块

职责：
- 发送每日密码邮件
- 处理发送失败重试
- 管理发送状态
"""
from datetime import datetime, date
from typing import Optional, List
from dataclasses import dataclass
import smtplib
from email.mime.text import MIMEText


@dataclass
class EmailSendResult:
    """邮件发送结果"""
    success: bool
    error_message: Optional[str] = None
    retry_count: int = 0


class EmailService:
    """邮件服务"""

    MAX_RETRY_COUNT = 3
    RETRY_INTERVAL_SECONDS = 300  # 5分钟

    def __init__(
        self,
        smtp_server: str,
        smtp_port: int,
        smtp_user: str,
        smtp_password: str,
        trusted_email: str,
        mock_mode: bool = False
    ):
        self._smtp_server = smtp_server
        self._smtp_port = smtp_port
        self._smtp_user = smtp_user
        self._smtp_password = smtp_password
        self._trusted_email = trusted_email
        self._mock_mode = mock_mode

        # 发送记录
        self._sent_dates: set[date] = set()
        self._retry_counts: dict[date, int] = {}
        self._last_error: Optional[str] = None

        # 模拟模式下的发送记录
        self._mock_sent_emails: List[dict] = []

    @property
    def trusted_email(self) -> str:
        return self._trusted_email

    @property
    def smtp_server(self) -> str:
        return self._smtp_server

    @property
    def smtp_port(self) -> int:
        return self._smtp_port

    def configure(
        self,
        smtp_server: Optional[str] = None,
        smtp_port: Optional[int] = None,
        smtp_user: Optional[str] = None,
        smtp_password: Optional[str] = None,
        trusted_email: Optional[str] = None
    ):
        """更新配置"""
        if smtp_server is not None:
            self._smtp_server = smtp_server
        if smtp_port is not None:
            self._smtp_port = smtp_port
        if smtp_user is not None:
            self._smtp_user = smtp_user
        if smtp_password is not None:
            self._smtp_password = smtp_password
        if trusted_email is not None:
            self._trusted_email = trusted_email

    def send_password_email(
        self,
        password: str,
        for_date: Optional[date] = None,
        force: bool = False
    ) -> EmailSendResult:
        """
        发送密码邮件

        Args:
            password: 要发送的密码
            for_date: 密码对应的日期
            force: 是否强制发送（用于重试）

        Returns:
            发送结果
        """
        if for_date is None:
            for_date = date.today()

        # 防止重复发送（幂等）
        if not force and for_date in self._sent_dates:
            return EmailSendResult(success=True, error_message="已发送，忽略重复请求")

        # 检查重试次数
        retry_count = self._retry_counts.get(for_date, 0)
        if retry_count >= self.MAX_RETRY_COUNT:
            return EmailSendResult(
                success=False,
                error_message=f"已达到最大重试次数 ({self.MAX_RETRY_COUNT})",
                retry_count=retry_count
            )

        # 模拟模式
        if self._mock_mode:
            self._mock_sent_emails.append({
                'to': self._trusted_email,
                'password': password,
                'date': for_date,
                'sent_at': datetime.now()
            })
            self._sent_dates.add(for_date)
            return EmailSendResult(success=True)

        # 实际发送
        try:
            self._do_send(password, for_date)
            self._sent_dates.add(for_date)
            self._last_error = None
            return EmailSendResult(success=True)
        except Exception as e:
            self._retry_counts[for_date] = retry_count + 1
            self._last_error = str(e)
            return EmailSendResult(
                success=False,
                error_message=str(e),
                retry_count=retry_count + 1
            )

    def _do_send(self, password: str, for_date: date):
        """实际发送邮件"""
        subject = f"ZzzSweet 密码 - {for_date.strftime('%Y-%m-%d')}"
        body = f"""
您好！

您的 ZzzSweet 解锁密码是：{password}

此密码有效期：{for_date.strftime('%Y-%m-%d')} 00:00 - 23:59

请妥善保管，祝您有个好睡眠！

---
ZzzSweet 睡了么
        """.strip()

        msg = MIMEText(body, 'plain', 'utf-8')
        msg['Subject'] = subject
        msg['From'] = self._smtp_user
        msg['To'] = self._trusted_email

        with smtplib.SMTP(self._smtp_server, self._smtp_port) as server:
            server.starttls()
            server.login(self._smtp_user, self._smtp_password)
            server.send_message(msg)

    def test_connection(self) -> EmailSendResult:
        """测试 SMTP 连接"""
        if self._mock_mode:
            return EmailSendResult(success=True)

        try:
            with smtplib.SMTP(self._smtp_server, self._smtp_port) as server:
                server.starttls()
                server.login(self._smtp_user, self._smtp_password)
            return EmailSendResult(success=True)
        except Exception as e:
            return EmailSendResult(success=False, error_message=str(e))

    def is_sent_for_date(self, for_date: Optional[date] = None) -> bool:
        """检查指定日期是否已发送"""
        if for_date is None:
            for_date = date.today()
        return for_date in self._sent_dates

    def get_retry_count(self, for_date: Optional[date] = None) -> int:
        """获取指定日期的重试次数"""
        if for_date is None:
            for_date = date.today()
        return self._retry_counts.get(for_date, 0)

    def can_retry(self, for_date: Optional[date] = None) -> bool:
        """检查是否可以重试"""
        return self.get_retry_count(for_date) < self.MAX_RETRY_COUNT

    def get_mock_sent_emails(self) -> List[dict]:
        """获取模拟模式下的发送记录"""
        return self._mock_sent_emails.copy()

    def clear_mock_records(self):
        """清除模拟记录"""
        self._mock_sent_emails.clear()
        self._sent_dates.clear()
        self._retry_counts.clear()

    @staticmethod
    def is_valid_email(email: str) -> bool:
        """验证邮箱格式"""
        if not email:
            return False
        if '@' not in email:
            return False
        parts = email.split('@')
        if len(parts) != 2:
            return False
        local, domain = parts
        if not local or not domain:
            return False
        if '.' not in domain:
            return False
        return True

    @staticmethod
    def is_valid_smtp_port(port: int) -> bool:
        """验证 SMTP 端口"""
        return 1 <= port <= 65535
