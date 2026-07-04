package com.zzzsweet.android.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zzzsweet.android.feature.auth.AuthViewModel
import com.zzzsweet.android.feature.auth.ForgotPasswordScreen
import com.zzzsweet.android.feature.auth.LoginScreen
import com.zzzsweet.android.feature.auth.LogoutConfirmScreen
import com.zzzsweet.android.feature.auth.RegisterScreen
import com.zzzsweet.android.feature.auth.VerifyEmailScreen
import com.zzzsweet.android.feature.diary.DiaryScreen
import com.zzzsweet.android.feature.onboarding.PermissionScreen
import com.zzzsweet.android.feature.onboarding.PermissionViewModel
import com.zzzsweet.android.feature.settings.HomeScreen
import com.zzzsweet.android.lockcore.LockSchedulerService
import java.net.URLEncoder

object Routes {
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val VERIFY_EMAIL = "verify_email/{email}"
    const val FORGOT_PASSWORD = "forgot_password"
    const val HOME = "home"
    const val DIARY_LIST = "diary_list"
    const val PERMISSIONS = "permissions"
    const val LOGOUT_CONFIRM = "logout_confirm"

    fun verifyEmail(email: String): String = "verify_email/${URLEncoder.encode(email, "UTF-8")}"
}

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val authViewModel: AuthViewModel = hiltViewModel()
    val start = if (authViewModel.isLoggedIn()) Routes.HOME else Routes.LOGIN

    NavHost(navController = navController, startDestination = start) {
        composable(Routes.LOGIN) {
            LoginScreen(
                onLoggedIn = {
                    navController.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
                },
                onGoRegister = { navController.navigate(Routes.REGISTER) },
                onGoForgotPassword = { navController.navigate(Routes.FORGOT_PASSWORD) },
            )
        }
        composable(Routes.REGISTER) {
            RegisterScreen(
                onRegistered = { email -> navController.navigate(Routes.verifyEmail(email)) },
                onGoLogin = { navController.popBackStack() },
            )
        }
        composable(
            Routes.VERIFY_EMAIL,
            arguments = listOf(navArgument("email") { type = NavType.StringType }),
        ) { backStackEntry ->
            val email = backStackEntry.arguments?.getString("email").orEmpty()
            VerifyEmailScreen(
                email = email,
                onVerified = {
                    navController.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
                },
            )
        }
        composable(Routes.FORGOT_PASSWORD) {
            ForgotPasswordScreen(onDone = { navController.popBackStack() })
        }
        composable(Routes.HOME) {
            val context = LocalContext.current
            val permissionViewModel: PermissionViewModel = hiltViewModel()
            HomeScreen(
                onLoggedOut = {
                    navController.navigate(Routes.LOGIN) { popUpTo(0) { inclusive = true } }
                },
                onGoLogoutConfirm = { navController.navigate(Routes.LOGOUT_CONFIRM) },
                onGoDiary = { navController.navigate(Routes.DIARY_LIST) },
                onGoPermissions = { navController.navigate(Routes.PERMISSIONS) },
                onTestLock = {
                    LockSchedulerService.start(context, LockSchedulerService.ACTION_TEST_LOCK)
                },
                permissionHealthy = permissionViewModel.checker.check().allGranted,
            )
        }
        composable(Routes.LOGOUT_CONFIRM) {
            LogoutConfirmScreen(
                onCancel = { navController.popBackStack() },
                onLoggedOut = {
                    navController.navigate(Routes.LOGIN) { popUpTo(0) { inclusive = true } }
                },
            )
        }
        composable(Routes.DIARY_LIST) {
            DiaryScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.PERMISSIONS) {
            PermissionScreen(onBack = { navController.popBackStack() })
        }
    }
}
