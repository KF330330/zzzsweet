package com.zzzsweet.android.feature.settings

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzzsweet.android.R
import com.zzzsweet.android.core.network.dto.SettingsData
import com.zzzsweet.android.lockcore.LockScheduleCalculator
import com.zzzsweet.android.ui.components.AppTextField
import com.zzzsweet.android.ui.components.ErrorText
import com.zzzsweet.android.ui.components.LoadingButton
import com.zzzsweet.android.update.ApkInstaller
import com.zzzsweet.android.update.VersionInfo
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ===== 夜色配色（显式 Color，不跟随系统明暗，取自 design/home-mockup/index.html） =====
private val NightTop = Color(0xFF2A2556)
private val NightMid = Color(0xFF1A1740)
private val NightBottom = Color(0xFF0C0A1E)
private val HeroTop = Color(0xFF4A3F93)
private val HeroBottom = Color(0xFF2C2563)
private val Gold = Color(0xFFF5C451)
private val Purple = Color(0xFF8B7BFF)
private val RedAccent = Color(0xFFF87171)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextDim = Color(0x9EFFFFFF)
private val TextFaint = Color(0x6BFFFFFF)
private val CardFill = Color(0x0BFFFFFF)
private val CardStroke = Color(0x14FFFFFF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onLoggedOut: () -> Unit,
    onGoLogoutConfirm: () -> Unit,
    onGoDiary: () -> Unit,
    onGoPermissions: () -> Unit,
    onTestLock: () -> Unit,
    permissionHealthy: Boolean,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    var editingTime by remember { mutableStateOf(false) }
    var editingEmail by remember { mutableStateOf(false) }

    // 夜色页：状态栏/导航栏图标改浅色；离开本页还原（只锁本页，不动登录/权限/日记）
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as Activity).window
        val controller = WindowInsetsControllerCompat(window, view)
        val prevLightStatus = controller.isAppearanceLightStatusBars
        val prevLightNav = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        onDispose {
            controller.isAppearanceLightStatusBars = prevLightStatus
            controller.isAppearanceLightNavigationBars = prevLightNav
        }
    }

    // 倒计时刷新源（30s 一刷，分钟粒度足够）
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }

    LaunchedEffect(state.loggedOut) {
        if (state.loggedOut) onLoggedOut()
    }
    LaunchedEffect(state.saveSuccess) {
        if (state.saveSuccess) {
            editingTime = false
            editingEmail = false
            snackbar.showSnackbar("已保存")
            viewModel.consumeSaveSuccess()
        }
    }
    // 信任邮箱"双验证码"流程：新邮箱验证通过才算保存完成，此时才关弹窗
    LaunchedEffect(state.emailChangeSuccess) {
        if (state.emailChangeSuccess) {
            editingEmail = false
            viewModel.resetEmailFlow()
            snackbar.showSnackbar("信任邮箱已更新")
        }
    }
    // 弹窗外的保存失败（如断网拨开关）用 Snackbar 提示；弹窗打开时错误已在弹窗内展示
    LaunchedEffect(state.error) {
        state.error?.let {
            if (!editingTime && !editingEmail) snackbar.showSnackbar(it)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(NightTop, NightMid, NightBottom))),
    ) {
        StarField(Modifier.fillMaxSize())
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            val settings = state.settings
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Header()
                Subtitle()

                // ===== 条件横幅（条件/动作不变，仅夜色化）=====
                if (state.offline) {
                    WarnCard(accent = RedAccent) {
                        Text(
                            "⚠️ 网络连接失败，当前显示本地缓存的设置，修改设置需联网",
                            color = Color(0xF2FFFFFF),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }

                DarkErrorText(state.error)

                UpdateBanner(
                    update = state.update,
                    onStart = viewModel::startUpdate,
                    onCancel = viewModel::cancelUpdate,
                    onAllowInstallGuard = viewModel::allowInstallGuard,
                    onNeedsPerm = { apk, info -> viewModel.onNeedsUnknownSources(apk, info) },
                )

                if (!permissionHealthy) {
                    WarnCard(accent = Gold, onClick = onGoPermissions) {
                        Text("⚠️ 部分权限未开启", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text("锁屏可能不生效，点击去检查", color = TextDim, fontSize = 13.sp)
                    }
                }

                // ===== Hero：锁屏时段 =====
                HeroCard(
                    settings = settings,
                    now = now,
                    onClick = { if (settings != null) editingTime = true },
                )

                // ===== 定时锁屏 开关 =====
                LockToggleCard(
                    checked = settings?.enabled == true,
                    enabled = settings != null && !settings.trustedEmail.isNullOrBlank() && !state.loading,
                    onCheckedChange = { viewModel.updateSettings(enabled = it) },
                )

                // ===== 信任人邮箱（只读展示，点击走验证码弹窗）=====
                TrustedEmailCard(
                    email = settings?.trustedEmail,
                    onClick = { if (settings != null) editingEmail = true },
                )

                // ===== 三/四行入口 =====
                MenuCard(
                    onTestLock = onTestLock,
                    onGoDiary = onGoDiary,
                    onGoPermissions = onGoPermissions,
                    onUninstall = {
                        context.startActivity(
                            android.content.Intent(
                                context,
                                com.zzzsweet.android.feature.uninstall.UninstallGuardActivity::class.java,
                            ).putExtra(
                                com.zzzsweet.android.feature.uninstall.UninstallGuardActivity.EXTRA_FROM_APP,
                                true,
                            ),
                        )
                    },
                    onLogout = {
                        // 开启锁保护（已启用 + 已设信任邮箱）时，退出登录需信任人验证码，
                        // 否则用户登出→重新注册即可绕过锁定；未开启锁保护则直接登出。
                        val s = settings
                        if (s != null && s.enabled && !s.trustedEmail.isNullOrBlank()) {
                            onGoLogoutConfirm()
                        } else {
                            viewModel.logout()
                        }
                    },
                )

                // ===== 底部鼓励横幅 =====
                EncouragementBanner()

                Spacer(Modifier.height(4.dp))
            }
        }
    }

    if (editingTime && state.settings != null) {
        TimeRangeDialog(
            initialStart = state.settings!!.lockStartTime,
            initialEnd = state.settings!!.lockEndTime,
            needsCode = viewModel.needsCodeForTimeChange(),
            state = state,
            onRequestCode = { viewModel.requestCode() },
            onSave = { start, end, code ->
                // 不立即关弹窗：保存成功（saveSuccess）才关，失败时弹窗内显示错误
                viewModel.updateSettings(lockStartTime = start, lockEndTime = end, verificationCode = code)
            },
            onDismiss = {
                editingTime = false
                viewModel.dismissCodeInput()
                viewModel.clearError()
            },
        )
    }

    if (editingEmail && state.settings != null) {
        TrustedEmailDialog(
            current = state.settings!!.trustedEmail,
            state = state,
            // targetEmail=null → 发到当前信任邮箱（授权步）；非 null → 发到新邮箱（确认步）
            onRequestCode = { targetEmail -> viewModel.requestCode(targetEmail = targetEmail) },
            onResetCode = { viewModel.dismissCodeInput() },
            onAuthorizeVerify = { code -> viewModel.verifyEmailAuthorize(code) },
            onConfirm = { email, code -> viewModel.confirmEmailChange(email, code) },
            onDismiss = {
                editingEmail = false
                viewModel.resetEmailFlow()
            },
        )
    }
}

