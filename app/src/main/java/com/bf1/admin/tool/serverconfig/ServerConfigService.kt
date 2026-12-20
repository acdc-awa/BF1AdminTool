package com.bf1.admin.tool.serverconfig

import com.bf1.admin.tool.blaze.BlazeClient
import com.bf1.admin.tool.blaze.BlazeSocket
import com.bf1.admin.tool.cardtool.ServerSlots
import com.bf1.admin.tool.cardtool.ServerState
import com.bf1.admin.tool.data.local.entity.ServerEntity
import com.bf1.admin.tool.data.remote.CardToolApiService
import com.bf1.admin.tool.data.remote.GatewayError
import com.bf1.admin.tool.data.remote.RspServerFullDetails
import com.bf1.admin.tool.data.repository.ServerRefreshResult
import com.bf1.admin.tool.data.repository.ServerRefreshService
import com.bf1.admin.tool.data.repository.ServerRepository
import com.bf1.admin.tool.data.session.CredentialManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Hub 工作台首页实时状态摘要。 */
data class LiveServerStatus(
    val gameId: String,
    val mapZhCn: String,
    val modeZhCn: String,
    val mapCodeSubtitle: String,
    val mapMode: String,
    val slots: ServerSlots,
    val updatedAtMs: Long
)

/** 「快速切图」二级页快照：权威轮换表 + 当前运行地图索引。 */
data class QuickMapSnapshot(
    val serverId: String,
    val persistedGameId: String,
    val gameId: String,
    val liveMapCode: String,
    val liveMapMode: String,
    val rotation: List<RotationItem>,
    val currentIndex: Int
)

/** 从 RSP.getServerDetails 拉取的权威可编辑基准快照。 */
data class LoadedServerConfig(
    val serverId: String,
    val gameId: String,
    val persistedGameId: String,
    val name: String,
    val description: String,
    val password: String,
    val rotationId: String,
    val rotationName: String,
    val rotationDescription: String,
    val rotationMod: String,
    val rotationType: String,
    val rotation: List<RotationItem>,
    val customSettings: CustomGameSettings
)

/** 用户当前编辑态草稿。 */
data class ServerConfigDraft(
    val name: String,
    val description: String,
    val password: String,
    val rotation: List<RotationItem>,
    val customSettings: CustomGameSettings
) {
    companion object {
        fun fromLoaded(loaded: LoadedServerConfig): ServerConfigDraft = ServerConfigDraft(
            name = loaded.name,
            description = loaded.description,
            password = loaded.password,
            rotation = loaded.rotation,
            customSettings = loaded.customSettings
        )
    }
}

sealed class UpdateServerResult {
    data class Success(val updatedServerName: String) : UpdateServerResult()
    data class Error(val message: String) : UpdateServerResult()
}

/**
 * 服务器配置更新与实时状态查询服务。
 *
 * - 所有网关 sessionId 与 Blaze authCode 一律经 [CredentialManager] 生产；
 * - 行动模式（BreakthroughLarge）更新后必须在服内有人状态下立即调用 `RSP.chooseLevel(levelIndex = 0)`
 *   触发配置生效，避免后续空闲重载时掉成空中突袭：
 *   - 无人行动服：后台静默 Blaze 直连进服占位 → 轮询确认占槽 → `RSP.updateServer` → 过滤 banner 500 伪报错 →
 *     延时 1.5s 回查确认 → `RSP.chooseLevel(0)` + 延时 3s → `Game.leaveGame` + 关闭 Socket；
 *   - 有人行动服：`RSP.updateServer` → 延时 1.5s 回查确认 → 立即 `RSP.chooseLevel(0)`。
 * - 若卡行动任务正在运行，立即拦截，避免同账号 Blaze 互踢。
 */
