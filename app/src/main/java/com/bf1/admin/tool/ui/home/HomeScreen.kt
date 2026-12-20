package com.bf1.admin.tool.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bf1.admin.tool.data.local.entity.AccountEntity
import com.bf1.admin.tool.data.local.entity.ServerEntity
import com.bf1.admin.tool.data.remote.EAApiService
import com.bf1.admin.tool.ui.admin.AdminViewModel
import com.bf1.admin.tool.ui.cardtool.CardToolScreen
import com.bf1.admin.tool.ui.common.MinimalLoadingModal
import com.bf1.admin.tool.ui.common.TopBarContextBadge
import com.bf1.admin.tool.ui.common.UpdateDialog
import com.bf1.admin.tool.util.UpdateChecker
import androidx.compose.ui.res.stringResource
import com.bf1.admin.tool.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 主页容器：TopBar + 中间内容区（两个 tab） + BottomBar。
 * 所有跨 tab 的弹窗提升到此处。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToLogin: () -> Unit,
    onNavigateToAdminManagement: () -> Unit,
    onNavigateToServerConfig: () -> Unit,
    onNavigateToVipManagement: () -> Unit,
    onNavigateToQuickMap: () -> Unit,
    viewModel: AdminViewModel
) {
    val accounts by viewModel.accounts.collectAsState()
    val activeAccount by viewModel.activeAccount.collectAsState()
    val servers by viewModel.servers.collectAsState()
    val activeServer by viewModel.activeServer.collectAsState()
    val adminList by viewModel.adminList.collectAsState()
    val vipList by viewModel.vipList.collectAsState()
    val liveStatus by viewModel.liveStatus.collectAsState()
    val isLoadingLiveStatus by viewModel.isLoadingLiveStatus.collectAsState()
    val liveStatusError by viewModel.liveStatusError.collectAsState()
    val isSwitchingAccount by viewModel.isSwitchingAccount.collectAsState()
    val isCardToolRunning by viewModel.isCardToolRunning.collectAsState()
    val isRefreshingServers by viewModel.isRefreshingServers.collectAsState()
    val expiredAccount by viewModel.expiredAccount.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val decryptedCredentials by viewModel.decryptedCredentials.collectAsState()
    val lookupServerName by viewModel.lookupServerName.collectAsState()
    val lookupServerId by viewModel.lookupServerId.collectAsState()
    val isLookingUpServer by viewModel.isLookingUpServer.collectAsState()
    val lookupError by viewModel.lookupError.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    // 弹窗状态（切换账号已收口至顶栏 Popover 与设置页折叠卡片）
    var showAccountDeleteDialog by remember { mutableStateOf(false) }
    var pendingDeleteAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var showServerDeleteDialog by remember { mutableStateOf(false) }
    var pendingDeleteServer by remember { mutableStateOf<ServerEntity?>(null) }
    var updateInfo by remember { mutableStateOf<UpdateChecker.UpdateInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    // 首次加载检查更新
    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) { UpdateChecker.checkForUpdate() }?.let { info ->
                updateInfo = info
                showUpdateDialog = true
            }
        } catch (_: Exception) {
            // 静默处理，用户可手动到设置页检查
        }
    }

    LaunchedEffect(Unit) {
        viewModel.message.collect { snackbarHostState.showSnackbar(it) }
    }

    // ═══════════════════════════════════════════
    // 弹窗
    // ═══════════════════════════════════════════

    // ═══════════════════════════════════════════
    // 弹窗体系 (Material 3 规范)
    // ═══════════════════════════════════════════

    // 账号失效
    if (expiredAccount != null) {
        AlertDialog(
            onDismissRequest = { viewModel.clearExpiredAccount() },
            icon = {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    stringResource(R.string.title_account_expired),
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Text(
                    stringResource(R.string.msg_account_cookie_expired, expiredAccount?.name.orEmpty()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            shape = RoundedCornerShape(28.dp),
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearExpiredAccount()
                        onNavigateToLogin()
                    }
                ) { Text(stringResource(R.string.btn_relogin)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.clearExpiredAccount() }) { Text(stringResource(R.string.btn_later)) }
            }
        )
    }

    // 极简切换账号加载 Modal
    if (isSwitchingAccount) {
        MinimalLoadingModal(text = "切换中…")
    }

    // 删除账号确认
    if (showAccountDeleteDialog && pendingDeleteAccount != null) {
        AlertDialog(
            onDismissRequest = {
                showAccountDeleteDialog = false
                pendingDeleteAccount = null
            },
            icon = {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = { Text(stringResource(R.string.title_delete_account), style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    stringResource(R.string.msg_confirm_delete_account, pendingDeleteAccount?.name.orEmpty()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            shape = RoundedCornerShape(28.dp),
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteAccount?.let { viewModel.deleteAccount(it) }
                        showAccountDeleteDialog = false
                        pendingDeleteAccount = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(stringResource(R.string.btn_confirm_delete)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAccountDeleteDialog = false
                        pendingDeleteAccount = null
                    }
                ) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }

    // 删除服务器确认
    if (showServerDeleteDialog && pendingDeleteServer != null) {
        AlertDialog(
            onDismissRequest = {
                showServerDeleteDialog = false
                pendingDeleteServer = null
            },
            icon = {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = { Text(stringResource(R.string.title_delete_server), style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    stringResource(R.string.msg_confirm_delete_server, pendingDeleteServer?.serverName.orEmpty()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            shape = RoundedCornerShape(28.dp),
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteServer?.let { viewModel.deleteServer(it) }
                        showServerDeleteDialog = false
                        pendingDeleteServer = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(stringResource(R.string.btn_confirm_delete)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showServerDeleteDialog = false
                        pendingDeleteServer = null
                    }
                ) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }

    // 更新提醒弹窗
    if (showUpdateDialog && updateInfo != null) {
        UpdateDialog(
            updateInfo = updateInfo!!,
            onDismiss = { showUpdateDialog = false }
        )
    }

    // ═══════════════════════════════════════════
    // 主布局 (Material 3 标准脚手架)
    // ═══════════════════════════════════════════

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (selectedTab) {
                            0 -> stringResource(R.string.nav_admin_management)
                            1 -> stringResource(R.string.nav_card_tool)
                            else -> stringResource(R.string.nav_settings)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                },
                actions = {
                    // 仅在 Tab 0「服务器管理」与 Tab 1「卡行动」显示顶栏合并 Badge；设置页不挂载
                    if (selectedTab != 2) {
                        TopBarContextBadge(
                            accounts = accounts,
                            activeAccount = activeAccount,
                            servers = servers,
                            activeServer = activeServer,
                            locked = isCardToolRunning,
                            onSelectAccount = { viewModel.switchAccount(it) },
                            onSelectServer = { viewModel.switchServer(it) },
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 3.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.AdminPanelSettings, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_admin_management)) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.SportsEsports, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_card_tool)) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_settings)) }
                )
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> ServerHubTab(
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding),
                activeAccount = activeAccount,
                activeServer = activeServer,
                liveStatus = liveStatus,
                isLoadingStatus = isLoadingLiveStatus,
                statusError = liveStatusError,
                adminCount = adminList.size,
                vipCount = vipList.size,
                onRefreshStatus = { viewModel.loadLiveStatus() },
                onOpenAdminManagement = onNavigateToAdminManagement,
                onOpenServerConfig = onNavigateToServerConfig,
                onOpenVipManagement = onNavigateToVipManagement,
                onOpenQuickMap = onNavigateToQuickMap,
                onNavigateToLogin = onNavigateToLogin
            )
            1 -> CardToolScreen(
                accounts = accounts,
                activeAccount = activeAccount,
                servers = servers,
                activeServer = activeServer,
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding)
            )
            2 -> SettingsTab(
                modifier = Modifier.padding(padding),
                accounts = accounts,
                activeAccount = activeAccount,
                decryptedCredentials = decryptedCredentials,
                servers = servers,
                isLoading = isLoading,
                isRefreshingServers = isRefreshingServers,
                lookupServerName = lookupServerName,
                lookupServerId = lookupServerId,
                isLookingUpServer = isLookingUpServer,
                lookupError = lookupError,
                onSwitchAccount = { viewModel.switchAccount(it) },
                onRequestDeleteAccount = { account ->
                    pendingDeleteAccount = account
                    showAccountDeleteDialog = true
                },
                onShowServerDeleteDialog = { showServerDeleteDialog = it },
                onPendingDeleteServer = { pendingDeleteServer = it },
                onNavigateToLogin = onNavigateToLogin,
                onRefreshServers = { viewModel.refreshServersManually() },
                onLookupServer = { viewModel.lookupServer(it) },
                onAddServer = { serverId, onSuccess ->
                    viewModel.addServerFromSettings(serverId, onSuccess)
                },
                snackbarHostState = snackbarHostState
            )
        }
    }
}
