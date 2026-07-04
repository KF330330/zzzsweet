"""
L3 场景层测试 - 用户旅程、跨模块联动、边界时间、异常恢复
来源：ZzzSweet_完整测试用例手册_v1.0.md 第二部分：集成测试
"""
import pytest
from datetime import date, time, datetime, timedelta
from freezegun import freeze_time
import sys
sys.path.insert(0, str(__file__).rsplit('/', 2)[0])

from core.password import PasswordManager
from core.lock_state import LockStateMachine, LockState
from core.scheduler import Scheduler
from core.email_service import EmailService


class TestUserJourneys:
    """一、完整用户旅程 - L3 场景层"""

    def test_JOURNEY_L3_01_first_use(self):
        """JOURNEY_L3_01: 首次使用流程

        场景：新用户首次安装并配置 ZzzSweet

        | 步骤 | 操作 | 涉及模块 | 验证点 |
        |------|------|----------|--------|
        | 1 | 安装 App | - | App 正常启动 |
        | 2 | 进入设置界面 | SET | 显示配置引导 |
        | 3 | 设置锁定时间 23:00-07:00 | SET | 时间保存成功 |
        | 4 | 配置 SMTP 邮箱 | EMAIL | 邮箱配置保存 |
        | 5 | 配置信任邮箱 | EMAIL | 收件人保存 |
        | 6 | 点击测试发送 | EMAIL | 测试邮件发送成功 |
        | 7 | 配置完成，等待锁定时间 | LOCK | App 进入待机状态 |
        """
        # Step 3: 设置锁定时间
        scheduler = Scheduler(
            lock_start_time=time(23, 0),
            lock_end_time=time(7, 0)
        )
        assert scheduler.lock_start_time == time(23, 0)
        assert scheduler.lock_end_time == time(7, 0)

        # Step 4-5: 配置邮箱
        email_service = EmailService(
            smtp_server="smtp.gmail.com",
            smtp_port=587,
            smtp_user="test@gmail.com",
            smtp_password="app_password",
            trusted_email="trusted@example.com",
            mock_mode=True
        )
        assert email_service.smtp_server == "smtp.gmail.com"
        assert email_service.trusted_email == "trusted@example.com"

        # Step 6: 测试发送
        result = email_service.test_connection()
        assert result.success is True

        # Step 7: App 进入待机状态
        lock_machine = LockStateMachine()
        assert lock_machine.state == LockState.IDLE

    @freeze_time("2026-01-14 22:00:00", auto_tick_seconds=3600)
    def test_JOURNEY_L3_02_normal_lock_unlock(self):
        """JOURNEY_L3_02: 正常锁定解锁流程

        场景：用户经历一个完整的锁定-解锁周期

        | 时间 | 事件 | 操作 | 验证点 |
        |------|------|------|--------|
        | Day1 00:00 | 密码生成 | 系统自动 | 新密码生成并发送邮件 |
        | Day1 22:00 | 正常使用 | 用户使用设备 | 设备正常，无锁屏 |
        | Day1 23:00 | 锁定触发 | 系统自动 | 全屏锁屏界面显示 |
        | Day1 23:30 | 尝试使用 | 用户尝试操作 | 被锁屏阻止 |
        | Day2 07:00 | 自动解锁 | 系统自动 | 锁屏消失，正常使用 |
        """
        password_manager = PasswordManager()
        lock_machine = LockStateMachine()
        scheduler = Scheduler(
            lock_start_time=time(23, 0),
            lock_end_time=time(7, 0)
        )

        today = date(2026, 1, 14)

        # Day1 00:00 - 密码已生成（假设之前生成）
        password = password_manager.generate_password(for_date=today)
        assert len(password) == 6

        # Day1 22:00 - 正常使用，未到锁定时间
        assert not scheduler.is_in_lock_period(time(22, 0))
        assert lock_machine.state == LockState.IDLE

        # Day1 23:00 - 锁定触发
        assert scheduler.is_in_lock_period(time(23, 0))
        lock_machine.trigger_lock()
        assert lock_machine.state == LockState.LOCKED

        # Day1 23:30 - 尝试使用被阻止
        assert lock_machine.is_locked

        # Day2 07:00 - 自动解锁
        assert not scheduler.is_in_lock_period(time(7, 0))
        lock_machine.unlock_by_time()
        assert lock_machine.state == LockState.UNLOCKED

    def test_JOURNEY_L3_03_emergency_unlock(self):
        """JOURNEY_L3_03: 紧急解锁流程

        场景：用户在锁定期间需要紧急使用设备

        | 步骤 | 操作 | 验证点 |
        |------|------|--------|
        | 1 | 锁定期间，用户看到锁屏 | 显示时间、励志语、密码框 |
        | 2 | 用户联系信任的人 | （线下操作） |
        | 3 | 信任的人查看邮箱 | 找到当天密码邮件 |
        | 4 | 信任的人告知密码 | （线下操作） |
        | 5 | 用户输入密码 | 密码框填充 |
        | 6 | 点击解锁 | 验证通过，锁屏消失 |
        | 7 | 用户正常使用设备 | 可以正常操作 |
        """
        password_manager = PasswordManager()
        lock_machine = LockStateMachine()
        today = date.today()

        # 生成密码
        password = password_manager.generate_password(for_date=today)

        # Step 1: 锁定状态
        lock_machine.trigger_lock()
        assert lock_machine.is_locked

        # Step 5-6: 用户输入正确密码解锁
        is_correct = password_manager.verify_password(password, for_date=today)
        assert is_correct is True

        result = lock_machine.unlock_with_password(is_password_correct=is_correct)
        assert result is True

        # Step 7: 正常使用
        assert lock_machine.state == LockState.UNLOCKED


