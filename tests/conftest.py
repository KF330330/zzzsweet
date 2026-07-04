"""
ZzzSweet 测试配置文件
提供共享的 fixtures
"""
import pytest
from datetime import datetime, time
from freezegun import freeze_time

import sys
sys.path.insert(0, str(__file__).rsplit('/', 2)[0])

from core.password import PasswordManager
from core.lock_state import LockStateMachine, LockState
from core.scheduler import Scheduler
from core.email_service import EmailService


@pytest.fixture
def password_manager():
    """创建密码管理器实例"""
    return PasswordManager()


@pytest.fixture
def lock_state_machine():
    """创建锁屏状态机实例"""
    return LockStateMachine()


@pytest.fixture
def scheduler():
    """创建调度器实例，默认锁定时间 23:00-07:00"""
    return Scheduler(
        lock_start_time=time(23, 0),
        lock_end_time=time(7, 0)
    )


@pytest.fixture
def email_service():
    """创建邮件服务实例（模拟模式）"""
    return EmailService(
        smtp_server="smtp.example.com",
        smtp_port=587,
        smtp_user="test@example.com",
        smtp_password="password",
        trusted_email="user@example.com",
        mock_mode=True
    )


@pytest.fixture
def settings():
    """默认设置"""
    return {
        'lock_start_time': time(23, 0),
        'lock_end_time': time(7, 0),
        'trusted_email': 'user@example.com',
        'smtp_server': 'smtp.example.com',
        'smtp_port': 587,
        'smtp_user': 'test@example.com',
        'smtp_password': 'password',
        'motivational_quotes': [
            '早睡早起身体好',
            '今天的努力是明天的收获',
            '保持专注，远离手机',
        ]
    }
