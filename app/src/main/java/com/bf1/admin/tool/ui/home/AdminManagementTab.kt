package com.bf1.admin.tool.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.bf1.admin.tool.R
import com.bf1.admin.tool.data.remote.EAApiService
import com.bf1.admin.tool.ui.admin.AdminViewModel
import com.bf1.admin.tool.ui.common.AppToastType
import com.bf1.admin.tool.ui.common.LocalAppToast

/** 名单管理子类型：管理员 / VIP / 封禁（BAN 位）。 */
enum class MemberListMode {
    ADMIN,
    VIP,
    BAN
}

/**
 * 名单管理列表与吸底操作栏（Material 3 规范）：
 * 统一承载管理员 / VIP / 封禁三类名单的搜索过滤、列表展示与增删操作。
 */
@OptIn(ExperimentalMaterialApi::class)
@Composable
fun AdminManagementTab(
    modifier: Modifier = Modifier,
    servers: List<com.bf1.admin.tool.data.local.entity.ServerEntity>,
    activeServer: com.bf1.admin.tool.data.local.entity.ServerEntity?,
    activeAccount: com.bf1.admin.tool.data.local.entity.AccountEntity?,
    adminList: List<EAApiService.AdminInfo>,
    isRefreshingAdminList: Boolean,
    isLoading: Boolean,
    uiState: AdminViewModel.AdminListUiState = AdminViewModel.AdminListUiState.Idle,
    onNavigateToLogin: () -> Unit = {},
    onSwitchServer: (com.bf1.admin.tool.data.local.entity.ServerEntity) -> Unit,
    onRefreshAdminList: () -> Unit,
    onAddAdmin: (String) -> Unit,
    onRemoveAdmin: (String) -> Unit,
    onDeleteAdmin: (EAApiService.AdminInfo) -> Unit,
    playerInput: String,
    onPlayerInputChange: (String) -> Unit,
    mode: MemberListMode = MemberListMode.ADMIN,
    canModifyMembers: Boolean = true,
    readOnlyReason: String? = null
) {
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accentColor = when (mode) {
        MemberListMode.ADMIN -> MaterialTheme.colorScheme.primary
        MemberListMode.VIP -> if (isDarkTheme) Color(0xFFF5C451) else Color(0xFF8C5E00)
        MemberListMode.BAN -> if (isDarkTheme) Color(0xFFFFB4AB) else Color(0xFFBA1A1A)
    }
    val badgeContainerColor = when (mode) {
        MemberListMode.ADMIN -> MaterialTheme.colorScheme.primaryContainer
        MemberListMode.VIP -> if (isDarkTheme) Color(0xFF3B2F10) else Color(0xFFFFF0C2)
        MemberListMode.BAN -> if (isDarkTheme) Color(0xFF542126) else Color(0xFFFFDAD6)
    }
    val badgeContentColor = when (mode) {
        MemberListMode.ADMIN -> MaterialTheme.colorScheme.onPrimaryContainer
        MemberListMode.VIP -> accentColor
        MemberListMode.BAN -> accentColor
    }
    val onAccentColor = when (mode) {
        MemberListMode.ADMIN -> MaterialTheme.colorScheme.onPrimary
        MemberListMode.VIP -> if (isDarkTheme) Color(0xFF382800) else Color.White
        MemberListMode.BAN -> if (isDarkTheme) Color(0xFF690005) else Color.White
    }
    // ═══════ 搜索过滤（同时支持 #PID 直接过滤）═══════
    val filteredAdminList = remember(adminList, playerInput) {
        if (playerInput.isBlank()) {
            adminList
        } else {
            val rawKeyword = playerInput.trim().lowercase()
            val pidKeyword = rawKeyword.removePrefix("#")
            adminList.filter { admin ->
                admin.displayName.lowercase().contains(rawKeyword) ||
                    (pidKeyword.isNotEmpty() && admin.personaId.contains(pidKeyword))
            }
        }
    }

    // 键盘检测
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    val isKeyboardVisible by remember(imeBottom) { derivedStateOf { imeBottom > 0 } }

    Column(modifier = modifier.fillMaxSize().animateContentSize()) {
        // ═══════ 管理员列表表头（M3 芯片风格）═══════
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when (mode) {
                    MemberListMode.ADMIN -> stringResource(R.string.title_admin_list)
                    MemberListMode.VIP -> "VIP 列表"
                    MemberListMode.BAN -> "封禁列表"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = badgeContainerColor,
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                val countText = if (filteredAdminList.size != adminList.size) {
                    "${filteredAdminList.size} / ${adminList.size}"
                } else {
                    "${adminList.size}"
                }
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeContentColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        // ═══════ 管理员列表（可滚动 + 下拉刷新）═══════
        val showPullRefreshIndicator = isRefreshingAdminList && uiState !is AdminViewModel.AdminListUiState.Loading
        val pullRefreshState = rememberPullRefreshState(
            refreshing = showPullRefreshIndicator,
            onRefresh = onRefreshAdminList
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pullRefresh(
                    state = pullRefreshState,
                    enabled = uiState !is AdminViewModel.AdminListUiState.Loading
                )
        ) {
            when {
                uiState is AdminViewModel.AdminListUiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(36.dp),
                                    strokeWidth = 3.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    text = when (mode) {
                                        MemberListMode.ADMIN -> stringResource(R.string.status_syncing_admin_list)
                                        MemberListMode.VIP -> "正在同步 VIP 列表…"
                                        MemberListMode.BAN -> "正在同步封禁列表…"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.status_connecting_gateway),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                uiState is AdminViewModel.AdminListUiState.NetworkError -> {
                    val state = uiState
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.CloudOff,
                                            contentDescription = null,
                                            modifier = Modifier.size(28.dp),
                                            tint = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = stringResource(R.string.error_network_connection),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = state.message.ifBlank { stringResource(R.string.error_gateway_connection_failed) },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(18.dp))
                                Button(
                                    onClick = onRefreshAdminList,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.btn_reload))
                                }
                            }
                        }
                    }
                }
                uiState is AdminViewModel.AdminListUiState.AuthExpired -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.KeyOff,
                                            contentDescription = null,
                                            modifier = Modifier.size(28.dp),
                                            tint = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = stringResource(R.string.error_credentials_expired_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.error_credentials_expired_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(18.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = onRefreshAdminList,
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(stringResource(R.string.btn_retry))
                                    }
                                    Button(
                                        onClick = onNavigateToLogin,
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Default.Login, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.btn_relogin))
                                    }
                                }
                            }
                        }
                    }
                }
                uiState is AdminViewModel.AdminListUiState.NoServer -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Dns,
                                            contentDescription = null,
                                            modifier = Modifier.size(28.dp),
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = stringResource(R.string.title_no_server_selected),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.msg_no_server_selected_guide),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
                uiState is AdminViewModel.AdminListUiState.Error -> {
                    val state = uiState
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = null,
                                            modifier = Modifier.size(28.dp),
                                            tint = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = when (mode) {
                                        MemberListMode.ADMIN -> stringResource(R.string.error_load_admin_failed)
                                        MemberListMode.VIP -> "加载 VIP 列表失败"
                                        MemberListMode.BAN -> "加载封禁列表失败"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(18.dp))
                                Button(
                                    onClick = onRefreshAdminList,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.btn_retry_attempt))
                                }
                            }
                        }
                    }
                }
                filteredAdminList.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.padding(32.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (playerInput.isNotBlank()) Icons.Default.SearchOff else Icons.Default.Shield,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = when (mode) {
                                        MemberListMode.VIP ->
                                            if (playerInput.isNotBlank()) "未找到匹配的 VIP" else "当前服务器暂无 VIP"
                                        MemberListMode.BAN ->
                                            if (playerInput.isNotBlank()) "未找到匹配的封禁玩家" else "当前服务器暂无封禁记录"
                                        MemberListMode.ADMIN ->
                                            stringResource(if (playerInput.isNotBlank()) R.string.empty_no_matching_admin else R.string.empty_no_admin_in_server)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredAdminList, key = { it.personaId }) { admin ->
                            AdminCard(
                                admin = admin,
                                onDelete = { onDeleteAdmin(admin) },
                                mode = mode,
                                accentColor = accentColor,
                                canDelete = canModifyMembers
                            )
                        }
                    }
                }
            }

            PullRefreshIndicator(
                refreshing = showPullRefreshIndicator,
                state = pullRefreshState,
                modifier = Modifier.align(Alignment.TopCenter),
                backgroundColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.primary
            )
        }

        // ═══════ 增减名单操作栏（固定底部）═══════
        AdminActionBar(
            modifier = Modifier.imePadding(),
            playerInput = playerInput,
            onInputChange = onPlayerInputChange,
            isLoading = isLoading,
            onAddAdmin = { onAddAdmin(playerInput) },
            onRemoveAdmin = { onRemoveAdmin(playerInput) },
            mode = mode,
            accentColor = accentColor,
            onAccentColor = onAccentColor,
            canModifyMembers = canModifyMembers,
            readOnlyReason = readOnlyReason
        )
    }
}

