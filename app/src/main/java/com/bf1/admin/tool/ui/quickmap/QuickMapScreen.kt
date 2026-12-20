package com.bf1.admin.tool.ui.quickmap

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bf1.admin.tool.R
import com.bf1.admin.tool.serverconfig.Bf1Catalog
import com.bf1.admin.tool.serverconfig.RotationItem
import com.bf1.admin.tool.ui.admin.AdminViewModel
import com.bf1.admin.tool.ui.common.LocalAppToast
import com.bf1.admin.tool.ui.common.ReadOnlyContextRow

private data class PendingMapSwitch(
    val index: Int,
    val mapName: String,
    val modeName: String,
    val isCurrent: Boolean
)

/**
 * 「快速切图」二级页（从 Hub 工作台卡片进入）。
 * 以双列 16:9 地图缩略图网格展示服务器轮换表，高亮当前运行地图，点击弹二次确认，确认后直接 Toast 提示。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun QuickMapScreen(
    adminViewModel: AdminViewModel,
    onBack: () -> Unit,
    quickMapViewModel: QuickMapViewModel = viewModel()
) {
    val appToast = LocalAppToast.current
    val activeAccount by adminViewModel.activeAccount.collectAsState()
    val activeServer by adminViewModel.activeServer.collectAsState()
    val uiState by quickMapViewModel.uiState.collectAsState()
    val isRefreshing by quickMapViewModel.isRefreshing.collectAsState()

    var pendingSwitch by remember { mutableStateOf<PendingMapSwitch?>(null) }

    LaunchedEffect(activeServer?.id) {
        quickMapViewModel.load(activeServer, forceRefresh = false)
    }

    // ═══════ 二次确认弹窗 ═══════
    pendingSwitch?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingSwitch = null },
            shape = RoundedCornerShape(28.dp),
            title = {
                Text(
                    text = if (target.isCurrent) {
                        "确认重开当前地图？"
                    } else {
                        "确认切换至 ${target.mapName}？"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                val modeLabel = if (target.modeName.endsWith("模式")) target.modeName else "${target.modeName}模式"
                Text(
                    text = if (target.isCurrent) {
                        "预计行为：\n服务器重新加载地图：${target.mapName}[$modeLabel]"
                    } else {
                        "预计行为：\n服务器切换到：${target.mapName}[$modeLabel]"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val server = activeServer
                        pendingSwitch = null
                        if (server != null) {
                            quickMapViewModel.switchTo(
                                server = server,
                                levelIndex = target.index,
                                mapDisplayName = target.mapName
                            ) { msg ->
                                appToast.show(msg)
                            }
                        }
                    }
                ) {
                    Text(if (target.isCurrent) "确认重开" else "确认切换")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingSwitch = null }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    val pullRefreshState = rememberPullRefreshState(
        refreshing = isRefreshing && uiState is QuickMapUiState.Ready,
        onRefresh = { quickMapViewModel.load(activeServer, forceRefresh = true) }
    )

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
                        text = "快速切图",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(
                        onClick = { quickMapViewModel.load(activeServer, forceRefresh = true) },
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

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pullRefresh(pullRefreshState, enabled = activeServer != null)
            ) {
                when (val state = uiState) {
                    is QuickMapUiState.NoServer -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "请先在「设置」中绑定并选择服务器",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is QuickMapUiState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "正在加载服务器地图轮换…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    is QuickMapUiState.Error -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Spacer(Modifier.height(14.dp))
                                FilledTonalButton(
                                    onClick = { quickMapViewModel.load(activeServer, forceRefresh = true) }
                                ) {
                                    Text("重试")
                                }
                            }
                        }
                    }
                    is QuickMapUiState.Ready -> {
                        val snapshot = state.snapshot
                        val isLiveOps = snapshot.liveMapMode.equals("BreakthroughLarge", ignoreCase = true)

                        if (snapshot.rotation.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Default.Map,
                                        contentDescription = null,
                                        modifier = Modifier.size(44.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = "当前服务器暂无轮换地图",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // 顶栏统计标题（跨两列）
                                item(span = { GridItemSpan(2) }) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "地图轮换",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .defaultMinSize(minWidth = 26.dp, minHeight = 20.dp)
                                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "${snapshot.rotation.size}",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "点击卡片切换地图",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                itemsIndexed(
                                    items = snapshot.rotation,
                                    key = { index, item -> "${index}_${item.mapCode}_${item.gameMode}" }
                                ) { index, item ->
                                    val isCurrent = index == snapshot.currentIndex
                                    val mapName = Bf1Catalog.mapDisplayZhCn(item.mapCode)
                                    val modeName = if (isLiveOps && item.gameMode.equals("AA0", ignoreCase = true)) {
                                        "行动模式"
                                    } else {
                                        Bf1Catalog.modeDisplayZhCn(item.gameMode)
                                    }
                                    MapRotationGridCard(
                                        index = index,
                                        item = item,
                                        mapName = mapName,
                                        modeName = modeName,
                                        isCurrent = isCurrent,
                                        onClick = {
                                            pendingSwitch = PendingMapSwitch(
                                                index = index,
                                                mapName = mapName,
                                                modeName = modeName,
                                                isCurrent = isCurrent
                                            )
                                        }
                                    )
                                }

                                // 底部温和提示（跨两列）
                                item(span = { GridItemSpan(2) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "提示：点击当前高亮地图可重开本局",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                PullRefreshIndicator(
                    refreshing = isRefreshing && uiState is QuickMapUiState.Ready,
                    state = pullRefreshState,
                    modifier = Modifier.align(Alignment.TopCenter),
                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun MapRotationGridCard(
    index: Int,
    item: RotationItem,
    mapName: String,
    modeName: String,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    val drawableRes = remember(item.mapCode) { MapThumbnailCatalog.drawableFor(item.mapCode) }
    val cardColor = if (isCurrent) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val borderStroke = if (isCurrent) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
        border = borderStroke,
        tonalElevation = if (isCurrent) 2.dp else 1.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 16:9 地图缩略图区
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                if (drawableRes != null) {
                    Image(
                        painter = painterResource(id = drawableRes),
                        contentDescription = mapName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // 左上角轮换序号徽章 (#1)
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xC810131A)
                ) {
                    Text(
                        text = "#${index + 1}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE2E2E9),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                // 右上角「当前」高亮徽章
                if (isCurrent) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = "当前",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // 底部地图名 + 模式名
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = mapName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = modeName,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