// ============================== 视觉组件 ==============================

@Composable
private fun Header() {
    Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp)) {
        Text(
            "睡香香",
            modifier = Modifier.align(Alignment.Center),
            color = TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
        )
        Box(
            modifier = Modifier.align(Alignment.CenterEnd).size(46.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.matchParentSize().background(
                    Brush.radialGradient(listOf(Color(0x40F5C451), Color(0x00F5C451))),
                ),
            )
            Image(
                painterResource(R.drawable.ic_home_moon),
                contentDescription = null,
                modifier = Modifier.size(38.dp),
            )
        }
    }
}

@Composable
private fun Subtitle() {
    Text(
        "规律作息，好好睡觉 ✨",
        color = TextDim,
        fontSize = 15.sp,
        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
    )
}

@Composable
private fun NightCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardFill)
            .border(1.dp, CardStroke, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        content = content,
    )
}

@Composable
private fun WarnCard(
    accent: Color,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun DarkErrorText(message: String?) {
    if (message != null) {
        Text(message, color = RedAccent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

@Composable
private fun UpdateBanner(
    update: UpdateUiState,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onAllowInstallGuard: () -> Unit,
    onNeedsPerm: (apk: File, info: VersionInfo.AndroidVersion) -> Unit,
) {
    val context = LocalContext.current

    fun doInstall(apk: File, info: VersionInfo.AndroidVersion) {
        if (ApkInstaller.canInstall(context)) {
            onAllowInstallGuard()
            runCatching { ApkInstaller.install(context, apk) }
        } else {
            onNeedsPerm(apk, info)
        }
    }

    // 从"允许安装未知应用"设置页返回 → 已授权则直接继续安装
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        (update as? UpdateUiState.NeedsUnknownSources)?.let { u ->
            if (ApkInstaller.canInstall(context)) {
                onAllowInstallGuard()
                runCatching { ApkInstaller.install(context, u.apk) }
            }
        }
    }

    when (update) {
        is UpdateUiState.Available -> NightCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "发现新版本 ${update.info.versionName ?: ""}",
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onStart) { Text("立即更新", color = Gold) }
            }
        }

        is UpdateUiState.Downloading -> NightCard {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (update.indeterminate) "正在下载…" else "正在下载 ${update.percent}%",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onCancel) { Text("取消", color = TextDim) }
                }
                Spacer(Modifier.height(8.dp))
                if (update.indeterminate) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = Gold,
                        trackColor = Color(0x33FFFFFF),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { update.percent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = Gold,
                        trackColor = Color(0x33FFFFFF),
                    )
                }
            }
        }

        is UpdateUiState.ReadyToInstall -> NightCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "下载完成，点击安装",
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { doInstall(update.apk, update.info) }) { Text("安装", color = Gold) }
            }
        }

        is UpdateUiState.NeedsUnknownSources -> NightCard {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("允许安装未知应用", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "为完成应用内更新，请在系统设置里允许「睡香香」安装应用，开启后返回点「安装」。",
                    color = TextDim,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        runCatching { permLauncher.launch(ApkInstaller.unknownSourcesSettingsIntent(context)) }
                    }) { Text("去设置", color = Gold) }
                    TextButton(onClick = { doInstall(update.apk, update.info) }) { Text("安装", color = TextDim) }
                }
            }
        }

        is UpdateUiState.DeferredUntilUnlock -> NightCard {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("快到锁屏时段了", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "为不打断锁屏，本次更新将在锁屏结束后再提醒你。",
                    color = TextDim,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
            }
        }

        is UpdateUiState.Error -> NightCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "更新失败：${update.message}",
                    color = RedAccent,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onStart) { Text("重试", color = Gold) }
            }
        }

        UpdateUiState.Idle -> Unit
    }
}