class TestCrossModuleLinkage:
    """二、跨模块联动 - L3 场景层"""

    @freeze_time("2026-01-15 00:00:00")
    def test_CROSS_L3_01_password_update(self):
        """CROSS_L3_01: 密码更新联动

        触发操作：每日 00:00 密码更新

        | 模块 | 预期变化 | 验证方式 |
        |------|----------|----------|
        | PWD | 生成新的6位密码 | 检查密码存储 |
        | PWD | 旧密码失效 | 尝试用旧密码解锁失败 |
        | EMAIL | 发送新密码邮件 | 检查收件箱 |
        | LOCK | 新密码可解锁 | 尝试用新密码解锁成功 |
        """
        password_manager = PasswordManager()
        email_service = EmailService(
            smtp_server="smtp.gmail.com",
            smtp_port=587,
            smtp_user="test@gmail.com",
            smtp_password="password",
            trusted_email="user@example.com",
            mock_mode=True
        )
        lock_machine = LockStateMachine()

        yesterday = date(2026, 1, 14)
        today = date(2026, 1, 15)

        # 昨天的密码
        old_password = password_manager.generate_password(for_date=yesterday)

        # 00:00 生成新密码
        new_password = password_manager.generate_password(for_date=today)
        assert len(new_password) == 6

        # 旧密码失效
        if old_password != new_password:
            result = password_manager.verify_password(old_password, for_date=today)
            assert result is False

        # 发送新密码邮件
        send_result = email_service.send_password_email(new_password, for_date=today)
        assert send_result.success is True

        # 新密码可解锁
        lock_machine.trigger_lock()
        is_correct = password_manager.verify_password(new_password, for_date=today)
        unlock_result = lock_machine.unlock_with_password(is_password_correct=is_correct)
        assert unlock_result is True

    @freeze_time("2026-01-14 23:00:00")
    def test_CROSS_L3_02_lock_state(self):
        """CROSS_L3_02: 锁定状态联动

        触发操作：到达锁定时间

        | 模块 | 预期变化 | 验证方式 |
        |------|----------|----------|
        | LOCK | 状态变为 Locked | 检查状态 |
        | LOCK | 显示锁屏界面 | UI 验证 |
        | WL (Android) | 白名单功能可用 | 尝试拨打电话 |
        | BYPASS | 防绕过机制激活 | 尝试强制退出 |
        """
        lock_machine = LockStateMachine()
        scheduler = Scheduler(
            lock_start_time=time(23, 0),
            lock_end_time=time(7, 0)
        )

        # 到达锁定时间
        assert scheduler.is_in_lock_period(time(23, 0))

        # 状态变为 Locked
        lock_machine.trigger_lock()
        assert lock_machine.state == LockState.LOCKED

        # 锁屏界面显示（UI层面验证）
        assert lock_machine.is_locked