// ──────────────────────────────────────
// 管理员卡片 (Material 3 容器风格)
// ──────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AdminCard(
    admin: EAApiService.AdminInfo,
    onDelete: () -> Unit,
    mode: MemberListMode = MemberListMode.ADMIN,
    accentColor: Color = Color(0xFFF5C451),
    canDelete: Boolean = true
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val appToast = LocalAppToast.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = {},
                onLongClick = if (canDelete) onDelete else null
            ),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        ),
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 头像徽章
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = admin.displayName.take(2).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (mode == MemberListMode.ADMIN) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            accentColor
                        }
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            // 名字与 PID
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = admin.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = stringResource(R.string.label_pid_prefix, admin.personaId),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.width(6.dp))

            // 复制 PID 按钮
            IconButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(admin.personaId.toString()))
                    appToast.show(context.getString(R.string.toast_copied_pid, admin.personaId), AppToastType.SUCCESS)
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = stringResource(R.string.cd_copy_pid),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            // 删除按钮（非服务器拥有者在管理员模式下隐藏）
            if (canDelete) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PersonRemove,
                        contentDescription = stringResource(R.string.cd_remove_admin),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

// ──────────────────────────────────────
// 增减管理员操作栏 (Material 3 高架底栏)
// ──────────────────────────────────────

