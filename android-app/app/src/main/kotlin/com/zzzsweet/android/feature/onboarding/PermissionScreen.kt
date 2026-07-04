package com.zzzsweet.android.feature.onboarding

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PermissionViewModel @Inject constructor(
    val checker: PermissionChecker,
) : ViewModel()

/**
 * 权限设置页：锁屏可靠运行所需权限的检查清单。
 * 从系统设置页返回时（ON_RESUME）自动刷新状态。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionScreen(
    onBack: () -> Unit,
    viewModel: PermissionViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val checker = viewModel.checker
    var status by remember { mutableStateOf(checker.check()) }

    // 从设置页回来时刷新
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) status = checker.check()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { status = checker.check() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("权限设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "以下权限缺一不可，否则到点锁屏可能不生效：",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            PermissionItem(
                title = "通知权限",
                description = "显示调度状态和密码发送失败提醒",
                granted = status.notification,
                onFix = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
            )
            PermissionItem(
                title = "无障碍服务",
                description = "锁屏防绕过的核心：监控前台应用，放行电话/短信，其余拉回锁屏",
                granted = status.accessibility,
                onFix = {
                    runCatching { context.startActivity(checker.accessibilitySettingsIntent()) }
                },
            )
            PermissionItem(
                title = "精确闹钟",
                description = "保证到点准时锁屏",
                granted = status.exactAlarm,
                onFix = {
                    checker.exactAlarmSettingsIntent()?.let {
                        runCatching { context.startActivity(it) }
                    }
                },
            )
            PermissionItem(
                title = "忽略电池优化",
                description = "防止系统休眠时杀掉调度服务",
                granted = status.batteryOptimizationIgnored,
                onFix = {
                    runCatching { context.startActivity(checker.batteryOptimizationIntent()) }
                },
            )
            PermissionItem(
                title = "卸载防护（推荐）",
                description = "开启「设备管理器」后，卸载本应用需先停用它并通过信任人邮箱验证码，防止一时冲动卸载。不开启则卸载防护不生效，但不影响锁屏。",
                granted = status.uninstallProtection,
                onFix = {
                    runCatching { context.startActivity(checker.deviceAdminActivateIntent()) }
                },
            )

            // 厂商自启动（无法检测状态，仅引导）
            Card {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("自启动权限（国产手机必开）", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "小米/华为/荣耀/OPPO/vivo 等手机需在系统设置中允许「睡香香」自启动，否则后台会被杀。" +
                            "若没能直达自启动页，会打开应用详情页——此时请在系统设置顶部搜索框搜索「自启动 / 启动管理 / 自动启动」找到本应用并允许。" +
                            "不开启自启动，手机重启后需手动打开本应用一次才会恢复锁屏。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val autoStart = remember { checker.resolveAutoStartTarget() }
                    TextButton(onClick = {
                        // 厂商页可能 resolve 成功但被签名权限拦截（SecurityException），失败兜底跳应用详情页
                        val launched = runCatching { context.startActivity(autoStart.intent) }.isSuccess
                        if (!launched) {
                            runCatching { context.startActivity(checker.appDetailsIntent()) }
                        }
                        // 没命中厂商自启动页（或直跳失败而降级）时，明确引导用户去搜索
                        if (!autoStart.isVendorPage || !launched) {
                            Toast.makeText(
                                context,
                                "未能直达自启动页，请在系统设置里搜索「自启动 / 启动管理」，允许「睡香香」自启动",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }) { Text("去设置") }
                }
            }
        }
    }
}

@Composable
private fun PermissionItem(
    title: String,
    description: String,
    granted: Boolean,
    onFix: () -> Unit,
) {
    Card {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (granted) "✅" else "❌",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!granted) {
                TextButton(onClick = onFix) { Text("去开启") }
            }
        }
    }
}