private fun purpleChip() = Brush.linearGradient(listOf(Color(0x528B7BFF), Color(0x2E5A4BBE)))
private fun greenChip() = Brush.linearGradient(listOf(Color(0x4D34D399), Color(0x2914785A)))
private fun redChip() = Brush.linearGradient(listOf(Color(0x4DF87171), Color(0x29962828)))

@Composable
private fun IconChip(painter: Painter, bg: Brush, size: Dp = 46.dp, iconSize: Dp = 24.dp) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier.size(size).clip(shape).background(bg).border(1.dp, Color(0x1AFFFFFF), shape),
        contentAlignment = Alignment.Center,
    ) {
        Image(painter, contentDescription = null, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun HeroCard(settings: SettingsData?, now: Long, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(HeroTop, HeroBottom)))
            .border(1.dp, Color(0x1FFFFFFF), shape)
            .clickable(onClick = onClick),
    ) {
        NightScene(Modifier.matchParentSize())
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ClockMoonEmblem(Modifier.size(74.dp))
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("锁屏时段", color = Color(0xE6FFFFFF), fontSize = 15.sp)
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = settings?.let { "${it.lockStartTime} – ${it.lockEndTime}" } ?: "--:-- – --:--",
                            color = Gold,
                            fontSize = 29.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Image(
                            painterResource(R.drawable.ic_home_edit_pencil),
                            contentDescription = "可编辑",
                            modifier = Modifier.padding(start = 5.dp, top = 2.dp).size(12.dp),
                            alpha = 0.5f,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x1AFFFFFF)))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painterResource(R.drawable.ic_home_moon),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(countdownText(settings, now), color = Color(0xB8FFFFFF), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun LockToggleCard(checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    NightCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconChip(painter = painterResource(R.drawable.ic_home_shield_lock), bg = purpleChip())
            Spacer(Modifier.width(15.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("定时锁屏", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Text(
                    "开启后，将在设定的时间自动强制锁屏，帮助您远离干扰",
                    color = TextDim,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Gold,
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = Color(0x33FFFFFF),
                    uncheckedBorderColor = Color.Transparent,
                    disabledCheckedThumbColor = Color.White,
                    disabledCheckedTrackColor = Gold.copy(alpha = 0.4f),
                    disabledCheckedBorderColor = Color.Transparent,
                    disabledUncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                    disabledUncheckedTrackColor = Color(0x1FFFFFFF),
                    disabledUncheckedBorderColor = Color.Transparent,
                ),
            )
        }
    }
}

@Composable
private fun TrustedEmailCard(email: String?, onClick: () -> Unit) {
    val hasEmail = !email.isNullOrBlank()
    NightCard(onClick = onClick) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconChip(painter = painterResource(R.drawable.ic_home_envelope), bg = purpleChip())
                Spacer(Modifier.width(15.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("信任人邮箱", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                    Text("解锁码将发送到该邮箱", color = TextDim, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            val fieldShape = RoundedCornerShape(14.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(Color(0x40000000))
                    .border(1.dp, Color(0x1AFFFFFF), fieldShape)
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (hasEmail) email!! else "未设置（必须设置后才能启用锁屏）",
                    color = if (hasEmail) Color(0xEBFFFFFF) else TextFaint,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                if (hasEmail) {
                    Image(
                        painterResource(R.drawable.ic_home_check_circle),
                        contentDescription = "已设置",
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "当您需要临时解锁时，可使用邮箱中的解锁码恢复使用。",
                color = TextFaint,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun MenuCard(
    onTestLock: () -> Unit,
    onGoDiary: () -> Unit,
    onGoPermissions: () -> Unit,
    onUninstall: () -> Unit,
    onLogout: () -> Unit,
) {
    NightCard {
        MenuRow(painterResource(R.drawable.ic_home_flask), purpleChip(), "测试锁屏", "立即进入锁屏状态，测试效果", TextPrimary, onTestLock)
        MenuDivider()
        MenuRow(painterResource(R.drawable.ic_home_book), purpleChip(), "我的日记", "翻看你在锁屏时写下的日记", TextPrimary, onGoDiary)
        MenuDivider()
        MenuRow(painterResource(R.drawable.ic_home_shield_check), greenChip(), "权限设置", "管理必要权限，确保锁屏功能正常", TextPrimary, onGoPermissions)
        MenuDivider()
        MenuRow(painterResource(R.drawable.ic_home_shield_lock), purpleChip(), "卸载应用", "卸载需信任人邮箱验证码", TextPrimary, onUninstall)
        MenuDivider()
        MenuRow(painterResource(R.drawable.ic_home_logout), redChip(), "退出登录", "退出当前账号", RedAccent, onLogout)
    }
}

@Composable
private fun MenuDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(Color(0x0FFFFFFFF)))
}

@Composable
private fun MenuRow(
    painter: Painter,
    chipBg: Brush,
    title: String,
    subtitle: String,
    titleColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconChip(painter = painter, bg = chipBg, size = 42.dp, iconSize = 22.dp)
        Spacer(Modifier.width(15.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = titleColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = TextDim, fontSize = 12.sp)
        }
        Image(
            painterResource(R.drawable.ic_home_chevron),
            contentDescription = null,
            modifier = Modifier.size(width = 9.dp, height = 16.dp),
        )
    }
}

@Composable
private fun EncouragementBanner() {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0x8C3C3278), Color(0x8C282155))))
            .border(1.dp, Color(0x14FFFFFF), shape),
    ) {
        SleepingBear(
            Modifier.align(Alignment.BottomEnd).padding(end = 6.dp).size(width = 132.dp, height = 80.dp),
        )
        Column(modifier = Modifier.fillMaxWidth(0.7f).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painterResource(R.drawable.ic_home_moon),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("今晚，好好睡一觉", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(6.dp))
            Text("明天的你，会感谢现在休息的自己 💜", color = TextDim, fontSize = 12.sp, lineHeight = 18.sp)
        }
        Text("z", color = Color(0x8CFFFFFF), fontSize = 11.sp, modifier = Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = 38.dp))
        Text("Z", color = Color(0xB3FFFFFF), fontSize = 14.sp, modifier = Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 24.dp))
    }
}