@Composable
private fun AdminActionBar(
    modifier: Modifier = Modifier,
    playerInput: String,
    onInputChange: (String) -> Unit,
    isLoading: Boolean,
    onAddAdmin: () -> Unit,
    onRemoveAdmin: () -> Unit,
    mode: MemberListMode = MemberListMode.ADMIN,
    accentColor: Color = Color(0xFFF5C451),
    onAccentColor: Color = Color(0xFF382800),
    canModifyMembers: Boolean = true,
    readOnlyReason: String? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 4.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // 输入搜索框
            OutlinedTextField(
                value = playerInput,
                onValueChange = { onInputChange(it.replace("\n", "")) },
                placeholder = {
                    Text(
                        stringResource(R.string.placeholder_search_or_input_player),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (playerInput.isNotEmpty()) {
                        IconButton(
                            onClick = { onInputChange("") },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.cd_clear_input),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )

            Spacer(Modifier.height(10.dp))

            if (!canModifyMembers) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = readOnlyReason ?: "仅服务器拥有者可执行增减操作",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
            // 动作按钮组
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAddAdmin,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !isLoading && playerInput.isNotBlank(),
                    colors = if (mode == MemberListMode.ADMIN) {
                        ButtonDefaults.buttonColors()
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = onAccentColor
                        )
                    }
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = if (mode == MemberListMode.ADMIN) MaterialTheme.colorScheme.onPrimary else onAccentColor
                        )
                    } else {
                        Icon(
                            if (mode == MemberListMode.BAN) Icons.Default.Block else Icons.Default.PersonAdd,
                            null,
                            Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when (mode) {
                                MemberListMode.ADMIN -> stringResource(R.string.btn_add_admin)
                                MemberListMode.VIP -> "添加 VIP"
                                MemberListMode.BAN -> "添加封禁"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onRemoveAdmin,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !isLoading && playerInput.isNotBlank(),
                    colors = if (mode == MemberListMode.BAN) {
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    } else {
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Default.PersonRemove, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when (mode) {
                                MemberListMode.ADMIN -> stringResource(R.string.btn_remove_admin)
                                MemberListMode.VIP -> "移除 VIP"
                                MemberListMode.BAN -> "解除封禁"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            }
        }
    }
}