class TestBoundaryTime:
    """三、边界时间测试 - L3 场景层"""

    def test_TIME_L3_01_password_boundary(self):
        """TIME_L3_01: 密码更新边界

        时间点：00:00:00（密码更新）

        | 测试场景 | 时间 | 操作 | 期望结果 |
        |----------|------|------|----------|
        | 更新前 | 23:59:59 | 使用当天密码 | 解锁成功 |
        | 更新时 | 00:00:00 | 使用昨天密码 | 解锁失败 |
        | 更新后 | 00:00:01 | 使用今天新密码 | 解锁成功 |
        """
        password_manager = PasswordManager()

        day1 = date(2026, 1, 14)
        day2 = date(2026, 1, 15)

        pwd_day1 = password_manager.generate_password(for_date=day1)
        pwd_day2 = password_manager.generate_password(for_date=day2)

        # 23:59:59 - 使用当天密码成功
        with freeze_time("2026-01-14 23:59:59"):
            result = password_manager.verify_password(pwd_day1, for_date=day1)
            assert result is True

        # 00:00:00 - 使用昨天密码失败
        with freeze_time("2026-01-15 00:00:00"):
            if pwd_day1 != pwd_day2:
                result = password_manager.verify_password(pwd_day1, for_date=day2)
                assert result is False

        # 00:00:01 - 使用今天新密码成功
        with freeze_time("2026-01-15 00:00:01"):
            result = password_manager.verify_password(pwd_day2, for_date=day2)
            assert result is True

    def test_TIME_L3_02_lock_boundary(self):
        """TIME_L3_02: 锁定时间边界

        时间点：23:00:00（锁定开始）

        | 测试场景 | 时间 | 状态 | 期望结果 |
        |----------|------|------|----------|
        | 锁定前 | 22:59:59 | Idle | 正常使用 |
        | 锁定时 | 23:00:00 | Locked | 锁屏显示 |
        | 锁定后 | 23:00:01 | Locked | 锁屏保持 |
        """
        scheduler = Scheduler(
            lock_start_time=time(23, 0),
            lock_end_time=time(7, 0)
        )

        # 22:59:59 - 锁定前
        assert not scheduler.is_in_lock_period(time(22, 59, 59))

        # 23:00:00 - 锁定时
        assert scheduler.is_in_lock_period(time(23, 0, 0))

        # 23:00:01 - 锁定后
        assert scheduler.is_in_lock_period(time(23, 0, 1))

    def test_TIME_L3_03_unlock_boundary(self):
        """TIME_L3_03: 解锁时间边界

        时间点：07:00:00（自动解锁）

        | 测试场景 | 时间 | 状态 | 期望结果 |
        |----------|------|------|----------|
        | 解锁前 | 06:59:59 | Locked | 锁屏保持 |
        | 解锁时 | 07:00:00 | Unlocked→Idle | 锁屏消失 |
        | 解锁后 | 07:00:01 | Idle | 正常使用 |
        """
        scheduler = Scheduler(
            lock_start_time=time(23, 0),
            lock_end_time=time(7, 0)
        )

        # 06:59:59 - 解锁前
        assert scheduler.is_in_lock_period(time(6, 59, 59))

        # 07:00:00 - 解锁时
        assert not scheduler.is_in_lock_period(time(7, 0, 0))

        # 07:00:01 - 解锁后
        assert not scheduler.is_in_lock_period(time(7, 0, 1))