// ============================== 倒计时 ==============================

private fun countdownText(s: SettingsData?, now: Long): String = when {
    s == null -> "加载中…"
    !s.enabled -> "定时锁屏未开启"
    LockScheduleCalculator.isInPeriod(now, s.lockStartTime, s.lockEndTime) -> {
        val m = LockScheduleCalculator.minutesUntilPeriodEnd(now, s.lockStartTime, s.lockEndTime)
        "锁屏进行中 · 还剩 ${m / 60} 小时 ${m % 60} 分"
    }
    else -> {
        val m = (LockScheduleCalculator.nextLockStart(now, s.lockStartTime, s.lockEndTime) - now) / 60_000
        "距下次锁屏还有 ${m / 60} 小时 ${m % 60} 分"
    }
}

// ============================== Canvas 插画 ==============================

@Composable
private fun StarField(modifier: Modifier = Modifier) {
    val stars = remember {
        listOf(
            Triple(0.10f, 0.05f, 1.2f), Triple(0.31f, 0.03f, 1.6f), Triple(0.54f, 0.06f, 1.0f),
            Triple(0.77f, 0.10f, 1.3f), Triple(0.91f, 0.05f, 1.7f), Triple(0.18f, 0.13f, 1.1f),
            Triple(0.64f, 0.15f, 1.4f), Triple(0.85f, 0.18f, 1.0f), Triple(0.08f, 0.22f, 1.3f),
            Triple(0.46f, 0.10f, 1.0f), Triple(0.38f, 0.20f, 1.2f), Triple(0.93f, 0.27f, 1.1f),
            Triple(0.05f, 0.32f, 1.0f), Triple(0.23f, 0.08f, 1.0f), Triple(0.70f, 0.04f, 1.1f),
        )
    }
    Canvas(modifier) {
        stars.forEach { (fx, fy, r) ->
            drawCircle(
                color = Color.White.copy(alpha = 0.55f),
                radius = r.dp.toPx(),
                center = Offset(fx * size.width, fy * size.height),
            )
        }
    }
}

