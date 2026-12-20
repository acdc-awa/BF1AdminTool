package com.bf1.admin.tool.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bf1.admin.tool.R
import com.bf1.admin.tool.data.remote.EAApiService
import com.bf1.admin.tool.ui.common.ReadOnlyContextRow
import com.bf1.admin.tool.ui.home.AdminManagementTab
import com.bf1.admin.tool.ui.home.MemberListMode

/**
 * 「名单管理」统一二级页（从 Hub 工作台卡片进入）：
 * 顶部三段式切换「管理员 / VIP / 封禁」，复用同一套搜索过滤、列表展示与吸底操作栏。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminManagementScreen(
    viewModel: AdminViewModel,
    onBack: () -> Unit,
    onNavigateToLogin: () -> Unit,
    initialMode: MemberListMode = MemberListMode.ADMIN
) {
    val accounts by viewModel.accounts.collectAsState()
    val activeAccount by viewModel.activeAccount.collectAsState()
    val servers by viewModel.servers.collectAsState()
    val activeServer by viewModel.activeServer.collectAsState()
    val adminList by viewModel.adminList.collectAsState()
    val adminUiState by viewModel.adminListUiState.collectAsState()
    val isRefreshingAdmin by viewModel.isRefreshingAdminList.collectAsState()
    val vipList by viewModel.vipList.collectAsState()
    val vipUiState by viewModel.vipListUiState.collectAsState()
    val isRefreshingVip by viewModel.isRefreshingVipList.collectAsState()
    val banList by viewModel.banList.collectAsState()
    val banUiState by viewModel.banListUiState.collectAsState()
    val isRefreshingBan by viewModel.isRefreshingBanList.collectAsState()
    val isServerOwner by viewModel.isCurrentAccountServerOwner.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    var selectedMode by remember { mutableStateOf(initialMode) }
    var playerInput by remember { mutableStateOf("") }
    var pendingDeleteMember by remember { mutableStateOf<EAApiService.AdminInfo?>(null) }

    val currentList = when (selectedMode) {
        MemberListMode.ADMIN -> adminList
        MemberListMode.VIP -> vipList
        MemberListMode.BAN -> banList
    }
    val currentUiState = when (selectedMode) {
        MemberListMode.ADMIN -> adminUiState
        MemberListMode.VIP -> vipUiState
        MemberListMode.BAN -> banUiState
    }
    val isRefreshing = when (selectedMode) {
        MemberListMode.ADMIN -> isRefreshingAdmin
        MemberListMode.VIP -> isRefreshingVip
        MemberListMode.BAN -> isRefreshingBan
    }

    // 进入二级页时若尚无数据则主动拉取一次（一次 RSP.getServerDetails 同步三份名单）
    LaunchedEffect(activeServer?.id) {
        if (activeServer != null && adminList.isEmpty() && vipList.isEmpty() && banList.isEmpty() && !isRefreshing) {
            viewModel.loadAdminList(isInitial = true)
        }
    }

    pendingDeleteMember?.let { member ->
        val dialogTitle = when (selectedMode) {
            MemberListMode.ADMIN -> stringResource(R.string.title_remove_admin)
            MemberListMode.VIP -> "移除 VIP"
            MemberListMode.BAN -> "解除封禁"
        }
        val dialogMessage = when (selectedMode) {
            MemberListMode.ADMIN -> stringResource(R.string.msg_confirm_remove_admin, member.displayName)
            MemberListMode.VIP -> "确定要将「${member.displayName}」从服务器 VIP 列表中移除吗？"
            MemberListMode.BAN -> "确定要解除「${member.displayName}」的服务器封禁吗？"
        }
        val confirmText = if (selectedMode == MemberListMode.BAN) "确认解封" else stringResource(R.string.btn_confirm_remove)

        AlertDialog(
            onDismissRequest = { pendingDeleteMember = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.PersonRemove,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = { Text(dialogTitle, style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    dialogMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            shape = RoundedCornerShape(28.dp),
            confirmButton = {
                Button(
                    onClick = {
                        when (selectedMode) {
                            MemberListMode.ADMIN -> viewModel.removeAdminFromList(member)
                            MemberListMode.VIP -> viewModel.removeVipFromList(member)
                            MemberListMode.BAN -> viewModel.removeBanFromList(member)
                        }
                        pendingDeleteMember = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(confirmText) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteMember = null }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    Scaffold(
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
                        text = "名单管理",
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

            // ── 三段式名单类型切换器（管理员 / VIP / 封禁）──
            MemberModeSegmentedBar(
                selectedMode = selectedMode,
                adminCount = adminList.size,
                vipCount = vipList.size,
                banCount = banList.size,
                onSelect = { selectedMode = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            AdminManagementTab(
                modifier = Modifier.weight(1f),
                servers = servers,
                activeServer = activeServer,
                activeAccount = activeAccount,
                adminList = currentList,
                isRefreshingAdminList = isRefreshing,
                isLoading = isLoading,
                uiState = currentUiState,
                onNavigateToLogin = onNavigateToLogin,
                onSwitchServer = { viewModel.switchServer(it) },
                onRefreshAdminList = { viewModel.loadAdminList() },
                onAddAdmin = { input ->
                    when (selectedMode) {
                        MemberListMode.ADMIN -> viewModel.executeAdminAction(input, true)
                        MemberListMode.VIP -> viewModel.executeVipAction(input, true)
                        MemberListMode.BAN -> viewModel.executeBanAction(input, true)
                    }
                },
                onRemoveAdmin = { input ->
                    when (selectedMode) {
                        MemberListMode.ADMIN -> viewModel.executeAdminAction(input, false)
                        MemberListMode.VIP -> viewModel.executeVipAction(input, false)
                        MemberListMode.BAN -> viewModel.executeBanAction(input, false)
                    }
                },
                onDeleteAdmin = { pendingDeleteMember = it },
                playerInput = playerInput,
                onPlayerInputChange = { playerInput = it },
                mode = selectedMode,
                canModifyMembers = selectedMode != MemberListMode.ADMIN || isServerOwner,
                readOnlyReason = if (selectedMode == MemberListMode.ADMIN && !isServerOwner) {
                    "仅服务器拥有者可增减管理员"
                } else null
            )
        }
    }
}

/**
 * 顶部三段式切换控件：管理员 / VIP / 封禁（蓝 / 金 / 红强调色区分）。
 */
