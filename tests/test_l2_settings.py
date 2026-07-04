"""
L2 规则层测试 - 设置模块
来源：ZzzSweet_完整测试用例手册_v1.0.md 章节 4.2
"""
import pytest
from datetime import time
import sys
sys.path.insert(0, str(__file__).rsplit('/', 2)[0])

from core.scheduler import Scheduler


class TestCrossDaySettings:
    """4.2 时间跨天测试 - L2 规则层"""

    def test_SET_L2_01_cross_day(self):
        """SET_L2_01: 跨天锁定 - 23:00锁定→次日07:00解锁"""
        scheduler = Scheduler(
            lock_start_time=time(23, 0),
            lock_end_time=time(7, 0)
        )

        # 文档定义：正常支持跨天锁定

        # 23:30 应在锁定期间
        assert scheduler.is_in_lock_period(time(23, 30))

        # 02:00 应在锁定期间（跨天）
        assert scheduler.is_in_lock_period(time(2, 0))

        # 06:59 应在锁定期间
        assert scheduler.is_in_lock_period(time(6, 59))

        # 07:00 应解锁
        assert not scheduler.is_in_lock_period(time(7, 0))

        # 08:00 应不在锁定期间
        assert not scheduler.is_in_lock_period(time(8, 0))

    def test_SET_L2_02_same_day(self):
        """SET_L2_02: 当天锁定 - 22:00锁定→23:00解锁"""
        scheduler = Scheduler(
            lock_start_time=time(22, 0),
            lock_end_time=time(23, 0)
        )

        # 文档定义：正常支持当天锁定

        # 21:59 不在锁定期间
        assert not scheduler.is_in_lock_period(time(21, 59))

        # 22:00 在锁定期间
        assert scheduler.is_in_lock_period(time(22, 0))

        # 22:30 在锁定期间
        assert scheduler.is_in_lock_period(time(22, 30))

        # 23:00 不在锁定期间（解锁）
        assert not scheduler.is_in_lock_period(time(23, 0))

    def test_SET_L2_03_early_morning(self):
        """SET_L2_03: 凌晨锁定 - 01:00锁定→06:00解锁"""
        scheduler = Scheduler(
            lock_start_time=time(1, 0),
            lock_end_time=time(6, 0)
        )

        # 文档定义：正常支持凌晨锁定

        # 00:59 不在锁定期间
        assert not scheduler.is_in_lock_period(time(0, 59))

        # 01:00 在锁定期间
        assert scheduler.is_in_lock_period(time(1, 0))

        # 03:00 在锁定期间
        assert scheduler.is_in_lock_period(time(3, 0))

        # 06:00 不在锁定期间（解锁）
        assert not scheduler.is_in_lock_period(time(6, 0))
