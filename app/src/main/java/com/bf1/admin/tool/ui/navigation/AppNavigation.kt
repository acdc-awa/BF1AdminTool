package com.bf1.admin.tool.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.bf1.admin.tool.ui.admin.AdminManagementScreen
import com.bf1.admin.tool.ui.admin.AdminViewModel
import com.bf1.admin.tool.ui.common.AppToastHost
import com.bf1.admin.tool.ui.common.LocalAppToast
import com.bf1.admin.tool.ui.common.rememberAppToastState
import com.bf1.admin.tool.ui.home.HomeScreen
import com.bf1.admin.tool.ui.login.WebViewLoginScreen
import com.bf1.admin.tool.ui.quickmap.QuickMapScreen
import com.bf1.admin.tool.ui.serverconfig.ServerConfigScreen
import com.bf1.admin.tool.ui.vip.VipManagementScreen

object Routes {
    const val HOME = "home"
    const val WEBVIEW_LOGIN = "webview_login"
    const val ADMIN_SUBPAGE = "admin_management"
    const val SERVER_CONFIG = "server_config"
    const val VIP_SUBPAGE = "vip_management"
    const val QUICK_MAP = "quick_map"
}

@Composable
fun AppNavigation(navController: NavHostController) {
    // 共享给 HomeScreen / 名单管理二级页 / 服务器配置二级页，确保账号与服务器状态单一数据源
    val adminViewModel: AdminViewModel = viewModel()
    val appToast = rememberAppToastState()

    // 统一在根部消费全局 AdminViewModel 消息，避免多页面重复触发
    LaunchedEffect(adminViewModel) {
        adminViewModel.message.collect { appToast.show(it) }
    }

    CompositionLocalProvider(LocalAppToast provides appToast) {
        Box(modifier = Modifier.fillMaxSize()) {
            NavHost(navController = navController, startDestination = Routes.HOME) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onNavigateToLogin = { navController.navigate(Routes.WEBVIEW_LOGIN) },
                        onNavigateToAdminManagement = { navController.navigate(Routes.ADMIN_SUBPAGE) },
                        onNavigateToServerConfig = { navController.navigate(Routes.SERVER_CONFIG) },
                        onNavigateToQuickMap = { navController.navigate(Routes.QUICK_MAP) },
                        viewModel = adminViewModel
                    )
                }
                composable(Routes.ADMIN_SUBPAGE) {
                    AdminManagementScreen(
                        viewModel = adminViewModel,
                        onBack = { navController.popBackStack() },
                        onNavigateToLogin = { navController.navigate(Routes.WEBVIEW_LOGIN) }
                    )
                }
                composable(Routes.VIP_SUBPAGE) {
                    VipManagementScreen(
                        viewModel = adminViewModel,
                        onBack = { navController.popBackStack() },
                        onNavigateToLogin = { navController.navigate(Routes.WEBVIEW_LOGIN) }
                    )
                }
                composable(Routes.QUICK_MAP) {
                    QuickMapScreen(
                        adminViewModel = adminViewModel,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.SERVER_CONFIG) {
                    ServerConfigScreen(
                        adminViewModel = adminViewModel,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.WEBVIEW_LOGIN) {
                    WebViewLoginScreen(
                        onLoginSuccess = {
                            navController.navigate(Routes.HOME) {
                                popUpTo(Routes.HOME) { inclusive = true }
                            }
                        },
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            AppToastHost(state = appToast)
        }
    }
}
