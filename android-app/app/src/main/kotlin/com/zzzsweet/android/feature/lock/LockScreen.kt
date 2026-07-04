package com.zzzsweet.android.feature.lock

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzzsweet.android.feature.diary.PhotoCaptureOverlay
import com.zzzsweet.android.feature.diary.PhotoStrip
import com.zzzsweet.android.ui.theme.LockBackground
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val QUOTES = listOf(
    "今天辛苦了，好好休息 🌙",
    "睡个好觉，明天会更好",
    "放下手机，拥抱梦乡",
    "夜深了，世界和你都该休息了",
)

@Composable
fun LockScreen(
    onUnlocked: () -> Unit,
    viewModel: LockViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showDiary by remember { mutableStateOf(false) }
    var showEmergency by remember { mutableStateOf(false) }

    LaunchedEffect(state.unlocked) {
        if (state.unlocked) onUnlocked()
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Surface(modifier = Modifier.fillMaxSize(), color = LockBackground) {
        if (state.verified) {
            DelaySelector(
                minutesToPeriodEnd = state.minutesToPeriodEnd,
                isTestMode = viewModel.isTestMode,
                onSelect = { viewModel.confirmUnlock(it) },
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(24.dp))
                Clock()
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = remember { QUOTES.random() },
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 14.sp,
                )

                Spacer(modifier = Modifier.weight(1f))

                when {
                    state.blockedSeconds > 0 -> {
                        Text(
                            text = "尝试次数过多，请等待 ${state.blockedSeconds} 秒",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 16.sp,
                        )
                    }
                    else -> {
                        Text(
                            text = "输入信任人邮箱里的 6 位密码",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 14.sp,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        PasswordDots(filled = state.input.length, shakeSignal = state.shakeSignal)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = state.error ?: "",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            modifier = Modifier.height(20.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                NumericKeypad(
                    enabled = !state.verifying && state.blockedSeconds == 0,
                    onDigit = viewModel::onDigit,
                    onDelete = viewModel::onDelete,
                )

                Spacer(modifier = Modifier.weight(1f))

                // 底部操作区
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    BottomAction(
                        text = when {
                            state.resendLimitReached -> "已达上限 (${state.resendUsed}/${state.resendLimit})"
                            state.resendCooldown > 0 -> "重发邮件 (${state.resendCooldown}s)"
                            else -> "重发邮件"
                        },
                        enabled = state.resendCooldown == 0 && !state.resendLimitReached,
                        onClick = { viewModel.resend() },
                    )
                    BottomAction(text = "写日记", onClick = { showDiary = true })
                    BottomAction(text = "紧急通讯", onClick = { showEmergency = true })
                }
                state.resendMessage?.let {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = it, color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                }
            }
        }
    }

        if (showDiary) {
            LockDiaryEditor(
                saving = state.diarySaving,
                saved = state.diarySaved,
                images = state.diaryImages,
                uploading = state.diaryUploading,
                onUploadFile = viewModel::uploadDiaryImage,
                onRemoveImage = viewModel::removeDiaryImage,
                onSave = { viewModel.saveDiary(it) },
                onClose = {
                    showDiary = false
                    viewModel.consumeDiarySaved()
                },
            )
        }

        if (showEmergency) {
            EmergencyDialog(onDismiss = { showEmergency = false })
        }
    }
}

@Composable
private fun Clock() {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(1_000)
        }
    }
    Text(
        text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now),
        color = Color.White,
        fontSize = 64.sp,
        fontWeight = FontWeight.Light,
    )
    Text(
        text = SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(now),
        color = Color.White.copy(alpha = 0.6f),
        fontSize = 14.sp,
    )
}

@Composable
private fun PasswordDots(filled: Int, shakeSignal: Int) {
    val offsetX = remember { Animatable(0f) }
    LaunchedEffect(shakeSignal) {
        if (shakeSignal > 0) {
            repeat(3) {
                offsetX.animateTo(12f, androidx.compose.animation.core.tween(50))
                offsetX.animateTo(-12f, androidx.compose.animation.core.tween(50))
            }
            offsetX.animateTo(0f, androidx.compose.animation.core.tween(50))
        }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.offset { IntOffset(offsetX.value.roundToInt(), 0) },
    ) {
        repeat(6) { index ->
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(
                        if (index < filled) Color.White else Color.White.copy(alpha = 0.25f)
                    ),
            )
        }
    }
}

