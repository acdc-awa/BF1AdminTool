package com.bf1.admin.tool.ui.serverconfig

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bf1.admin.tool.R
import com.bf1.admin.tool.serverconfig.Bf1Catalog
import com.bf1.admin.tool.serverconfig.CustomGameSettings
import com.bf1.admin.tool.serverconfig.CustomGameSettingsCatalog
import com.bf1.admin.tool.serverconfig.RotationItem
import com.bf1.admin.tool.serverconfig.RuleOption
import com.bf1.admin.tool.serverconfig.RuleToggleGroup
import com.bf1.admin.tool.serverconfig.ScaleGroupDef
import com.bf1.admin.tool.serverconfig.ServerConfigValidator
import com.bf1.admin.tool.serverconfig.SimpleToTraditionalConverter
import com.bf1.admin.tool.ui.admin.AdminViewModel
import com.bf1.admin.tool.ui.common.AppToastType
import com.bf1.admin.tool.ui.common.LocalAppToast
import com.bf1.admin.tool.ui.common.MinimalLoadingModal
import com.bf1.admin.tool.ui.common.ReadOnlyContextRow
import kotlin.math.roundToInt

/**
 * 「服务器配置」独立二级页（严格对齐定稿 Penpot 原型）：
 * - 固定底栏（「重置改动」+「更新服务器」）挂在 Scaffold.bottomBar，不随页面滚动；
 * - 界面全部使用简体中文且隐藏全部内部字段名；
 * - 「杂项规则」采用双列紧凑 Toggle 网格；
 * - 提交时所有模式统一弹出「确认更新？」，确认后显示极简「更新中…」，假人保活逻辑在后台静默处理。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerConfigScreen(
    adminViewModel: AdminViewModel,
    onBack: () -> Unit,
    configViewModel: ServerConfigViewModel = viewModel()
) {
    val activeAccount by adminViewModel.activeAccount.collectAsState()
    val activeServer by adminViewModel.activeServer.collectAsState()
    val isCardToolRunning by configViewModel.isCardToolRunning.collectAsState()

    val isLoading by configViewModel.isLoading.collectAsState()
    val isUpdating by configViewModel.isUpdating.collectAsState()
    val loadError by configViewModel.loadError.collectAsState()
    val original by configViewModel.original.collectAsState()
    val draft by configViewModel.draft.collectAsState()

    val appToast = LocalAppToast.current
    var showConfirmDialog by remember { mutableStateOf(false) }

    // 折叠面板状态（基本信息始终展开；其余默认折叠保持首屏清爽）
    var mapRotationExpanded by remember { mutableStateOf(false) }
    var showMapPicker by remember { mutableStateOf(false) }
    var selectedPickerMapCode by remember { mutableStateOf(Bf1Catalog.ALL_MAPS.first().code) }

    var kitsExpanded by remember { mutableStateOf(false) }
    var vehiclesExpanded by remember { mutableStateOf(false) }
    var weaponsExpanded by remember { mutableStateOf(false) }
    var miscExpanded by remember { mutableStateOf(false) }
    var scalesExpanded by remember { mutableStateOf(false) }
    var passwordExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(activeServer?.id) {
        configViewModel.loadIfNeeded(activeServer)
    }

    LaunchedEffect(Unit) {
        configViewModel.message.collect { appToast.show(it) }
    }

    val scope = rememberCoroutineScope()

    // 极简「更新中…」Modal（假人占位/切图/离服全在后台静默完成）
    if (isUpdating) {
        MinimalLoadingModal(text = "更新中…")
    }

    // 通用极简「确认更新？」Modal（所有模式统一）
    if (showConfirmDialog && activeServer != null) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = "确认更新？",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "将当前配置同步至服务器，确认继续？",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        activeServer?.let { configViewModel.submitUpdate(it) }
                    },
                    shape = RoundedCornerShape(19.dp)
                ) {
                    Text("确认", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) {
                    Text("取消", fontWeight = FontWeight.SemiBold)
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
                        text = stringResource(R.string.title_server_config),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(
                        onClick = { configViewModel.load(activeServer) },
                        enabled = !isLoading && !isUpdating && activeServer != null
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
        },
        // 固定吸底操作栏（不随页面滚动）
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp
            ) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { configViewModel.resetDraftToOriginal() },
                            enabled = draft != null && !isUpdating,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(Icons.Default.Restore, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重置改动", fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = {
                                val err = configViewModel.validateBeforeConfirm()
                                if (err != null) {
                                    appToast.show(err, AppToastType.ERROR)
                                } else {
                                    showConfirmDialog = true
                                }
                            },
                            enabled = draft != null && !isUpdating && !isLoading,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Icon(Icons.Default.CloudUpload, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("更新服务器", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ReadOnlyContextRow(
                accountName = activeAccount?.name,
                serverName = activeServer?.serverName
            )

            // 卡行动运行中互斥提示条
            if (isCardToolRunning) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Error,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "卡行动正在运行中，请先停止任务后再更新服务器。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            when {
                isLoading && draft == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 80.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = "正在加载服务器配置…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                loadError != null && draft == null -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = loadError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            Button(onClick = { configViewModel.load(activeServer) }) {
                                Text("重试")
                            }
                        }
                    }
                }
                draft != null && original != null -> {
                    val cur = draft!!
                    val orig = original!!

                    // ═══════ 1. 基本信息（始终展开，严格对齐定稿文案与计数）═══════
                    BasicInfoCard(
                        name = cur.name,
                        originalName = orig.name,
                        description = cur.description,
                        onNameChange = configViewModel::updateName,
                        onDescriptionChange = configViewModel::updateDescription
                    )

                    // ═══════ 2. 地图轮换（可折叠 + 左上角 + 级联双栏选择）═══════
                    MapRotationCard(
                        rotation = cur.rotation,
                        expanded = mapRotationExpanded,
                        onToggleExpand = { mapRotationExpanded = !mapRotationExpanded },
                        showPicker = showMapPicker,
                        onTogglePicker = {
                            if (!mapRotationExpanded) mapRotationExpanded = true
                            showMapPicker = !showMapPicker
                        },
                        selectedPickerMapCode = selectedPickerMapCode,
                        onSelectPickerMap = { selectedPickerMapCode = it },
                        onPickMode = { mapCode, gameMode ->
                            configViewModel.appendMapMode(mapCode, gameMode)
                        },
                        onMoveUp = configViewModel::moveMapUp,
                        onMoveDown = configViewModel::moveMapDown,
                        onRemove = configViewModel::removeMapAt
                    )

                    val hasPassword = cur.password.isNotEmpty()
                    val hasCustomChanges = hasPassword || cur.customSettings.hasCustomModifications()
                    val warningAccent = customWarningAccent()
                    val warningContainer = customWarningContainer()

                    // ═══════ 自定义配置标题行 + 恢复默认主按钮 ═══════
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, start = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "自定义配置",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { configViewModel.resetToOfficialDefaults() },
                            enabled = hasCustomChanges && !isUpdating,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Restore,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "恢复默认",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // 偏离默认配置时的「自订」提示条（含密码与全部自定义规则）
                    AnimatedVisibility(
                        visible = hasCustomChanges,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = warningContainer,
                            border = BorderStroke(1.dp, warningAccent.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = warningAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "自定义配置已修改，服务器类型将变为「自订」",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = warningAccent
                                )
                            }
                        }
                    }

                    // ═══════ 3. 服务器密码（置于自定义配置第一栏，避免输入法遮挡）═══════
                    var showPassword by remember { mutableStateOf(false) }
                    CollapsibleRuleCard(
                        title = "服务器密码",
                        subtitle = if (hasPassword) "已设置密码" else "默认",
                        isModified = hasPassword,
                        expanded = passwordExpanded,
                        onToggle = { passwordExpanded = !passwordExpanded }
                    ) {
                        OutlinedTextField(
                            value = cur.password,
                            onValueChange = configViewModel::updatePassword,
                            placeholder = { Text("留空即无密码") },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            colors = if (hasPassword) {
                                OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = warningAccent,
                                    unfocusedBorderColor = warningAccent.copy(alpha = 0.7f)
                                )
                            } else {
                                OutlinedTextFieldDefaults.colors()
                            },
                            trailingIcon = {
                                Row {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = null
                                        )
                                    }
                                    if (cur.password.isNotEmpty()) {
                                        IconButton(onClick = { configViewModel.updatePassword("") }) {
                                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_clear_input))
                                        }
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // ═══════ 4. 兵种（5 个可见 Checkbox，5~9 隐藏保留）═══════
                    val kitsDiffs = cur.customSettings.diffLabels(RuleToggleGroup.KITS)
                    CollapsibleRuleCard(
                        title = "兵种",
                        subtitle = formatDiffSubtitle(kitsDiffs),
                        isModified = kitsDiffs.isNotEmpty(),
                        expanded = kitsExpanded,
                        onToggle = { kitsExpanded = !kitsExpanded }
                    ) {
                        CheckboxGrid(
                            options = CustomGameSettingsCatalog.VISIBLE_KITS,
                            settings = cur.customSettings,
                            group = RuleToggleGroup.KITS,
                            onToggle = { key, on -> configViewModel.toggleRule(RuleToggleGroup.KITS, key, on) }
                        )
                    }

                    // ═══════ 5. 载具（2 个 Toggle）═══════
                    val vehiclesDiffs = cur.customSettings.diffLabels(RuleToggleGroup.VEHICLES)
                    CollapsibleRuleCard(
                        title = "载具",
                        subtitle = formatDiffSubtitle(vehiclesDiffs),
                        isModified = vehiclesDiffs.isNotEmpty(),
                        expanded = vehiclesExpanded,
                        onToggle = { vehiclesExpanded = !vehiclesExpanded }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CustomGameSettingsCatalog.VEHICLES.forEach { opt ->
                                val checked = cur.customSettings.isEnabled(RuleToggleGroup.VEHICLES, opt.key)
                                val modified = cur.customSettings.isModifiedFromDefault(RuleToggleGroup.VEHICLES, opt.key)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (modified) warningContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = if (modified) BorderStroke(1.dp, warningAccent.copy(alpha = 0.65f)) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { configViewModel.toggleRule(RuleToggleGroup.VEHICLES, opt.key, !checked) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = opt.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = if (modified) warningAccent else MaterialTheme.colorScheme.onSurface
                                        )
                                        Switch(
                                            checked = checked,
                                            onCheckedChange = { configViewModel.toggleRule(RuleToggleGroup.VEHICLES, opt.key, it) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ═══════ 6. 武器类别（10 个 Checkbox，双列）═══════
                    val weaponDiffs = cur.customSettings.diffLabels(RuleToggleGroup.WEAPON_CLASSES)
                    CollapsibleRuleCard(
                        title = "武器类别",
                        subtitle = formatDiffSubtitle(weaponDiffs),
                        isModified = weaponDiffs.isNotEmpty(),
                        expanded = weaponsExpanded,
                        onToggle = { weaponsExpanded = !weaponsExpanded }
                    ) {
                        CheckboxGrid(
                            options = CustomGameSettingsCatalog.WEAPON_CLASSES,
                            settings = cur.customSettings,
                            group = RuleToggleGroup.WEAPON_CLASSES,
                            onToggle = { key, on -> configViewModel.toggleRule(RuleToggleGroup.WEAPON_CLASSES, key, on) }
                        )
                    }

                    // ═══════ 7. 杂项规则（21 项，双列紧凑 Toggle 网格，纯中文）═══════
                    val miscDiffs = cur.customSettings.diffLabels(RuleToggleGroup.MISC)
                    CollapsibleRuleCard(
                        title = "杂项规则",
                        subtitle = formatDiffSubtitle(miscDiffs),
                        isModified = miscDiffs.isNotEmpty(),
                        expanded = miscExpanded,
                        onToggle = { miscExpanded = !miscExpanded }
                    ) {
                        MiscToggleGrid(
                            options = CustomGameSettingsCatalog.MISC,
                            settings = cur.customSettings,
                            onToggle = { key, on -> configViewModel.toggleRule(RuleToggleGroup.MISC, key, on) }
                        )
                    }

                    // ═══════ 8. 比例档位（5 组离散刻度滑块，纯中文，无内部键名）═══════
                    val scaleDiffs = cur.customSettings.scaleDiffLabels()
                    CollapsibleRuleCard(
                        title = "比例档位",
                        subtitle = formatDiffSubtitle(scaleDiffs),
                        isModified = scaleDiffs.isNotEmpty(),
                        expanded = scalesExpanded,
                        onToggle = { scalesExpanded = !scalesExpanded }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            CustomGameSettingsCatalog.SCALE_GROUPS.forEach { group ->
                                ScaleSliderRow(
                                    group = group,
                                    selectedIndex = cur.customSettings.selectedScaleIndex(group),
                                    isModified = cur.customSettings.isScaleModifiedFromDefault(group),
                                    onSelectIndex = { idx ->
                                        configViewModel.selectScale(group, group.options[idx].key)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun BasicInfoCard(
    name: String,
    originalName: String,
    description: String,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit
) {
    val nameError = ServerConfigValidator.validateName(name, originalName)
    val nameBytes = ServerConfigValidator.utf8ByteLength(name)
    val convertedDesc = remember(description) { SimpleToTraditionalConverter.convert(description) }
    val descChars = convertedDesc.length
    val descBytes = ServerConfigValidator.utf8ByteLength(convertedDesc)
    val descOverLimit = descChars > ServerConfigValidator.MAX_DESC_CHARS ||
        descBytes > ServerConfigValidator.MAX_DESC_BYTES

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "基本信息",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // 服务器名称（严格对齐用户定稿文案）
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "服务器名称",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = onNameChange,
                    singleLine = true,
                    isError = nameError != null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = nameError ?: "仅限英文、数字及符号",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (nameError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$nameBytes / ${ServerConfigValidator.MAX_NAME_BYTES}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (nameBytes > ServerConfigValidator.MAX_NAME_BYTES) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 服务器简介（严格对齐用户定稿：无左侧简转繁提示，仅右侧计数）
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "服务器简介",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = onDescriptionChange,
                    minLines = 2,
                    maxLines = 5,
                    isError = descOverLimit,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = "$descChars/${ServerConfigValidator.MAX_DESC_CHARS} 字 · $descBytes/${ServerConfigValidator.MAX_DESC_BYTES} B",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (descOverLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MapRotationCard(
    rotation: List<RotationItem>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    showPicker: Boolean,
    onTogglePicker: () -> Unit,
    selectedPickerMapCode: String,
    onSelectPickerMap: (String) -> Unit,
    onPickMode: (String, String) -> Unit,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit,
    onRemove: (Int) -> Unit
) {
    val summary = remember(rotation) {
        if (rotation.isEmpty()) "暂未添加地图"
        else rotation.take(3).joinToString(" · ") { Bf1Catalog.mapDisplayZhCn(it.mapCode) } +
            if (rotation.size > 3) " …" else ""
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 左上角 + 按钮：打开/收起级联双栏地图模式选择器
                FilledIconButton(
                    onClick = onTogglePicker,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(38.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (showPicker) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (showPicker) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Icon(
                        imageVector = if (showPicker) Icons.Default.Close else Icons.Default.Add,
                        contentDescription = "添加地图"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "地图轮换",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "${rotation.size} 张",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // 级联双栏选择器（左：32 张简体地图；右：该地图允许模式，纯中文无代号）
                    AnimatedVisibility(visible = showPicker) {
                        CascadingMapModePicker(
                            selectedMapCode = selectedPickerMapCode,
                            onSelectMap = onSelectPickerMap,
                            onPickMode = onPickMode
                        )
                    }

                    Text(
                        text = "已选图池（${rotation.size} 项）",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (rotation.isEmpty()) {
                        Text(
                            text = "点击左上角 + 添加地图与模式",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            rotation.forEachIndexed { idx, item ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = "${idx + 1}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = Bf1Catalog.mapDisplayZhCn(item.mapCode),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = Bf1Catalog.modeDisplayZhCn(item.gameMode),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMoveUp(idx) },
                                            enabled = idx > 0,
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(Icons.Default.KeyboardArrowUp, "上移", Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            onClick = { onMoveDown(idx) },
                                            enabled = idx < rotation.lastIndex,
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(Icons.Default.KeyboardArrowDown, "下移", Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            onClick = { onRemove(idx) },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                "删除",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CascadingMapModePicker(
    selectedMapCode: String,
    onSelectMap: (String) -> Unit,
    onPickMode: (String, String) -> Unit
) {
    val allowedModes = remember(selectedMapCode) {
        Bf1Catalog.allowedModesForMap(selectedMapCode)
    }
    val selectedMapName = remember(selectedMapCode) {
        Bf1Catalog.mapDisplayZhCn(selectedMapCode)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(290.dp)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            // 左栏：32 张地图（简体中文）
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "选择地图（${Bf1Catalog.ALL_MAPS.size} 张）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Bf1Catalog.ALL_MAPS.forEach { map ->
                    val isSelected = map.code.equals(selectedMapCode, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { onSelectMap(map.code) }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = map.zhCn,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(
                                Icons.Default.ChevronRight,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 右栏：该地图可用模式（简体中文，无内部代号）
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "可用模式 · $selectedMapName",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
                allowedModes.forEach { mode ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPickMode(selectedMapCode, mode.rspCode) }
                    ) {
                        Text(
                            text = mode.zhCn,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                        )
                    }
                }
                Text(
                    text = "点击模式即追加到\n下方图池末尾",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun CollapsibleRuleCard(
    title: String,
    subtitle: String,
    isModified: Boolean = false,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val warningAccent = customWarningAccent()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isModified) warningAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
private fun CheckboxGrid(
    options: List<RuleOption>,
    settings: CustomGameSettings,
    group: RuleToggleGroup,
    onToggle: (String, Boolean) -> Unit
) {
    val warningAccent = customWarningAccent()
    val warningContainer = customWarningContainer()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { opt ->
                    val checked = settings.isEnabled(group, opt.key)
                    val modified = settings.isModifiedFromDefault(group, opt.key)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            modified -> warningContainer
                            checked -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        border = if (modified) BorderStroke(1.dp, warningAccent.copy(alpha = 0.65f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onToggle(opt.key, !checked) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggle(opt.key, it) },
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (checked || modified) FontWeight.SemiBold else FontWeight.Normal,
                                color = when {
                                    modified -> warningAccent
                                    checked -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** 双列紧凑 Toggle 网格（对齐定稿 Penpot `杂项规则` 卡片，纯中文无内部键名）。 */