@Composable
private fun MemberModeSegmentedBar(
    selectedMode: MemberListMode,
    adminCount: Int,
    vipCount: Int,
    banCount: Int,
    onSelect: (MemberListMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val segments = listOf(
                Triple(MemberListMode.ADMIN, "管理员 ($adminCount)", Triple(
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.onPrimaryContainer,
                    MaterialTheme.colorScheme.onSurfaceVariant
                )),
                Triple(MemberListMode.VIP, "VIP ($vipCount)", Triple(
                    if (isDarkTheme) Color(0xFF3B2F10) else Color(0xFFFFF0C2),
                    if (isDarkTheme) Color(0xFFF5C451) else Color(0xFF8C5E00),
                    MaterialTheme.colorScheme.onSurfaceVariant
                )),
                Triple(MemberListMode.BAN, "封禁 ($banCount)", Triple(
                    if (isDarkTheme) Color(0xFF542126) else Color(0xFFFFDAD6),
                    if (isDarkTheme) Color(0xFFFFB4AB) else Color(0xFFBA1A1A),
                    MaterialTheme.colorScheme.onSurfaceVariant
                ))
            )

            segments.forEach { (mode, label, colors) ->
                val isSelected = mode == selectedMode
                val (activeBg, activeFg, inactiveFg) = colors
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onSelect(mode) },
                    shape = RoundedCornerShape(9.dp),
                    color = if (isSelected) activeBg else Color.Transparent
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) activeFg else inactiveFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
