"""邮件服务"""
from datetime import date, datetime, timedelta, timezone
from typing import Optional

import resend

from app.config import get_settings

settings = get_settings()

# 仅用于邮件中的显示时间（容器是 UTC，不转换会差 8 小时）。
# 注意：不要用它去改 password_date 的计算——password_date 用 UTC 日期
# 翻转点恰为北京 08:00，保证过夜锁屏整夜命中同一条密码记录。
CN_TZ = timezone(timedelta(hours=8))


class EmailService:
    """邮件发送服务（使用 Resend）"""

    def __init__(self):
        resend.api_key = settings.resend_api_key

    async def send_verification_code(self, to_email: str, code: str, purpose: str = "验证") -> bool:
        """发送验证码邮件"""
        # 根据用途定制邮件内容
        if purpose == "邮箱验证":
            subject = "🌙 欢迎注册 ZzzSweet！请验证您的邮箱"
            intro_section = """
            <div style="background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); padding: 30px; border-radius: 12px 12px 0 0;">
                <h1 style="color: white; margin: 0; font-size: 28px;">欢迎加入 ZzzSweet！</h1>
                <p style="color: rgba(255,255,255,0.9); margin: 10px 0 0 0;">帮助您养成健康的睡眠习惯</p>
            </div>
            <div style="padding: 30px;">
                <p style="color: #333; font-size: 16px; line-height: 1.6;">
                    感谢您注册 ZzzSweet！我们是一款定时锁屏应用，通过设定睡眠时间强制锁定设备，
                    将解锁密码发送给您信任的人，帮助您告别熬夜，养成健康的睡眠习惯。
                </p>
                <p style="color: #666; margin-top: 20px;">请使用以下验证码完成邮箱验证：</p>
            """
            outro_section = """
                <div style="background: #f8f9fa; padding: 20px; border-radius: 8px; margin-top: 20px;">
                    <h3 style="color: #333; margin: 0 0 10px 0; font-size: 14px;">接下来您可以：</h3>
                    <ul style="color: #666; margin: 0; padding-left: 20px; font-size: 14px; line-height: 1.8;">
                        <li>下载并安装 ZzzSweet 客户端</li>
                        <li>设置您的锁定时间（例如 23:00 - 07:00）</li>
                        <li>设置信任邮箱，让 Ta 成为您的睡眠监督人</li>
                    </ul>
                </div>
            </div>
            """
        elif purpose == "密码重置":
            subject = "🔐 ZzzSweet 密码重置验证码"
            intro_section = """
            <div style="background: #f5f5f5; padding: 20px; border-radius: 12px 12px 0 0;">
                <h1 style="color: #333; margin: 0; font-size: 24px;">密码重置请求</h1>
            </div>
            <div style="padding: 30px;">
                <p style="color: #333; font-size: 16px; line-height: 1.6;">
                    您正在重置 ZzzSweet 账号密码。如果这不是您的操作，请忽略此邮件，您的账号仍然安全。
                </p>
                <p style="color: #666; margin-top: 20px;">请使用以下验证码重置密码：</p>
            """
            outro_section = """
            </div>
            """
        else:
            subject = f"ZzzSweet {purpose}验证码"
            intro_section = f"""
            <div style="padding: 30px;">
                <h2 style="color: #333;">ZzzSweet</h2>
                <p style="color: #666;">您的{purpose}验证码是：</p>
            """
            outro_section = """
            </div>
            """

        html = f"""
        <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; max-width: 600px; margin: 0 auto; background: white; border-radius: 12px; overflow: hidden; box-shadow: 0 4px 6px rgba(0,0,0,0.1);">
            {intro_section}
            <div style="background-color: #667eea; background-image: linear-gradient(135deg, #667eea 0%, #764ba2 100%); padding: 25px; text-align: center; margin: 0 30px; border-radius: 12px;">
                <span style="font-size: 32px; font-weight: bold; letter-spacing: 8px; color: white; white-space: nowrap;">{code}</span>
            </div>
            <div style="padding: 0 30px;">
                <p style="color: #999; font-size: 13px; margin-top: 20px;">⏱ 验证码有效期为 10 分钟，请尽快使用。</p>
                <p style="color: #999; font-size: 13px;">🔒 如果这不是您的操作，请忽略此邮件。</p>
            </div>
            {outro_section}
            <div style="background: #f8f9fa; padding: 20px 30px; text-align: center; border-top: 1px solid #eee;">
                <p style="color: #999; font-size: 12px; margin: 0;">ZzzSweet 睡了么 - 帮助您养成健康的睡眠习惯</p>
                <p style="color: #bbb; font-size: 11px; margin: 5px 0 0 0;">此邮件由系统自动发送，请勿回复</p>
            </div>
        </div>
        """

        try:
            resend.Emails.send({
                "from": settings.email_from,
                "to": to_email,
                "subject": subject,
                "html": html,
            })
            return True
        except Exception as e:
            print(f"发送验证码邮件失败: {e}")
            return False

    async def send_daily_password(
        self,
        to_email: str,
        password: str,
        for_date: date,
        user_email: Optional[str] = None,
        purpose: str = "lock",
    ) -> bool:
        """
        发送每日密码邮件

        purpose:
          - "lock" （默认）：用于锁屏解锁，文案为「解锁密码」
          - "exit"：用于「强制限制退出」场景下退出软件，文案为「退出授权码」
        """
        date_str = for_date.strftime("%Y-%m-%d")
        timestamp_str = datetime.now(CN_TZ).strftime("%Y-%m-%d %H:%M")

        user_info = f"<p style='color: #666;'>用户: {user_email}</p>" if user_email else ""

        if purpose == "exit":
            subject = f"ZzzSweet 退出授权码 - {timestamp_str}"
            heading = "ZzzSweet 退出授权码"
            intro = (
                f"<p>用户正在请求<strong>退出 ZzzSweet 软件</strong>，"
                f"需要您发送以下授权码后才能关闭。</p>"
                f"<p>请确认用户已完成今日睡眠目标，再决定是否提供授权码：</p>"
            )
            footer_validity = "此授权码仅本次退出请求有效。"
            warning_box = ""
        else:
            subject = f"ZzzSweet 解锁密码 - {timestamp_str}"
            heading = "ZzzSweet 每日密码"
            intro = f"<p>今日（{date_str}）的解锁密码是：</p>"
            footer_validity = f"此密码仅在 {date_str} 有效。"
            warning_box = """
            <div style="background: #fff8e1; border-left: 4px solid #ffb300; padding: 12px 16px; margin: 20px 0; border-radius: 4px;">
                <p style="color: #795548; margin: 0; font-size: 14px;">
                    ⚠️ 这是最新的解锁密码，之前发送的密码已失效，请以本封邮件为准。
                </p>
            </div>
            """

        html = f"""
        <div style="font-family: sans-serif; max-width: 600px; margin: 0 auto;">
            <h2 style="color: #333;">{heading}</h2>
            {user_info}
            {intro}
            <div style="background: #f5f5f5; padding: 20px; text-align: center; margin: 20px 0;">
                <span style="font-size: 36px; font-weight: bold; letter-spacing: 8px; color: #333;">{password}</span>
            </div>
            {warning_box}
            <p style="color: #666;">{footer_validity}</p>
            <p style="color: #666;">请妥善保管，帮助您的朋友/家人养成健康的睡眠习惯！</p>
            <hr style="border: none; border-top: 1px solid #eee; margin: 30px 0;">
            <p style="color: #999; font-size: 12px;">ZzzSweet 睡了么 - 帮助用户养成健康的睡眠习惯</p>
        </div>
        """

        try:
            resend.Emails.send({
                "from": settings.email_from,
                "to": to_email,
                "subject": subject,
                "html": html,
            })
            return True
        except Exception as e:
            print(f"发送每日密码邮件失败: {e}")
            return False

    async def send_session_recover_code(
        self,
        to_email: str,
        user_email: str,
        code: str,
    ) -> bool:
        """
        发送"登录态恢复授权码"邮件给信任邮箱

        用户的客户端 token 完全失效（refresh token 也过期）时触发。
        ZzzSweet 的产品原则是任何脱离锁屏的事都需要信任人协助，
        因此即便是"token 自然过期 → 重新登录" 也走这条信任邮箱授权码路径，
        而不是让用户在客户端静默重新登录绕过锁屏。
        """
        timestamp_str = datetime.now(CN_TZ).strftime("%Y-%m-%d %H:%M")
        subject = f"ZzzSweet 登录态恢复授权码 - {timestamp_str}"
        html = f"""
        <div style="font-family: sans-serif; max-width: 600px; margin: 0 auto;">
            <h2 style="color: #333;">ZzzSweet 登录态恢复授权码</h2>
            <p style="color: #666;">用户：{user_email}</p>
            <p>用户的 ZzzSweet 客户端登录态已失效（可能因为长时间未使用），
            需要您发送以下授权码协助恢复，否则用户无法继续受到锁屏保护。</p>
            <p>请确认是用户本人请求后再提供：</p>
            <div style="background: #f5f5f5; padding: 20px; text-align: center; margin: 20px 0;">
                <span style="font-size: 36px; font-weight: bold; letter-spacing: 8px; color: #333;">{code}</span>
            </div>
            <div style="background: #fff8e1; border-left: 4px solid #ffb300; padding: 12px 16px; margin: 20px 0; border-radius: 4px;">
                <p style="color: #795548; margin: 0; font-size: 14px;">
                    ⚠️ 此码 10 分钟内有效，仅本次登录态恢复请求可用。
                </p>
            </div>
            <p style="color: #666;">恢复后客户端会继续按既定时间执行锁屏，不会绕过 ZzzSweet 的保护。</p>
            <hr style="border: none; border-top: 1px solid #eee; margin: 30px 0;">
            <p style="color: #999; font-size: 12px;">ZzzSweet 睡了么 - 帮助用户养成健康的睡眠习惯</p>
        </div>
        """

        try:
            resend.Emails.send({
                "from": settings.email_from,
                "to": to_email,
                "subject": subject,
                "html": html,
            })
            return True
        except Exception as e:
            print(f"发送登录态恢复授权码邮件失败: {e}")
            return False

    async def send_uninstall_code(
        self,
        to_email: str,
        code: str,
        user_email: str,
    ) -> bool:
        """
        发送"卸载授权码"邮件给信任邮箱

        用户尝试卸载 ZzzSweet 安卓客户端时触发。卸载后定时锁屏会彻底失效，
        因此与解锁密码同样走信任邮箱授权：必须由信任人确认后提供此码才能卸载。
        """
        timestamp_str = datetime.now(CN_TZ).strftime("%Y-%m-%d %H:%M")
        subject = f"ZzzSweet 卸载授权码 - {timestamp_str}"
        html = f"""
        <div style="font-family: sans-serif; max-width: 600px; margin: 0 auto;">
            <h2 style="color: #333;">ZzzSweet 卸载授权码</h2>
            <p style="color: #666;">用户：{user_email}</p>
            <p>有人正在尝试<strong>卸载 {user_email} 的 ZzzSweet 应用</strong>。
            一旦卸载，定时锁屏将彻底失效，无法再保护其作息。</p>
            <p>请确认是用户本人、且已完成今日睡眠目标后再决定是否提供授权码：</p>
            <div style="background: #f5f5f5; padding: 20px; text-align: center; margin: 20px 0;">
                <span style="font-size: 36px; font-weight: bold; letter-spacing: 8px; color: #333;">{code}</span>
            </div>
            <div style="background: #fff8e1; border-left: 4px solid #ffb300; padding: 12px 16px; margin: 20px 0; border-radius: 4px;">
                <p style="color: #795548; margin: 0; font-size: 14px;">
                    ⚠️ 此码 10 分钟内有效，仅本次卸载请求可用。
                    <strong>若非本人、或未经你同意，请勿提供此验证码。</strong>
                </p>
            </div>
            <hr style="border: none; border-top: 1px solid #eee; margin: 30px 0;">
            <p style="color: #999; font-size: 12px;">ZzzSweet 睡了么 - 帮助用户养成健康的睡眠习惯</p>
        </div>
        """

        try:
            resend.Emails.send({
                "from": settings.email_from,
                "to": to_email,
                "subject": subject,
                "html": html,
            })
            return True
        except Exception as e:
            print(f"发送卸载授权码邮件失败: {e}")
            return False

    async def send_welcome_email(self, to_email: str) -> bool:
        """发送欢迎邮件"""
        subject = "欢迎使用 ZzzSweet！"
        html = """
        <div style="font-family: sans-serif; max-width: 600px; margin: 0 auto;">
            <h2 style="color: #333;">欢迎使用 ZzzSweet！</h2>
            <p>感谢您注册 ZzzSweet，我们将帮助您养成健康的睡眠习惯。</p>
            <h3>开始使用</h3>
            <ol style="color: #666;">
                <li>下载并安装 ZzzSweet 客户端</li>
                <li>登录您的账号</li>
                <li>设置锁定时间（例如 23:00 - 07:00）</li>
                <li>每天的解锁密码将自动发送到您设置的信任邮箱</li>
            </ol>
            <p style="color: #666;">祝您有个好睡眠！</p>
            <hr style="border: none; border-top: 1px solid #eee; margin: 30px 0;">
            <p style="color: #999; font-size: 12px;">ZzzSweet 睡了么</p>
        </div>
        """

        try:
            resend.Emails.send({
                "from": settings.email_from,
                "to": to_email,
                "subject": subject,
                "html": html,
            })
            return True
        except Exception as e:
            print(f"发送欢迎邮件失败: {e}")
            return False
