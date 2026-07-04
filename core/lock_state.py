"""
ZzzSweet 锁屏状态机模块

状态机：
    Idle ──到达锁定时间──▶ Locked ──正确密码/解锁时间──▶ Unlocked ──▶ Idle
                            │
                            └── 错误密码 ──▶ Locked（保持）
"""
from enum import Enum
from datetime import datetime, time
from typing import Optional, Callable


class LockState(Enum):
    """锁屏状态枚举"""
    IDLE = "idle"           # 待机状态
    LOCKED = "locked"       # 锁定状态
    UNLOCKED = "unlocked"   # 解锁状态（临时）


class LockStateMachine:
    """锁屏状态机"""

    def __init__(self):
        self._state: LockState = LockState.IDLE
        self._lock_start_time: Optional[time] = None
        self._lock_end_time: Optional[time] = None
        self._locked_at: Optional[datetime] = None
        self._unlocked_at: Optional[datetime] = None
        self._transition_in_progress: bool = False
        self._on_state_change: Optional[Callable[[LockState, LockState], None]] = None

    @property
    def state(self) -> LockState:
        """获取当前状态"""
        return self._state

    @property
    def is_locked(self) -> bool:
        """是否处于锁定状态"""
        return self._state == LockState.LOCKED

    @property
    def is_idle(self) -> bool:
        """是否处于待机状态"""
        return self._state == LockState.IDLE

    def configure(self, lock_start_time: time, lock_end_time: time):
        """
        配置锁定时间

        Args:
            lock_start_time: 锁定开始时间
            lock_end_time: 锁定结束时间（解锁时间）
        """
        self._lock_start_time = lock_start_time
        self._lock_end_time = lock_end_time

    def set_on_state_change(self, callback: Callable[[LockState, LockState], None]):
        """设置状态变化回调"""
        self._on_state_change = callback

    def trigger_lock(self) -> bool:
        """
        触发锁屏

        Returns:
            True 表示成功锁定，False 表示无法锁定（已锁定或正在转换）
        """
        if self._transition_in_progress:
            return False

        if self._state == LockState.LOCKED:
            return False  # 幂等：已锁定则忽略

        self._transition_in_progress = True
        try:
            old_state = self._state
            self._state = LockState.LOCKED
            self._locked_at = datetime.now()

            if self._on_state_change:
                self._on_state_change(old_state, self._state)

            return True
        finally:
            self._transition_in_progress = False

    def unlock_with_password(self, is_password_correct: bool) -> bool:
        """
        使用密码解锁

        Args:
            is_password_correct: 密码是否正确

        Returns:
            True 表示成功解锁，False 表示解锁失败
        """
        if self._state != LockState.LOCKED:
            return False  # 非锁定状态无法解锁

        if self._transition_in_progress:
            return False

        if not is_password_correct:
            return False  # 密码错误，保持锁定

        self._transition_in_progress = True
        try:
            old_state = self._state
            self._state = LockState.UNLOCKED
            self._unlocked_at = datetime.now()

            if self._on_state_change:
                self._on_state_change(old_state, self._state)

            return True
        finally:
            self._transition_in_progress = False

    def unlock_by_time(self) -> bool:
        """
        到达解锁时间自动解锁

        Returns:
            True 表示成功解锁
        """
        if self._state != LockState.LOCKED:
            return False

        if self._transition_in_progress:
            return False

        self._transition_in_progress = True
        try:
            old_state = self._state
            self._state = LockState.UNLOCKED
            self._unlocked_at = datetime.now()

            if self._on_state_change:
                self._on_state_change(old_state, self._state)

            return True
        finally:
            self._transition_in_progress = False

    def transition_to_idle(self) -> bool:
        """
        从解锁状态转换到待机状态

        Returns:
            True 表示成功转换
        """
        if self._state != LockState.UNLOCKED:
            return False

        if self._transition_in_progress:
            return False

        self._transition_in_progress = True
        try:
            old_state = self._state
            self._state = LockState.IDLE

            if self._on_state_change:
                self._on_state_change(old_state, self._state)

            return True
        finally:
            self._transition_in_progress = False

    def should_lock_at(self, current_time: time) -> bool:
        """
        判断指定时间是否应该锁定

        支持跨日期锁定（如 23:00-07:00）
        """
        if self._lock_start_time is None or self._lock_end_time is None:
            return False

        # 跨日期情况：lock_start > lock_end (如 23:00 > 07:00)
        if self._lock_start_time > self._lock_end_time:
            # 23:00-23:59:59 或 00:00-07:00
            return current_time >= self._lock_start_time or current_time < self._lock_end_time
        else:
            # 正常情况：如 09:00-17:00
            return self._lock_start_time <= current_time < self._lock_end_time

    def should_unlock_at(self, current_time: time) -> bool:
        """判断指定时间是否应该解锁"""
        if self._lock_end_time is None:
            return False
        return current_time >= self._lock_end_time

    def reset(self):
        """重置状态机"""
        self._state = LockState.IDLE
        self._locked_at = None
        self._unlocked_at = None
        self._transition_in_progress = False
