package com.bf1.admin.tool.ui.vip

import androidx.compose.runtime.Composable
import com.bf1.admin.tool.ui.admin.AdminManagementScreen
import com.bf1.admin.tool.ui.admin.AdminViewModel
import com.bf1.admin.tool.ui.home.MemberListMode

/**
 * 兼容路由包装：VIP 管理已合并至统一「名单管理」页，直接以 VIP 分段打开。
 */
@Composable
fun VipManagementScreen(
    viewModel: AdminViewModel,
    onBack: () -> Unit,
    onNavigateToLogin: () -> Unit
) {
    AdminManagementScreen(
        viewModel = viewModel,
        onBack = onBack,
        onNavigateToLogin = onNavigateToLogin,
        initialMode = MemberListMode.VIP
    )
}
