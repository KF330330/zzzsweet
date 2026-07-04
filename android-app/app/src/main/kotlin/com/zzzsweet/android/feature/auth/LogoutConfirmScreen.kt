package com.zzzsweet.android.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzzsweet.android.ui.components.AppTextField
import com.zzzsweet.android.ui.components.ErrorText
import com.zzzsweet.android.ui.components.LoadingButton

/**
 * 退出登录守卫页：开启锁保护时退出登录需信任人邮箱验证码（与 Mac 版一致），
 * 否则用户登出→重新注册即可绕过锁定。验证通过后由 ViewModel 清本地登录态，Screen 导航回登录页。
 */
@Composable
fun LogoutConfirmScreen(
    onCancel: () -> Unit,
    onLoggedOut: () -> Unit,
    viewModel: LogoutViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var code by remember { mutableStateOf("") }

    LaunchedEffect(state.done) {
        if (state.done) onLoggedOut()
    }

    // 验证失败（错误码 / 连错锁定）后自动清空输入框，免去用户手动删除——与锁屏解锁页一致的体验。
    // 以 verifying 的 true→false 边沿判定一次校验结束，未通过即清空（即便两次错误文案相同也生效）。
    var wasVerifying by remember { mutableStateOf(false) }
    LaunchedEffect(state.verifying) {
        if (wasVerifying && !state.verifying && !state.done) code = ""
        wasVerifying = state.verifying
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(48.dp))
            Text(
                "退出登录",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                "退出登录会让定时锁屏失效。为防止一时冲动绕过锁定，需要信任人邮箱里的验证码——" +
                    "请向信任人索取后输入。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))

            if (state.codeSentTo == null) {
                LoadingButton(
                    "发送验证码到信任邮箱",
                    onClick = { viewModel.requestCode() },
                    loading = state.codeSending,
                )
            } else {
                Text(
                    "验证码已发送至 ${state.codeSentTo}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AppTextField(
                    value = code,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) code = it },
                    label = "6 位验证码",
                    keyboardType = KeyboardType.Number,
                )
                if (state.blockedSeconds > 0) {
                    Text(
                        "错误次数过多，请 ${state.blockedSeconds} 秒后重试",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                LoadingButton(
                    "验证并退出",
                    onClick = { viewModel.verify(code) },
                    loading = state.verifying,
                    enabled = code.length == 6 && state.blockedSeconds == 0,
                )
                TextButton(onClick = { viewModel.requestCode() }, enabled = !state.codeSending) {
                    Text("重新发送验证码")
                }
            }

            ErrorText(state.error)

            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onCancel) { Text("返回") }
        }
    }
}