@Composable
private fun MiscToggleGrid(
    options: List<RuleOption>,
    settings: CustomGameSettings,
    onToggle: (String, Boolean) -> Unit
) {
    val warningAccent = customWarningAccent()
    val warningContainer = customWarningContainer()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { opt ->
                    val checked = settings.isEnabled(RuleToggleGroup.MISC, opt.key)
                    val modified = settings.isModifiedFromDefault(RuleToggleGroup.MISC, opt.key)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (modified) warningContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = if (modified) BorderStroke(1.dp, warningAccent.copy(alpha = 0.65f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onToggle(opt.key, !checked) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 10.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (modified) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (modified) warningAccent else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(4.dp))
                            CompactToggleSwitch(checked = checked)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CompactToggleSwitch(checked: Boolean) {
    val trackColor = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest
    val thumbColor = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 22.dp)
            .clip(CircleShape)
            .background(trackColor)
            .then(
                if (!checked) Modifier.background(Color.Transparent) else Modifier
            ),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        if (!checked) {
            Surface(
                shape = CircleShape,
                color = Color.Transparent,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxSize()
            ) {}
        }
        Box(
            modifier = Modifier
                .padding(horizontal = 3.dp)
                .size(if (checked) 16.dp else 12.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@Composable
private fun ScaleSliderRow(
    group: ScaleGroupDef,
    selectedIndex: Int,
    isModified: Boolean,
    onSelectIndex: (Int) -> Unit
) {
    val maxIdx = group.options.lastIndex
    val curLabel = group.options.getOrNull(selectedIndex)?.label.orEmpty()
    val warningAccent = customWarningAccent()
    val warningContainer = customWarningContainer()

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = group.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isModified) warningAccent else MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isModified) warningContainer else MaterialTheme.colorScheme.primaryContainer,
                border = if (isModified) BorderStroke(1.dp, warningAccent.copy(alpha = 0.7f)) else null
            ) {
                Text(
                    text = curLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isModified) warningAccent else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Slider(
            value = selectedIndex.toFloat(),
            onValueChange = { raw ->
                val snapped = raw.roundToInt().coerceIn(0, maxIdx)
                if (snapped != selectedIndex) onSelectIndex(snapped)
            },
            valueRange = 0f..maxIdx.toFloat(),
            steps = (maxIdx - 1).coerceAtLeast(0),
            colors = if (isModified) {
                SliderDefaults.colors(
                    thumbColor = warningAccent,
                    activeTrackColor = warningAccent
                )
            } else {
                SliderDefaults.colors()
            },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            group.options.forEachIndexed { i, opt ->
                val isCurrent = i == selectedIndex
                Text(
                    text = opt.label,
                    fontSize = 10.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isCurrent && isModified -> warningAccent
                        isCurrent -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

private fun formatDiffSubtitle(diffs: List<String>): String =
    if (diffs.isEmpty()) "默认" else diffs.joinToString(" · ")

@Composable
private fun customWarningAccent(): Color =
    if (isSystemInDarkTheme()) Color(0xFFF5C451) else Color(0xFF9A6700)

@Composable
private fun customWarningContainer(): Color =
    if (isSystemInDarkTheme()) Color(0xFF2B2210) else Color(0xFFFFF8E1)
