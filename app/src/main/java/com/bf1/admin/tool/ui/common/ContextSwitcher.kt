package com.bf1.admin.tool.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.bf1.admin.tool.data.local.entity.AccountEntity
import com.bf1.admin.tool.data.local.entity.ServerEntity

/**
 * 顶栏单行合并 Badge（仅挂载在 Tab 0「服务器管理」与 Tab 1「卡行动」）：
 * `[2字符头像] [服务器名前缀…] [⌄/⌃/🔒]`，点击向下展开无尖角右对齐悬浮菜单（方向 B）。
 */
@Composable
fun TopBarContextBadge(
    accounts: List<AccountEntity>,
    activeAccount: AccountEntity?,
    servers: List<ServerEntity>,
    activeServer: ServerEntity?,
    locked: Boolean,
    onSelectAccount: (AccountEntity) -> Unit,
    onSelectServer: (ServerEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val density = LocalDensity.current

    // 锁定状态变化时自动关闭弹窗
    LaunchedEffect(locked) {
        if (locked) expanded = false
    }

    val isEmpty = activeAccount == null || activeServer == null
    val avatarText = activeAccount?.name?.take(2)?.uppercase() ?: "?"
    val labelText = when {
        activeAccount == null -> "未登录"
        activeServer == null -> "暂无服务器"
        else -> activeServer.serverName
    }

    val badgeFill = when {
        locked -> MaterialTheme.colorScheme.surfaceContainer
        expanded -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val badgeBorderColor = when {
        expanded && !locked -> MaterialTheme.colorScheme.primary
        isEmpty -> MaterialTheme.colorScheme.outline
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val badgeBorderWidth = if (expanded && !locked) 1.5.dp else 1.dp

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = badgeFill,
            border = BorderStroke(badgeBorderWidth, badgeBorderColor),
            modifier = Modifier
                .height(34.dp)
                .alpha(if (locked) 0.78f else 1f)
                .clip(RoundedCornerShape(18.dp))
                .clickable(enabled = !locked) { expanded = !expanded }
        ) {
            Row(
                modifier = Modifier.padding(start = 5.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = when {
                        activeAccount == null -> MaterialTheme.colorScheme.surfaceVariant
                        locked -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = avatarText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                activeAccount == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                locked -> MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.onPrimary
                            }
                        )
                    }
                }
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (expanded) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isEmpty || locked) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 104.dp)
                )
                Icon(
                    imageVector = when {
                        locked -> Icons.Default.Lock
                        expanded -> Icons.Default.KeyboardArrowUp
                        else -> Icons.Default.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = if (expanded && !locked) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(if (locked) 13.dp else 20.dp)
                )
            }
        }

        if (expanded && !locked) {
            val popOffsetY = with(density) { 42.dp.roundToPx() } // 34dp badge + 8dp 呼吸间隙，右边缘精准对齐
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(x = 0, y = popOffsetY),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true)
            ) {
                ContextPopoverContent(
                    accounts = accounts,
                    activeAccount = activeAccount,
                    servers = servers,
                    activeServer = activeServer,
                    onSelectAccount = { account ->
                        expanded = false
                        if (account.id != activeAccount?.id) {
                            onSelectAccount(account)
                        }
                    },
                    onSelectServer = { server ->
                        expanded = false
                        if (server.id != activeServer?.id) {
                            onSelectServer(server)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ContextPopoverContent(
    accounts: List<AccountEntity>,
    activeAccount: AccountEntity?,
    servers: List<ServerEntity>,
    activeServer: ServerEntity?,
    onSelectAccount: (AccountEntity) -> Unit,
    onSelectServer: (ServerEntity) -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val bgColor = MaterialTheme.colorScheme.surfaceContainerHigh

    // 当前账号置顶显示，其余按原序排列
    val sortedAccounts = remember(accounts, activeAccount?.id) {
        val active = accounts.firstOrNull { it.id == activeAccount?.id }
        val others = accounts.filter { it.id != activeAccount?.id }
        if (active != null) listOf(active) + others else others
    }

    Surface(
        modifier = Modifier
            .width(240.dp)
            .shadow(elevation = 14.dp, shape = shape, clip = false),
        shape = shape,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp)
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "切换账号",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
            if (sortedAccounts.isEmpty()) {
                Text(
                    text = "暂无账号，请前往「设置」登录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                )
            } else {
                sortedAccounts.forEach { account ->
                    val isSelected = account.id == activeAccount?.id
                    val displayId = if (account.name.length > 10) {
                        account.name.take(9) + "…"
                    } else {
                        account.name
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else Color.Transparent
                            )
                            .clickable { onSelectAccount(account) }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = account.name.take(2).uppercase(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        Text(
                            text = displayId,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = "当前",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Text(
                text = "绑定服务器 (${servers.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
            if (servers.isEmpty()) {
                Text(
                    text = "暂无绑定服务器，请前往「设置」添加",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                )
            } else {
                servers.forEach { server ->
                    val isSelected = server.id == activeServer?.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else Color.Transparent
                            )
                            .clickable { onSelectServer(server) }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Dns,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = server.serverName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "SID: ${server.serverId}",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 极简居中加载 Modal（「切换中…」/「更新中…」）。 */
@Composable
fun MinimalLoadingModal(text: String) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 12.dp,
            modifier = Modifier.size(width = 164.dp, height = 140.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(36.dp),
                    strokeWidth = 3.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/** 二级页面顶部统一只读上下文行（防编辑途中误切服丢草稿）。 */
@Composable
fun ReadOnlyContextRow(
    accountName: String?,
    serverName: String?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
        )
        Text(
            text = "当前：${serverName ?: "未选择服务器"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