private fun DrawScope.drawCrescent(center: Offset, r: Float, color: Color) {
    val outer = Path().apply { addOval(Rect(center.x - r, center.y - r, center.x + r, center.y + r)) }
    val cutC = Offset(center.x + r * 0.42f, center.y - r * 0.26f)
    val cr = r * 0.94f
    val cut = Path().apply { addOval(Rect(cutC.x - cr, cutC.y - cr, cutC.x + cr, cutC.y + cr)) }
    val crescent = Path().apply { op(outer, cut, PathOperation.Difference) }
    drawPath(crescent, color)
}

@Composable
private fun ClockMoonEmblem(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val d = size.minDimension
        val c = Offset(size.width / 2f, size.height / 2f)
        val ringR = d * 0.46f
        // 外圈
        drawCircle(color = Purple, radius = ringR, center = c, style = Stroke(width = d * 0.035f))
        // 表盘
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0xFF2A2658), Color(0xFF15122E)), center = c, radius = ringR),
            radius = ringR * 0.88f,
            center = c,
        )
        // 刻度
        for (i in 0 until 8) {
            val a = PI / 4.0 * i
            val co = cos(a)
            val si = sin(a)
            val rOut = ringR * 0.82f
            val rIn = ringR * 0.70f
            drawLine(
                color = Color(0xCCB9B0EF),
                start = Offset((c.x + co * rIn).toFloat(), (c.y + si * rIn).toFloat()),
                end = Offset((c.x + co * rOut).toFloat(), (c.y + si * rOut).toFloat()),
                strokeWidth = d * 0.022f,
                cap = StrokeCap.Round,
            )
        }
        // 中心月亮
        drawCrescent(Offset(c.x + d * 0.03f, c.y), d * 0.19f, Gold)
        // 闪光
        val sp = Offset(c.x + d * 0.16f, c.y - d * 0.16f)
        val s = d * 0.07f
        val star = Path().apply {
            moveTo(sp.x, sp.y - s)
            lineTo(sp.x + s * 0.3f, sp.y - s * 0.3f)
            lineTo(sp.x + s, sp.y)
            lineTo(sp.x + s * 0.3f, sp.y + s * 0.3f)
            lineTo(sp.x, sp.y + s)
            lineTo(sp.x - s * 0.3f, sp.y + s * 0.3f)
            lineTo(sp.x - s, sp.y)
            lineTo(sp.x - s * 0.3f, sp.y - s * 0.3f)
            close()
        }
        drawPath(star, Color(0xFFFFF3C8))
    }
}