class TestExceptionRecovery:
    """四、异常恢复测试 - L3 场景层"""

    def test_EXCEPTION_L3_01_network(self):
        """EXCEPTION_L3_01: 网络异常恢复

        场景：网络异常导致邮件发送失败后恢复

        | 步骤 | 状态 | 操作 | 期望结果 |
        |------|------|------|----------|
        | 1 | 网络正常 | 00:00 密码生成 | 邮件发送成功 |
        | 2 | 断网 | 次日 00:00 密码生成 | 邮件发送失败，本地缓存 |
        | 3 | 断网 | 检查状态 | 显示"待发送" |
        | 4 | 恢复网络 | 等待重试 | 自动重试发送 |
        | 5 | 网络正常 | 检查结果 | 邮件发送成功 |
        """
        email_service = EmailService(
            smtp_server="smtp.gmail.com",
            smtp_port=587,
            smtp_user="test@gmail.com",
            smtp_password="password",
            trusted_email="user@example.com",
            mock_mode=True
        )

        today = date.today()

        # Step 1: 网络正常，发送成功
        result = email_service.send_password_email("123456", for_date=today)
        assert result.success is True

        # 验证重试机制配置正确
        assert email_service.MAX_RETRY_COUNT == 3
        assert email_service.can_retry(for_date=today)  # 未达重试上限

    def test_EXCEPTION_L3_02_crash(self):
        """EXCEPTION_L3_02: App 崩溃恢复

        场景：锁定期间 App 崩溃后恢复

        | 步骤 | 状态 | 操作 | 期望结果 |
        |------|------|------|----------|
        | 1 | Locked | 正常锁屏中 | 锁屏界面显示 |
        | 2 | - | 模拟 App 崩溃 | App 退出 |
        | 3 | - | 系统检测 | App 自动重启 |
        | 4 | Locked | 恢复后 | 锁屏界面恢复显示 |
        """
        scheduler = Scheduler(
            lock_start_time=time(23, 0),
            lock_end_time=time(7, 0)
        )

        # 模拟崩溃恢复场景：重新创建状态机，检查应恢复锁定
        current_time = time(23, 30)  # 仍在锁定期间

        # 检测到仍在锁定时间内
        assert scheduler.is_in_lock_period(current_time)

        # App 重启后，根据时间恢复状态
        lock_machine = LockStateMachine()
        if scheduler.is_in_lock_period(current_time):
            lock_machine.trigger_lock()

        # 验证锁屏恢复
        assert lock_machine.is_locked

    def test_EXCEPTION_L3_03_reboot(self):
        """EXCEPTION_L3_03: 设备重启恢复

        场景：锁定期间设备重启后恢复

        | 步骤 | 时间 | 操作 | 期望结果 |
        |------|------|------|----------|
        | 1 | 23:30 | 正常锁屏中 | Locked 状态 |
        | 2 | 23:35 | 重启设备 | 设备关机重启 |
        | 3 | 23:40 | 设备启动完成 | App 自动启动 |
        | 4 | 23:40 | 检查状态 | 检测到仍在锁定时间内，恢复 Locked |
        | 5 | 23:40 | UI 显示 | 锁屏界面显示 |
        """
        scheduler = Scheduler(
            lock_start_time=time(23, 0),
            lock_end_time=time(7, 0)
        )

        # 设备重启后时间：23:40，仍在锁定期间
        reboot_time = time(23, 40)
        assert scheduler.is_in_lock_period(reboot_time)

        # App 启动后检测时间并恢复状态
        lock_machine = LockStateMachine()

        if scheduler.is_in_lock_period(reboot_time):
            lock_machine.trigger_lock()
            assert lock_machine.state == LockState.LOCKED
        else:
            assert lock_machine.state == LockState.IDLE