class ServerConfigService(
    private val credentialManager: CredentialManager,
    private val cardToolApi: CardToolApiService,
    private val serverRepository: ServerRepository,
    private val serverRefreshService: ServerRefreshService,
    private val isCardToolRunning: StateFlow<Boolean>
) {
    /** 拉取 Hub 首页「服务器实时状态」摘要卡数据。 */
    suspend fun fetchLiveStatus(server: ServerEntity): LiveServerStatus {
        val resolvedServer = resolveLatestServer(server)
        val gameId = resolvedServer.gameId.orEmpty()
        if (gameId.length != 14) {
            throw IllegalStateException("未能获取有效的服务器 GameID")
        }
        val state = credentialManager.withActiveSession { sessionId ->
            withContext(Dispatchers.IO) {
                cardToolApi.getServerDetails(sessionId, gameId)
            }
        }
        val liveMapCode = state.currentMapCode
        val mapZh = when {
            liveMapCode.isNotBlank() -> Bf1Catalog.findMapByCode(liveMapCode)?.zhCn
                ?: state.mapNamePretty.ifBlank { liveMapCode }
            state.mapNamePretty.isNotBlank() -> state.mapNamePretty
            else -> Bf1Catalog.formatLiveMapZhCn(state.rotation.firstOrNull(), state.mapMode).first
        }
        val modeZh = Bf1Catalog.findModeByServerMode(state.mapMode)?.zhCn
            ?: Bf1Catalog.formatLiveMapZhCn(state.rotation.firstOrNull(), state.mapMode).second
        val subtitle = listOf(liveMapCode, state.mapMode).filter { it.isNotBlank() }.joinToString(" · ")
        return LiveServerStatus(
            gameId = gameId,
            mapZhCn = mapZh,
            modeZhCn = modeZh,
            mapCodeSubtitle = subtitle,
            mapMode = state.mapMode,
            slots = state.slots,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    /** 加载「服务器配置」二级页的权威初始数据（RSP.getServerDetails）。 */
    suspend fun loadEditableConfig(server: ServerEntity): LoadedServerConfig {
        val resolved = resolveLatestServer(server)
        val detail: RspServerFullDetails = credentialManager.withActiveSession { sessionId ->
            withContext(Dispatchers.IO) {
                cardToolApi.getRspServerFullDetails(sessionId, resolved.serverId)
            }
        }
        return LoadedServerConfig(
            serverId = detail.serverId.ifBlank { resolved.serverId },
            gameId = resolved.gameId.orEmpty(),
            persistedGameId = detail.persistedGameId.ifBlank { resolved.guid.orEmpty() },
            name = detail.serverSettings.name,
            description = detail.serverSettings.description,
            password = detail.serverSettings.password,
            rotationId = detail.rotationId,
            rotationName = detail.rotationName,
            rotationDescription = detail.rotationDescription,
            rotationMod = detail.rotationMod,
            rotationType = detail.rotationType,
            rotation = detail.maps,
            customSettings = CustomGameSettings.fromJson(detail.serverSettings.customGameSettings)
        )
    }

    /**
     * 执行「更新服务器」（全量覆盖 + 行动服静默占位与切图保活 + 1.5s 回查校验 + 本地服名同步）。
     */
    suspend fun submitUpdate(
        server: ServerEntity,
        original: LoadedServerConfig,
        draft: ServerConfigDraft
    ): UpdateServerResult {
        if (isCardToolRunning.value) {
            return UpdateServerResult.Error("卡行动正在运行中，请先停止任务后再更新服务器。")
        }

        ServerConfigValidator.validateName(draft.name, original.name)?.let {
            return UpdateServerResult.Error(it)
        }
        ServerConfigValidator.validateDescription(draft.description)?.let {
            return UpdateServerResult.Error(it)
        }
        ServerConfigValidator.validateRotation(draft.rotation)?.let {
            return UpdateServerResult.Error(it)
        }

        return try {
            val resolved = resolveLatestServer(server)
            val gameId = resolved.gameId.orEmpty().ifBlank { original.gameId }

            // 复查实时状态，判断是否属于行动模式以及是否需要后台静默进假人占位
            val liveState: ServerState? = if (gameId.length == 14) {
                runCatching {
                    credentialManager.withActiveSession { sessionId ->
                        withContext(Dispatchers.IO) { cardToolApi.getServerDetails(sessionId, gameId) }
                    }
                }.getOrNull()
            } else null

            val isLiveOperations = liveState?.mapMode.equals("BreakthroughLarge", ignoreCase = true)

            val payload = ServerConfigValidator.buildUpdatePayload(
                serverId = original.serverId.ifBlank { resolved.serverId },
                rotationId = original.rotationId,
                rotationMod = original.rotationMod,
                rotationName = original.rotationName,
                rotationDescription = original.rotationDescription,
                rotationType = original.rotationType,
                name = draft.name,
                rawDescription = draft.description,
                password = draft.password,
                rotation = draft.rotation,
                customSettings = draft.customSettings
            )

            val needSilentBot = isLiveOperations && liveState != null && liveState.slots.occupied == 0
            val persistedGameId = original.persistedGameId.ifBlank { resolved.guid.orEmpty() }
            val gameIdLong = gameId.toLongOrNull()

            if (needSilentBot && gameIdLong != null) {
                executeWithSilentPlaceholderBot(resolved.serverId, gameId, gameIdLong, persistedGameId, payload)
            } else {
                sendUpdateAndVerify(resolved.serverId, payload)
                // 有人在线的行动服更新后立即切到第 1 张图，在有人状态下触发重载以保住行动模式
                if (isLiveOperations) {
                    chooseFirstLevel(persistedGameId)
                }
            }

            // 同步更新本地 Room 中的服务器名称
            if (draft.name != server.serverName) {
                withContext(Dispatchers.IO) {
                    serverRepository.updateMetadata(
                        id = resolved.id,
                        serverId = resolved.serverId,
                        serverName = draft.name,
                        gameId = gameId.ifBlank { resolved.gameId },
                        guid = original.persistedGameId.ifBlank { resolved.guid }
                    )
                }
            }

            UpdateServerResult.Success(updatedServerName = draft.name)
        } catch (e: Exception) {
            UpdateServerResult.Error(e.message ?: "更新失败，请稍后重试")
        }
    }

    /** 后台静默进假人占位 → 更新 → 1.5s 回查 → 假人在服时 chooseLevel(0) + 等 3s 生效 → 离服并关闭 Socket（全程运行在 IO 调度器）。 */
    private suspend fun executeWithSilentPlaceholderBot(
        serverId: String,
        gameId: String,
        gameIdLong: Long,
        persistedGameId: String,
        payload: Map<String, Any?>
    ) = withContext(Dispatchers.IO) {
        val authCode = credentialManager.acquireBlazeAuthCode()
        val (host, port) = cardToolApi.getBlazeServerAddress()
        val socket = BlazeSocket(host, port)
        try {
            socket.connect()
            val client = BlazeClient(socket = socket)
            val login = client.login(authCode)
            runCatching { client.reportClientState() }

            val joinResult = client.joinGame(
                gameId = gameIdLong,
                personaId = login.personaId,
                platformId = login.nucleusId,
                connectionGroupId = login.connectionGroupId,
                userExtendedData = login.userExtendedData,
                protocolVersionCache = "",
                joinConfirmTimeoutMs = 12_000L,
                joinPollIntervalMs = 500L
            )
            if (!joinResult.ok) {
                throw IllegalStateException("更新失败：暂时无法连接服务器 (${joinResult.reason ?: "unknown"})")
            }

            // 轮询确认槽位 occupied >= 1（最多约 6 秒）
            var occupied = false
            for (attempt in 1..6) {
                val st = runCatching {
                    credentialManager.withActiveSession { sid ->
                        cardToolApi.getServerDetails(sid, gameId)
                    }
                }.getOrNull()
                if (st != null && st.slots.occupied >= 1) {
                    occupied = true
                    break
                }
                delay(1_000L)
            }
            if (!occupied) {
                delay(1_000L)
            }

            sendUpdateAndVerify(serverId, payload)

            // 假人仍在服内时切到第 1 张图，并等待 3s 让服务端在有人状态下完成重载，防止离服后掉成空中突袭
            if (chooseFirstLevel(persistedGameId)) {
                delay(3_000L)
            }
        } finally {
            runCatching {
                credentialManager.withActiveSession { sid ->
                    cardToolApi.leaveGame(sid, gameId)
                }
            }
            runCatching { socket.close() }
        }
    }

    /** 加载「快速切图」二级页数据：权威轮换表 + 实时当前地图定位。 */
    suspend fun loadQuickMapSnapshot(server: ServerEntity): QuickMapSnapshot {
        val resolved = resolveLatestServer(server)
        val detail: RspServerFullDetails = credentialManager.withActiveSession { sessionId ->
            withContext(Dispatchers.IO) {
                cardToolApi.getRspServerFullDetails(sessionId, resolved.serverId)
            }
        }
        val persistedGameId = detail.persistedGameId.ifBlank { resolved.guid.orEmpty() }
        val gameId = resolved.gameId.orEmpty()

        // 顺带拉取实时状态以高亮当前正在运行的地图（失败时降级为不高亮，不阻断切图列表展示）
        val liveState: ServerState? = if (gameId.length == 14) {
            runCatching {
                credentialManager.withActiveSession { sessionId ->
                    withContext(Dispatchers.IO) {
                        cardToolApi.getServerDetails(sessionId, gameId)
                    }
                }
            }.getOrNull()
        } else null

        val liveMapCode = liveState?.currentMapCode.orEmpty()
        val liveMapMode = liveState?.mapMode.orEmpty()
        val currentIndex = findCurrentRotationIndex(detail.maps, liveMapCode, liveMapMode)

        return QuickMapSnapshot(
            serverId = detail.serverId.ifBlank { resolved.serverId },
            persistedGameId = persistedGameId,
            gameId = gameId,
            liveMapCode = liveMapCode,
            liveMapMode = liveMapMode,
            rotation = detail.maps,
            currentIndex = currentIndex
        )
    }

    /** 执行快速切图：调用 RSP.chooseLevel(persistedGameId, levelIndex)。 */
    suspend fun switchMapLevel(persistedGameId: String, levelIndex: Int) {
        if (persistedGameId.isBlank()) {
            throw IllegalStateException("缺少服务器 persistedGameId，无法执行切图")
        }
        credentialManager.withActiveSession { sessionId ->
            withContext(Dispatchers.IO) {
                cardToolApi.chooseLevel(sessionId, persistedGameId, levelIndex)
            }
        }
    }

    internal fun findCurrentRotationIndex(
        rotation: List<RotationItem>,
        liveMapCode: String,
        liveMapMode: String
    ): Int {
        if (rotation.isEmpty() || liveMapCode.isBlank()) return -1
        // 优先同时匹配地图码 + 模式（行动服在 RSP 轮换里显示为 AA0）
        if (liveMapMode.isNotBlank()) {
            val exactIdx = rotation.indexOfFirst { item ->
                item.mapCode.equals(liveMapCode, ignoreCase = true) &&
                    modeMatchesLive(item.gameMode, liveMapMode)
            }
            if (exactIdx >= 0) return exactIdx
        }
        // 退化为仅按地图码匹配首项
        return rotation.indexOfFirst { it.mapCode.equals(liveMapCode, ignoreCase = true) }
    }

    private fun modeMatchesLive(rotationModeCode: String, liveMapMode: String): Boolean {
        if (rotationModeCode.equals(liveMapMode, ignoreCase = true)) return true
        val modeDef = Bf1Catalog.ALL_MODES.firstOrNull {
            it.rspCode.equals(rotationModeCode, ignoreCase = true)
        }
        if (modeDef != null && modeDef.serverMode.equals(liveMapMode, ignoreCase = true)) return true
        if (liveMapMode.equals("BreakthroughLarge", ignoreCase = true) &&
            rotationModeCode.equals("AA0", ignoreCase = true)
        ) {
            return true
        }
        return false
    }

    /** 切到第 1 张图使更新立即生效（行动服保活关键步骤）。 */
    private suspend fun chooseFirstLevel(persistedGameId: String): Boolean = withContext(Dispatchers.IO) {
        if (persistedGameId.isBlank()) return@withContext false
        runCatching {
            credentialManager.withActiveSession { sid ->
                cardToolApi.chooseLevel(sid, persistedGameId, levelIndex = 0)
            }
        }.isSuccess
    }

    /** 发送 RSP.updateServer → 过滤 banner 500 噪音 → 延时 1.5s 回查确认。 */
    private suspend fun sendUpdateAndVerify(
        serverId: String,
        payload: Map<String, Any?>
    ) {
        val updateErr: Throwable? = runCatching {
            credentialManager.withActiveSession { sessionId ->
                withContext(Dispatchers.IO) {
                    cardToolApi.updateServer(sessionId, payload)
                }
            }
        }.exceptionOrNull()

        if (updateErr != null && !isBannerNoise(updateErr)) {
            throw updateErr
        }

        delay(1_500L)

        val readBack = credentialManager.withActiveSession { sessionId ->
            withContext(Dispatchers.IO) {
                cardToolApi.getRspServerFullDetails(sessionId, serverId)
            }
        }
        val expectedSettings = payload["serverSettings"] as? Map<*, *>
        val expectedName = expectedSettings?.get("name") as? String
        if (expectedName != null && readBack.serverSettings.name != expectedName) {
            throw IllegalStateException("服务器未生效，请稍后刷新检查")
        }
    }

    private suspend fun resolveLatestServer(server: ServerEntity): ServerEntity {
        if (server.gameId?.length == 14) return server
        return when (val res = serverRefreshService.calibrateForCardTool(server)) {
            is ServerRefreshResult.Success -> res.server
            is ServerRefreshResult.Failed -> server
        }
    }

    private fun isBannerNoise(e: Throwable): Boolean {
        val text = when (e) {
            is GatewayError -> "${e.rawMessage} ${e.message.orEmpty()}"
            else -> e.message.orEmpty()
        }
        return ServerConfigValidator.isBannerNoiseMessage(text)
    }
}