@Composable
private fun NightScene(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        // 场景只画在卡片右侧 ~46%，左侧留给文字
        val left = w * 0.54f
        val sw = w - left
        fun sx(fx: Float) = left + sw * fx
        // 远山
        val m1 = Path().apply {
            moveTo(sx(0f), h * 0.55f); lineTo(sx(0.22f), h * 0.40f); lineTo(sx(0.45f), h * 0.55f)
            lineTo(sx(0.68f), h * 0.36f); lineTo(sx(1f), h * 0.55f); lineTo(w, h); lineTo(left, h); close()
        }
        drawPath(m1, Color(0xFF3A3170))
        val m2 = Path().apply {
            moveTo(sx(0f), h * 0.68f); lineTo(sx(0.28f), h * 0.55f); lineTo(sx(0.54f), h * 0.66f)
            lineTo(sx(0.80f), h * 0.52f); lineTo(sx(1f), h * 0.64f); lineTo(w, h); lineTo(left, h); close()
        }
        drawPath(m2, Color(0xFF2B2456))
        // 湖面
        drawRect(Color(0xFF241F4D), topLeft = Offset(left, h * 0.74f), size = Size(sw, h * 0.26f))
        val rip = Color(0x805B54A0)
        drawLine(rip, Offset(sx(0.12f), h * 0.80f), Offset(sx(0.42f), h * 0.80f), 1.2f)
        drawLine(rip, Offset(sx(0.52f), h * 0.86f), Offset(sx(0.86f), h * 0.86f), 1.2f)
        drawLine(rip, Offset(sx(0.20f), h * 0.92f), Offset(sx(0.58f), h * 0.92f), 1.2f)
        // 小屋
        val hx = sx(0.62f)
        val hy = h * 0.54f
        val hw = sw * 0.22f
        val hh = h * 0.15f
        drawRect(Color(0xFF1C1838), topLeft = Offset(hx, hy), size = Size(hw, hh))
        val roof = Path().apply {
            moveTo(hx - hw * 0.15f, hy); lineTo(hx + hw * 0.5f, hy - hh * 0.5f); lineTo(hx + hw * 1.15f, hy); close()
        }
        drawPath(roof, Color(0xFF2A244E))
        drawRect(Color(0xFFFFD479), topLeft = Offset(hx + hw * 0.18f, hy + hh * 0.30f), size = Size(hw * 0.22f, hh * 0.34f))
        drawRect(Color(0xFFFFD479), topLeft = Offset(hx + hw * 0.58f, hy + hh * 0.30f), size = Size(hw * 0.22f, hh * 0.34f))
        // 星
        drawCircle(Color.White, 1.2f, Offset(sx(0.30f), h * 0.18f))
        drawCircle(Color.White, 1.0f, Offset(sx(0.62f), h * 0.12f))
        drawCircle(Color.White, 1.3f, Offset(sx(0.88f), h * 0.24f))
        // 左侧渐隐，融入卡片、不压文字
        val fadeW = sw * 0.7f
        drawRect(
            brush = Brush.horizontalGradient(listOf(HeroBottom, Color.Transparent), startX = left, endX = left + fadeW),
            topLeft = Offset(left, 0f),
            size = Size(fadeW, h),
        )
    }
}

