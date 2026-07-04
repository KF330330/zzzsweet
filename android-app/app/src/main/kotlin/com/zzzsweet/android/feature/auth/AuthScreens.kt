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

@Composable
private fun AuthScaffold(
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = "🌙", style = MaterialTheme.typography.displayMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = title, style = MaterialTheme.typography.headlineMedium)
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(32.dp))
        content()
    }
}

@Composable
fun LoginScreen(
    onLoggedIn: () -> Unit,
    onGoRegister: () -> Unit,
    onGoForgotPassword: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    LaunchedEffect(state.loggedIn) {
        if (state.loggedIn) onLoggedIn()
    }

    AuthScaffold(title = "睡香香", subtitle = "到点睡觉，把手机交给明天") {
        AppTextField(email, { email = it; viewModel.clearError() }, "邮箱", keyboardType = KeyboardType.Email)
        Spacer(modifier = Modifier.height(12.dp))
        AppTextField(password, { password = it; viewModel.clearError() }, "密码", isPassword = true)
        Spacer(modifier = Modifier.height(8.dp))
        ErrorText(state.error)
        Spacer(modifier = Modifier.height(16.dp))
        LoadingButton("登录", { viewModel.login(email.trim(), password) }, loading = state.loading)
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onGoRegister) { Text("没有账号？注册") }
        TextButton(onClick = onGoForgotPassword) { Text("忘记密码") }
    }
}

@Composable
fun RegisterScreen(
    onRegistered: (email: String) -> Unit,
    onGoLogin: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    LaunchedEffect(state.pendingVerifyEmail) {
        state.pendingVerifyEmail?.let {
            viewModel.consumeNavigation()
            onRegistered(it)
        }
    }

    AuthScaffold(title = "注册账号") {
        AppTextField(email, { email = it; viewModel.clearError() }, "邮箱", keyboardType = KeyboardType.Email)
        Spacer(modifier = Modifier.height(12.dp))
        AppTextField(password, { password = it; viewModel.clearError() }, "密码（至少 6 位）", isPassword = true)
        Spacer(modifier = Modifier.height(12.dp))
        AppTextField(confirm, { confirm = it; viewModel.clearError() }, "确认密码", isPassword = true)
        Spacer(modifier = Modifier.height(8.dp))
        ErrorText(state.error)
        Spacer(modifier = Modifier.height(16.dp))
        LoadingButton(
            "注册",
            { viewModel.register(email.trim(), password) },
            loading = state.loading,
            enabled = email.isNotBlank() && password.length >= 6 && password == confirm,
        )
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onGoLogin) { Text("已有账号？登录") }
    }
}

@Composable
fun VerifyEmailScreen(
    email: String,
    onVerified: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var code by remember { mutableStateOf("") }

    LaunchedEffect(state.emailVerified) {
        if (state.emailVerified) {
            viewModel.consumeNavigation()
            onVerified()
        }
    }

    AuthScaffold(title = "验证邮箱", subtitle = "验证码已发送至 $email") {
        AppTextField(
            code,
            { if (it.length <= 6 && it.all(Char::isDigit)) { code = it; viewModel.clearError() } },
            "6 位验证码",
            keyboardType = KeyboardType.Number,
        )
        Spacer(modifier = Modifier.height(8.dp))
        ErrorText(state.error)
        Spacer(modifier = Modifier.height(16.dp))
        LoadingButton("验证", { viewModel.verifyEmail(code) }, loading = state.loading, enabled = code.length == 6)
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = { viewModel.resendVerify(email) }) { Text("重新发送验证码") }
    }
}

@Composable
fun ForgotPasswordScreen(
    onDone: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }

    LaunchedEffect(state.passwordReset) {
        if (state.passwordReset) {
            viewModel.consumeNavigation()
            onDone()
        }
    }

    AuthScaffold(
        title = "重置密码",
        subtitle = if (state.resetCodeSent) "验证码已发送至 $email" else "输入注册邮箱获取验证码",
    ) {
        if (!state.resetCodeSent) {
            AppTextField(email, { email = it; viewModel.clearError() }, "邮箱", keyboardType = KeyboardType.Email)
            Spacer(modifier = Modifier.height(8.dp))
            ErrorText(state.error)
            Spacer(modifier = Modifier.height(16.dp))
            LoadingButton("发送验证码", { viewModel.forgotPassword(email.trim()) }, loading = state.loading)
        } else {
            AppTextField(
                code,
                { if (it.length <= 6 && it.all(Char::isDigit)) { code = it; viewModel.clearError() } },
                "6 位验证码",
                keyboardType = KeyboardType.Number,
            )
            Spacer(modifier = Modifier.height(12.dp))
            AppTextField(newPassword, { newPassword = it; viewModel.clearError() }, "新密码（至少 6 位）", isPassword = true)
            Spacer(modifier = Modifier.height(8.dp))
            ErrorText(state.error)
            Spacer(modifier = Modifier.height(16.dp))
            LoadingButton(
                "重置密码",
                { viewModel.resetPassword(email.trim(), code, newPassword) },
                loading = state.loading,
                enabled = code.length == 6 && newPassword.length >= 6,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onDone) { Text("返回登录") }
    }
}
