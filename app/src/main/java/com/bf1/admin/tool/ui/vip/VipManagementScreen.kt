package com.bf1.admin.tool.ui.vip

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
import com.bf1.admin.tool.ui.admin.AdminViewModel
import com.bf1.admin.tool.ui.common.ReadOnlyContextRow
import com.bf1.admin.tool.ui.home.AdminManagementTab

/**
 * 「VIP 管理」独立二级页（从 Hub 工作台卡片进入）。
 * 结构完全复用管理员管理页，采用柔和金色点缀以防误操作。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VipManagementScreen(
    viewModel: AdminViewModel,
    onBack: () -> Unit,
    onNavigateToLogin: () -> Unit
) {
    val activeAccount by viewModel.activeAccount.collectAsState()
    val servers by viewModel.servers.collectAsState()
    val activeServer by viewModel.activeServer.collectAsState()
    val vipList by viewModel.vipList.collectAsState()
    val uiState by viewModel.vipListUiState.collectAsState()
    val isRefreshing by viewModel.isRefreshingVipList.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var playerInput by remember { mutableStateOf("") }
    var pendingDeleteVip by remember { mutableStateOf<EAApiService.AdminInfo?>(null) }

    LaunchedEffect(Unit) {
        viewModel.message.collect { snackbarHostState.showSnackbar(it) }
    }

    LaunchedEffect(activeServer?.id) {
        if (activeServer != null && vipList.isEmpty() && !isRefreshing) {
            viewModel.loadVipList(isInitial = true)
        }
    }

    pendingDeleteVip?.let { vip ->
        AlertDialog(
            onDismissRequest = { pendingDeleteVip = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.PersonRemove,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = { Text("移除 VIP", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    "确定要移除玩家 ${vip.displayName} 的 VIP 权限吗？",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            shape = RoundedCornerShape(28.dp),
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeVipFromList(vip)
                        pendingDeleteVip = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(stringResource(R.string.btn_confirm_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteVip = null }) {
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
                        text = "VIP 管理",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.loadVipList() },
                        enabled = !isRefreshing && activeServer != null
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "刷新"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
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
                accountName = activeAccount?.name,
                serverName = activeServer?.serverName,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            AdminManagementTab(
                modifier = Modifier.weight(1f),
                servers = servers,
                activeServer = activeServer,
                activeAccount = activeAccount,
                adminList = vipList,
                isRefreshingAdminList = isRefreshing,
                isLoading = isLoading,
                uiState = uiState,
                onNavigateToLogin = onNavigateToLogin,
                onSwitchServer = { viewModel.switchServer(it) },
                onRefreshAdminList = { viewModel.loadVipList() },
                onAddAdmin = { input ->
                    viewModel.executeVipAction(input, isAdd = true)
                    playerInput = ""
                },
                onRemoveAdmin = { input ->
                    viewModel.executeVipAction(input, isAdd = false)
                    playerInput = ""
                },
                onDeleteAdmin = { vip -> pendingDeleteVip = vip },
                playerInput = playerInput,
                onPlayerInputChange = { playerInput = it },
                isVipMode = true
            )
        }
    }
}