@Composable
private fun SleepingBear(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // 枕头
        drawOval(Color(0xFF4A4488), topLeft = Offset(w * 0.02f, h * 0.72f), size = Size(w * 0.96f, h * 0.26f))
        // 身体
        drawOval(Color(0xFF8B7BD8), topLeft = Offset(w * 0.22f, h * 0.42f), size = Size(w * 0.56f, h * 0.46f))
        // 耳朵
        val earR = w * 0.09f
        drawCircle(Color(0xFF8B7BD8), earR, Offset(w * 0.34f, h * 0.40f))
        drawCircle(Color(0xFF8B7BD8), earR, Offset(w * 0.66f, h * 0.40f))
        drawCircle(Color(0xFFA99BEA), earR * 0.5f, Offset(w * 0.34f, h * 0.40f))
        drawCircle(Color(0xFFA99BEA), earR * 0.5f, Offset(w * 0.66f, h * 0.40f))
        // 脸
        drawOval(Color(0xFF9B8BE4), topLeft = Offset(w * 0.30f, h * 0.40f), size = Size(w * 0.40f, h * 0.42f))
        // 闭眼
        val eyeColor = Color(0xFF3A2F6B)
        drawArc(
            eyeColor, 20f, 100f, false,
            topLeft = Offset(w * 0.37f, h * 0.50f), size = Size(w * 0.09f, h * 0.10f),
            style = Stroke(width = w * 0.013f, cap = StrokeCap.Round),
        )
        drawArc(
            eyeColor, 20f, 100f, false,
            topLeft = Offset(w * 0.54f, h * 0.50f), size = Size(w * 0.09f, h * 0.10f),
            style = Stroke(width = w * 0.013f, cap = StrokeCap.Round),
        )
        // 鼻子
        drawOval(eyeColor, topLeft = Offset(w * 0.47f, h * 0.60f), size = Size(w * 0.06f, h * 0.05f))
        // 腮红
        drawCircle(Color(0x80FF9EC4), w * 0.035f, Offset(w * 0.37f, h * 0.63f))
        drawCircle(Color(0x80FF9EC4), w * 0.035f, Offset(w * 0.63f, h * 0.63f))
    }
}

