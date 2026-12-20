package com.bf1.admin.tool.ui.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.bf1.admin.tool.ui.admin.AdminManagementScreen
import com.bf1.admin.tool.ui.admin.AdminViewModel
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
    // 共享给 HomeScreen / 管理员管理二级页 / 服务器配置二级页，确保账号与服务器状态单一数据源
    val adminViewModel: AdminViewModel = viewModel()

    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onNavigateToLogin = { navController.navigate(Routes.WEBVIEW_LOGIN) },
                onNavigateToAdminManagement = { navController.navigate(Routes.ADMIN_SUBPAGE) },
                onNavigateToServerConfig = { navController.navigate(Routes.SERVER_CONFIG) },
                onNavigateToVipManagement = { navController.navigate(Routes.VIP_SUBPAGE) },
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
}