@Composable
private fun NumericKeypad(
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("", "0", "⌫"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                row.forEach { key ->
                    KeypadButton(
                        label = key,
                        enabled = enabled && key.isNotEmpty(),
                        onClick = {
                            when {
                                key == "⌫" -> onDelete()
                                key.isNotEmpty() -> onDigit(key[0])
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun KeypadButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(
                if (label.isEmpty()) Color.Transparent
                else Color.White.copy(alpha = if (enabled) 0.1f else 0.04f)
            )
            .clickable(enabled = label.isNotEmpty() && enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = if (enabled) 1f else 0.3f),
            fontSize = 28.sp,
            fontWeight = FontWeight.Light,
        )
    }
}

@Composable
private fun BottomAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) {
        Text(
            text = text,
            color = if (enabled) Color.White.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.3f),
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun DelaySelector(
    minutesToPeriodEnd: Long,
    isTestMode: Boolean,
    onSelect: (delayMinutes: Int) -> Unit,
) {
    // 距时段结束 ≤5 分钟或测试模式 → 不显示延迟选项，直接解锁
    LaunchedEffect(Unit) {
        if (isTestMode || minutesToPeriodEnd <= 5) onSelect(0)
    }
    if (isTestMode || minutesToPeriodEnd <= 5) return

    val options = listOf(5, 10, 15, 30).filter { it < minutesToPeriodEnd }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = "✅ 密码正确", color = Color.White, fontSize = 24.sp)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "需要用一会儿手机吗？到时间会重新锁屏",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 14.sp,
        )
        Spacer(modifier = Modifier.height(32.dp))
        options.forEach { minutes ->
            TextButton(
                onClick = { onSelect(minutes) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("使用 $minutes 分钟", color = Color.White, fontSize = 16.sp)
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        Spacer(modifier = Modifier.height(16.dp))
        TextButton(onClick = { onSelect(0) }, modifier = Modifier.fillMaxWidth()) {
            Text("不用了，直接解锁（本时段不再锁）", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
        }
    }
}

/**
 * 锁屏内的全屏写日记编辑器（替代原来挤在锁屏中间的小弹窗）。
 * 仍在 LockScreenActivity 内、同包，受无障碍放行，不破坏锁屏强制力。
 * 支持文字 + 照片；锁屏期间拍照走应用内 CameraX（不开相册，避免成为绕过出口）。
 */
@Composable
private fun LockDiaryEditor(
    saving: Boolean,
    saved: Boolean,
    images: List<String>,
    uploading: Boolean,
    onUploadFile: (File) -> Unit,
    onRemoveImage: (String) -> Unit,
    onSave: (String) -> Unit,
    onClose: () -> Unit,
) {
    var content by remember { mutableStateOf("") }
    var addPhoto by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LockBackground),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "✕",
                    color = Color.White,
                    fontSize = 24.sp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onClose)
                        .padding(8.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text("睡前随记", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(modifier = Modifier.height(16.dp))

            if (saved) {
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    "已保存 ✓",
                    color = Color.White,
                    fontSize = 18.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text("关闭", color = Color.White.copy(alpha = 0.8f))
                }
            } else {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    placeholder = { Text("睡不着？写点什么…", color = Color.White.copy(alpha = 0.4f)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = Color.White,
                        focusedBorderColor = Color.White.copy(alpha = 0.5f),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    ),
                )
                Spacer(modifier = Modifier.height(12.dp))
                PhotoStrip(
                    images = images,
                    uploading = uploading,
                    dark = true,
                    onRemove = onRemoveImage,
                    onAdd = { addPhoto = true },
                )
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = { onSave(content.trim()) },
                    enabled = (content.isNotBlank() || images.isNotEmpty()) && !saving,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (saving) "保存中…" else "保存",
                        color = if ((content.isNotBlank() || images.isNotEmpty()) && !saving)
                            Color.White else Color.White.copy(alpha = 0.3f),
                    )
                }
            }
        }

        // 锁屏期间不开相册（避免相册成为绕过出口），仅应用内 CameraX + 系统相机
        PhotoCaptureOverlay(
            show = addPhoto,
            allowGallery = false,
            onDismiss = { addPhoto = false },
            onFile = { addPhoto = false; onUploadFile(it) },
        )
    }
}

@Composable
private fun EmergencyDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("紧急通讯") },
        text = {
            Column {
                Text("锁屏期间可以打电话、发短信，其他应用不可用。", fontSize = 14.sp)
                Spacer(modifier = Modifier.height(16.dp))
                TextButton(onClick = { openDialer(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text("📞 拨打电话")
                }
                TextButton(onClick = { openSmsApp(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text("✉️ 发送短信")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("返回") }
        },
    )
}

private fun openDialer(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_DIAL).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
        )
    }
}

private fun openSmsApp(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        )
    }
}
