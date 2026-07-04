"""
ZzzSweet 时间调度模块

职责：
- 监控时间变化
- 触发锁定/解锁事件
- 触发每日密码生成
- 检测时间篡改
"""
from datetime import datetime, time, date, timedelta
from typing import Optional, Callable
import threading


class Scheduler:
    """时间调度器"""

    def __init__(
        self,
        lock_start_time: time,
        lock_end_time: time,
    ):
        self._lock_start_time = lock_start_time
        self._lock_end_time = lock_end_time

        self._last_check_time: Optional[datetime] = None
        self._last_password_date: Optional[date] = None

        # 回调函数
        self._on_lock_time: Optional[Callable[[], None]] = None
        self._on_unlock_time: Optional[Callable[[], None]] = None
        self._on_new_day: Optional[Callable[[date], None]] = None
        self._on_time_tamper_detected: Optional[Callable[[], None]] = None

        # 网络时间（用于校验）
        self._network_time: Optional[datetime] = None
        self._max_time_diff_seconds = 60  # 允许的最大时间差

        # 运行状态
        self._running = False
        self._timer: Optional[threading.Timer] = None

    @property
    def lock_start_time(self) -> time:
        return self._lock_start_time

    @property
    def lock_end_time(self) -> time:
        return self._lock_end_time

    def set_lock_times(self, start_time: time, end_time: time):
        """设置锁定时间"""
        self._lock_start_time = start_time
        self._lock_end_time = end_time

    def set_on_lock_time(self, callback: Callable[[], None]):
        """设置到达锁定时间回调"""
        self._on_lock_time = callback

    def set_on_unlock_time(self, callback: Callable[[], None]):
        """设置到达解锁时间回调"""
        self._on_unlock_time = callback

    def set_on_new_day(self, callback: Callable[[date], None]):
        """设置新的一天回调（用于生成密码）"""
        self._on_new_day = callback

    def set_on_time_tamper_detected(self, callback: Callable[[], None]):
        """设置时间篡改检测回调"""
        self._on_time_tamper_detected = callback

    def update_network_time(self, network_time: datetime):
        """更新网络时间"""
        self._network_time = network_time

    def check_time_tamper(self, current_time: Optional[datetime] = None) -> bool:
        """
        检测时间篡改

        Returns:
            True 表示检测到时间篡改
        """
        if current_time is None:
            current_time = datetime.now()

        if self._network_time is None:
            return False

        diff = abs((current_time - self._network_time).total_seconds())
        is_tampered = diff > self._max_time_diff_seconds

        if is_tampered and self._on_time_tamper_detected:
            self._on_time_tamper_detected()

        return is_tampered

    def check(self, current_time: Optional[datetime] = None):
        """
        检查当前时间并触发相应事件

        Args:
            current_time: 当前时间，默认为系统时间
        """
        if current_time is None:
            current_time = datetime.now()

        current_date = current_time.date()
        current_time_only = current_time.time()

        # 检查是否是新的一天（00:00）
        if self._last_password_date is None or current_date > self._last_password_date:
            self._last_password_date = current_date
            if self._on_new_day:
                self._on_new_day(current_date)

        # 检查是否到达锁定时间
        if self._should_trigger_lock(current_time_only):
            if self._on_lock_time:
                self._on_lock_time()

        # 检查是否到达解锁时间
        if self._should_trigger_unlock(current_time_only):
            if self._on_unlock_time:
                self._on_unlock_time()

        self._last_check_time = current_time

    def _should_trigger_lock(self, current_time: time) -> bool:
        """判断是否应该触发锁定"""
        if self._last_check_time is None:
            return self._is_in_lock_period(current_time)

        last_time = self._last_check_time.time()

        # 检查是否刚刚跨过锁定开始时间
        if self._lock_start_time > self._lock_end_time:
            # 跨日期情况
            if last_time < self._lock_start_time <= current_time:
                return True
        else:
            if last_time < self._lock_start_time <= current_time:
                return True

        return False

    def _should_trigger_unlock(self, current_time: time) -> bool:
        """判断是否应该触发解锁"""
        if self._last_check_time is None:
            return False

        last_time = self._last_check_time.time()

        # 检查是否刚刚跨过解锁时间
        if last_time < self._lock_end_time <= current_time:
            return True

        return False

    def _is_in_lock_period(self, current_time: time) -> bool:
        """判断是否在锁定时间段内"""
        if self._lock_start_time > self._lock_end_time:
            # 跨日期：23:00-07:00
            return current_time >= self._lock_start_time or current_time < self._lock_end_time
        else:
            return self._lock_start_time <= current_time < self._lock_end_time

    def is_in_lock_period(self, current_time: Optional[time] = None) -> bool:
        """
        公开方法：判断是否在锁定时间段内
        """
        if current_time is None:
            current_time = datetime.now().time()
        return self._is_in_lock_period(current_time)

    def get_next_lock_time(self, from_time: Optional[datetime] = None) -> datetime:
        """获取下一次锁定时间"""
        if from_time is None:
            from_time = datetime.now()

        today = from_time.date()
        lock_datetime = datetime.combine(today, self._lock_start_time)

        if from_time >= lock_datetime:
            # 今天的锁定时间已过，返回明天的
            lock_datetime = datetime.combine(today + timedelta(days=1), self._lock_start_time)

        return lock_datetime

    def get_next_unlock_time(self, from_time: Optional[datetime] = None) -> datetime:
        """获取下一次解锁时间"""
        if from_time is None:
            from_time = datetime.now()

        today = from_time.date()

        if self._lock_start_time > self._lock_end_time:
            # 跨日期情况：解锁时间在第二天
            if from_time.time() >= self._lock_start_time:
                # 当前在锁定期（晚上），解锁是明天早上
                unlock_datetime = datetime.combine(today + timedelta(days=1), self._lock_end_time)
            elif from_time.time() < self._lock_end_time:
                # 当前在锁定期（凌晨），解锁是今天早上
                unlock_datetime = datetime.combine(today, self._lock_end_time)
            else:
                # 当前不在锁定期，返回明天的解锁时间
                unlock_datetime = datetime.combine(today + timedelta(days=1), self._lock_end_time)
        else:
            unlock_datetime = datetime.combine(today, self._lock_end_time)
            if from_time >= unlock_datetime:
                unlock_datetime = datetime.combine(today + timedelta(days=1), self._lock_end_time)

        return unlock_datetime
