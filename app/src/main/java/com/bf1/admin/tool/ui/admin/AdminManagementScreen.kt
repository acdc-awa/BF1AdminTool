package com.bf1.admin.tool.ui.admin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bf1.admin.tool.R
import com.bf1.admin.tool.data.remote.EAApiService
import com.bf1.admin.tool.ui.common.ReadOnlyContextRow
import com.bf1.admin.tool.ui.home.AdminManagementTab

/**
 * 「管理员管理」独立二级页（从 Hub 工作台卡片进入）。
 * 顶栏保持简洁返回 + 刷新，顶部展示只读「当前：账号 · 服务器（只读）」上下文行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminManagementScreen(
    viewModel: AdminViewModel,
    onBack: () -> Unit,
    onNavigateToLogin: () -> Unit
) {
    val accounts by viewModel.accounts.collectAsState()
    val activeAccount by viewModel.activeAccount.collectAsState()
    val servers by viewModel.servers.collectAsState()
    val activeServer by viewModel.activeServer.collectAsState()
    val adminList by viewModel.adminList.collectAsState()
    val uiState by viewModel.adminListUiState.collectAsState()
    val isRefreshing by viewModel.isRefreshingAdminList.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var playerInput by remember { mutableStateOf("") }
    var pendingDeleteAdmin by remember { mutableStateOf<EAApiService.AdminInfo?>(null) }

    LaunchedEffect(Unit) {
        viewModel.message.collect { snackbarHostState.showSnackbar(it) }
    }

    // 进入二级页时若尚无数据则主动拉取一次
    LaunchedEffect(activeServer?.id) {
        if (activeServer != null && adminList.isEmpty() && !isRefreshing) {
            viewModel.loadAdminList(isInitial = true)
        }
    }

    pendingDeleteAdmin?.let { admin ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAdmin = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.PersonRemove,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = { Text(stringResource(R.string.title_remove_admin), style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    stringResource(R.string.msg_confirm_remove_admin, admin.displayName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            shape = RoundedCornerShape(28.dp),
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeAdminFromList(admin)
                        pendingDeleteAdmin = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(stringResource(R.string.btn_confirm_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAdmin = null }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.title_admin_subpage),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.loadAdminList() },
                        enabled = !isRefreshing && activeServer != null
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.cd_refresh)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
        ) {
            ReadOnlyContextRow(
                accountName = activeAccount?.name ?: accounts.firstOrNull()?.name,
                serverName = activeServer?.serverName,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            AdminManagementTab(
                modifier = Modifier.weight(1f),
                servers = servers,
                activeServer = activeServer,
                activeAccount = activeAccount,
                adminList = adminList,
                isRefreshingAdminList = isRefreshing,
                isLoading = isLoading,
                uiState = uiState,
                onNavigateToLogin = onNavigateToLogin,
                onSwitchServer = { viewModel.switchServer(it) },
                onRefreshAdminList = { viewModel.loadAdminList() },
                onAddAdmin = { viewModel.executeAdminAction(it, true) },
                onRemoveAdmin = { viewModel.executeAdminAction(it, false) },
                onDeleteAdmin = { pendingDeleteAdmin = it },
                playerInput = playerInput,
                onPlayerInputChange = { playerInput = it }
            )
        }
    }
}