// ============================== 弹窗（业务逻辑保留，未改动）==============================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeRangeDialog(
    initialStart: String,
    initialEnd: String,
    needsCode: Boolean,
    state: SettingsUiState,
    onRequestCode: () -> Unit,
    onSave: (start: String, end: String, code: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val (startH, startM) = initialStart.split(":").map { it.toInt() }
    val (endH, endM) = initialEnd.split(":").map { it.toInt() }
    val startState = rememberTimePickerState(initialHour = startH, initialMinute = startM, is24Hour = true)
    val endState = rememberTimePickerState(initialHour = endH, initialMinute = endM, is24Hour = true)
    var code by remember { mutableStateOf("") }

    fun fmt(h: Int, m: Int) = "%02d:%02d".format(h, m)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("锁屏时段") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("开始时间", style = MaterialTheme.typography.labelLarge)
                TimeInput(state = startState)
                Text("结束时间", style = MaterialTheme.typography.labelLarge)
                TimeInput(state = endState)
                if (needsCode) {
                    Spacer(modifier = Modifier.height(8.dp))
                    if (state.codeSentTo == null) {
                        Text(
                            "修改锁屏时段需要信任人验证码",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LoadingButton("发送验证码到信任邮箱", onRequestCode, loading = state.codeSending)
                    } else {
                        Text("验证码已发送至 ${state.codeSentTo}", style = MaterialTheme.typography.bodySmall)
                        AppTextField(
                            code,
                            { if (it.length <= 6 && it.all(Char::isDigit)) code = it },
                            "6 位验证码",
                            keyboardType = KeyboardType.Number,
                        )
                    }
                }
                ErrorText(state.error)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        fmt(startState.hour, startState.minute),
                        fmt(endState.hour, endState.minute),
                        code.takeIf { it.length == 6 },
                    )
                },
                enabled = (!needsCode || code.length == 6) && !state.loading,
            ) { Text(if (state.loading) "保存中…" else "保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * 信任人邮箱「双验证码」弹窗（对齐 Mac/Electron 逻辑）：
 * - 首次设置（current 为空）：单步，给新邮箱发码 → 保存。
 * - 修改已有邮箱：① 授权步——给「当前信任邮箱」发码并验证，拿到修改权限；
 *   ② 确认步——编辑新邮箱、给「新邮箱」发码并验证后保存。
 *   这样别人即便临锁屏前想偷改也必须先拿到当前信任人邮箱的验证码，改不动。
 */
@Composable
private fun TrustedEmailDialog(
    current: String?,
    state: SettingsUiState,
    onRequestCode: (targetEmail: String?) -> Unit,
    onResetCode: () -> Unit,
    onAuthorizeVerify: (code: String) -> Unit,
    onConfirm: (email: String, code: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val isFirstTime = current.isNullOrBlank()
    // 授权步：已有邮箱且尚未通过旧邮箱验证
    val authorizePhase = !isFirstTime && !state.emailAuthorized

    var email by remember { mutableStateOf(current ?: "") }
    var code by remember { mutableStateOf("") }
    // 发码状态变化（切步 / 重新发码 / 作废）时清空本地验证码输入
    LaunchedEffect(state.codeSentTo) { code = "" }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (authorizePhase) "验证身份" else "信任人邮箱") },
        text = {
            Column {
                if (authorizePhase) {
                    Text(
                        "为防止他人临锁屏前偷改邮箱，修改前需先验证「当前信任邮箱」。" +
                            "验证码会发送到当前信任邮箱（$current），请向信任人索取。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (state.codeSentTo == null) {
                        LoadingButton(
                            "发送验证码到当前邮箱",
                            { onRequestCode(null) },
                            loading = state.codeSending,
                        )
                    } else {
                        Text("验证码已发送至 ${state.codeSentTo}", style = MaterialTheme.typography.bodySmall)
                        AppTextField(
                            code,
                            { if (it.length <= 6 && it.all(Char::isDigit)) code = it },
                            "6 位验证码",
                            keyboardType = KeyboardType.Number,
                        )
                    }
                } else {
                    Text(
                        if (isFirstTime)
                            "解锁密码会发送到这个邮箱。请填写你信任的人（家人/朋友）的邮箱，而不是你自己的。"
                        else
                            "身份已验证，请输入新的信任人邮箱，并完成新邮箱验证后保存。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    AppTextField(
                        email,
                        {
                            email = it
                            // 已发码后又改邮箱 → 作废旧码，强制对新地址重新发码，避免地址与码不匹配
                            if (state.codeSentTo != null) onResetCode()
                        },
                        "信任人邮箱",
                        keyboardType = KeyboardType.Email,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (state.codeSentTo == null) {
                        LoadingButton(
                            "发送验证码到新邮箱",
                            { onRequestCode(email.trim()) },
                            loading = state.codeSending,
                            enabled = email.isNotBlank(),
                        )
                    } else {
                        Text("验证码已发送至 ${state.codeSentTo}", style = MaterialTheme.typography.bodySmall)
                        AppTextField(
                            code,
                            { if (it.length <= 6 && it.all(Char::isDigit)) code = it },
                            "6 位验证码",
                            keyboardType = KeyboardType.Number,
                        )
                    }
                }
                ErrorText(state.error)
            }
        },
        confirmButton = {
            if (authorizePhase) {
                TextButton(
                    onClick = { onAuthorizeVerify(code) },
                    enabled = state.codeSentTo != null && code.length == 6 && !state.loading,
                ) { Text(if (state.loading) "验证中…" else "验证") }
            } else {
                TextButton(
                    onClick = { onConfirm(email.trim(), code) },
                    enabled = state.codeSentTo != null && email.isNotBlank() && code.length == 6 && !state.loading,
                ) { Text(if (state.loading) "保存中…" else "保存") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
