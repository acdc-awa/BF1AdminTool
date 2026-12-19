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
    data class Success(val updatedServerName: String, val debugLog: String? = null) : UpdateServerResult()
    data class Error(val message: String, val debugLog: String? = null) : UpdateServerResult()
}

/**
 * 服务器配置更新与实时状态查询服务。
 *
 * - 所有网关 sessionId 与 Blaze authCode 一律经 [CredentialManager] 生产；
 * - 若提交前检测到行动模式无人（BreakthroughLarge 且在线人数 == 0），后台静默执行：
 *   Blaze 直连进服占位 → 轮询确认占槽 → RSP.updateServer → 过滤 banner 500 伪报错 →
 *   延时 1.5s 回查确认 → Game.leaveGame + 关闭 Socket（对 UI 完全透明）。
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
        val firstEntry = state.rotation.firstOrNull()
        val (mapZh, modeZh) = Bf1Catalog.formatLiveMapZhCn(firstEntry, state.mapMode)
        val rawMapCode = firstEntry?.mapImage?.substringAfterLast('/')
            ?.split('_')?.take(2)?.joinToString("_").orEmpty()
        val subtitle = listOf(rawMapCode, state.mapMode).filter { it.isNotBlank() }.joinToString(" · ")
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
     * 执行「更新服务器」（全量覆盖 + 静默行动服保活 + 1.5s 回查校验 + 本地服名同步）。
     * 不调用 RSP.chooseLevel。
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

        val startMs = System.currentTimeMillis()
        val trace = StringBuffer()
        fun log(msg: String) {
            val elapsed = System.currentTimeMillis() - startMs
            trace.append("[+${elapsed}ms] ").append(msg).append('\n')
        }

        return try {
            val resolved = resolveLatestServer(server)
            val gameId = resolved.gameId.orEmpty().ifBlank { original.gameId }
            log("serverId=${resolved.serverId} gameId=$gameId persistedGameId=${original.persistedGameId}")
            log("draft name='${draft.name}' origName='${original.name}' descLen=${draft.description.length} rotSize=${draft.rotation.size}")
            val rotPreview = draft.rotation.take(12).joinToString(", ") { "${it.mapCode}:${it.gameMode}" }
            log("draftRotation[$rotPreview${if (draft.rotation.size > 12) ", ..." else ""}]")

            // 复查实时状态，判断是否需要后台静默进假人占位 / 行动服模式改写实验
            var liveErr: Throwable? = null
            val liveState: ServerState? = if (gameId.length == 14) {
                runCatching {
                    credentialManager.withActiveSession { sessionId ->
                        withContext(Dispatchers.IO) { cardToolApi.getServerDetails(sessionId, gameId) }
                    }
                }.onFailure { liveErr = it }.getOrNull()
            } else null

            if (liveState != null) {
                log(
                    "liveState mapMode=${liveState.mapMode} soldier=${liveState.slots.soldierCurrent}/${liveState.slots.soldierMax} " +
                        "spec=${liveState.slots.spectatorCurrent}/${liveState.slots.spectatorMax} " +
                        "queue=${liveState.slots.queueCurrent}/${liveState.slots.queueMax} occupied=${liveState.slots.occupied}"
                )
            } else {
                log("liveState=null err=${liveErr?.let(::formatThrowable) ?: "gameId invalid"}")
            }

            // 恢复原样回传（已实测 BreakthroughLarge 触发 ERR_TDF_STRING_TOO_LONG，BTL0 触发 ERR_AUTHENTICATION_REQUIRED）
            val isLiveOperations = liveState?.mapMode.equals("BreakthroughLarge", ignoreCase = true)
            val payloadRotation = draft.rotation
            val payloadRotPreview = payloadRotation.take(12).joinToString(", ") { "${it.mapCode}:${it.gameMode}" }
            log("opsMode: isLiveOperations=$isLiveOperations (passthrough AA0)")
            log("payloadRotation[$payloadRotPreview${if (payloadRotation.size > 12) ", ..." else ""}]")
            log("rotMeta id='${original.rotationId}' mod='${original.rotationMod}' name='${original.rotationName}' type='${original.rotationType}' descLen=${original.rotationDescription.length}")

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
                rotation = payloadRotation,
                customSettings = draft.customSettings
            )

            val needSilentBot = isLiveOperations && liveState != null && liveState.slots.occupied == 0
            log("needSilentBot=$needSilentBot")

            val persistedGameId = original.persistedGameId.ifBlank { resolved.guid.orEmpty() }
            val gameIdLong = gameId.toLongOrNull()
            if (needSilentBot && gameIdLong != null) {
                executeWithSilentPlaceholderBot(resolved.serverId, gameId, gameIdLong, persistedGameId, payload, ::log)
            } else {
                sendUpdateAndVerify(resolved.serverId, gameId, payload, ::log)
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

            // 临时诊断：假人离服后再查一次实时 mapMode，验证是否掉行动
            if (gameId.length == 14) {
                delay(1_000L)
                runCatching {
                    credentialManager.withActiveSession { sessionId ->
                        withContext(Dispatchers.IO) { cardToolApi.getServerDetails(sessionId, gameId) }
                    }
                }.onSuccess { post ->
                    log("postLiveState(afterLeave+1s) mapMode=${post.mapMode} occupied=${post.slots.occupied} firstMode=${post.rotation.firstOrNull()?.modePrettyName}")
                }.onFailure { err ->
                    log("postLiveState(afterLeave+1s) err=${formatThrowable(err)}")
                }
            }

            UpdateServerResult.Success(updatedServerName = draft.name, debugLog = trace.toString())
        } catch (e: Exception) {
            log("FATAL ${formatThrowable(e)}")
            log("STACK:\n${e.stackTraceToString().take(3000)}")
            UpdateServerResult.Error(
                message = e.message ?: "更新失败，请稍后重试",
                debugLog = trace.toString()
            )
        }
    }

    /** 后台静默进假人占位 → 更新 → 1.5s 回查 → 假人在服时 chooseLevel(0) 切图生效 → 离服并关闭 Socket（全程运行在 IO 调度器）。 */
    private suspend fun executeWithSilentPlaceholderBot(
        serverId: String,
        gameId: String,
        gameIdLong: Long,
        persistedGameId: String,
        payload: Map<String, Any?>,
        log: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        log("bot: acquiring blaze authCode...")
        val authCode = credentialManager.acquireBlazeAuthCode()
        log("bot: authCode acquired (len=${authCode.length})")
        val (host, port) = cardToolApi.getBlazeServerAddress()
        log("bot: blaze host=$host port=$port")
        val socket = BlazeSocket(host, port)
        try {
            socket.connect()
            log("bot: socket connected")
            val client = BlazeClient(
                socket = socket,
                onDebug = { log("blaze: $it") },
                onDebugError = { log("blaze[ERR]: $it") }
            )
            val login = client.login(authCode)
            log("bot: login ok personaId=${login.personaId} nucleusId=${login.nucleusId} cgid=${login.connectionGroupId} ued=${login.userExtendedData}")
            runCatching { client.reportClientState() }
                .onSuccess { log("bot: reportClientState ok") }
                .onFailure { log("bot: reportClientState err=${formatThrowable(it)}") }

            log("bot: joinGame($gameIdLong)...")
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
            log(
                "bot: joinResult ok=${joinResult.ok} reason=${joinResult.reason} proto=${joinResult.protocolVersion} " +
                    "prosSeen=${joinResult.prosSeen} socketDead=${joinResult.socketDead} kicked=${joinResult.kicked} fatal=${joinResult.fatal} roles=${joinResult.roles}"
            )
            if (!joinResult.ok) {
                throw IllegalStateException("更新失败：暂时无法连接服务器 (${joinResult.reason ?: "unknown"})")
            }

            // 轮询确认槽位 occupied >= 1（最多约 6 秒）
            var occupied = false
            for (attempt in 1..6) {
                var pollErr: Throwable? = null
                val st = runCatching {
                    credentialManager.withActiveSession { sid ->
                        cardToolApi.getServerDetails(sid, gameId)
                    }
                }.onFailure { pollErr = it }.getOrNull()
                log(
                    "bot: poll#$attempt occupied=${st?.slots?.occupied} soldier=${st?.slots?.soldierCurrent} " +
                        "spec=${st?.slots?.spectatorCurrent} mapMode=${st?.mapMode}" +
                        (pollErr?.let { " err=${formatThrowable(it)}" } ?: "")
                )
                if (st != null && st.slots.occupied >= 1) {
                    occupied = true
                    break
                }
                delay(1_000L)
            }
            if (!occupied) {
                log("bot: slot not yet occupied, extra 1s wait")
                delay(1_000L)
            }

            log("bot: beforeUpdate socketClosed=${socket.isClosed}")
            sendUpdateAndVerify(serverId, gameId, payload, log)
            log("bot: afterUpdate socketClosed=${socket.isClosed}")

            // 实验：假人仍在服里时切到第 1 张图，让更新立即生效并验证是否保住行动模式
            if (persistedGameId.isNotBlank()) {
                log("bot: chooseLevel(persistedGameId=$persistedGameId, levelIndex=0)...")
                runCatching {
                    credentialManager.withActiveSession { sid ->
                        cardToolApi.chooseLevel(sid, persistedGameId, levelIndex = 0)
                    }
                }.onSuccess { log("bot: chooseLevel ok") }
                    .onFailure { log("bot: chooseLevel err=${formatThrowable(it)}") }

                delay(3_000L)
                runCatching {
                    credentialManager.withActiveSession { sid ->
                        cardToolApi.getServerDetails(sid, gameId)
                    }
                }.onSuccess { st ->
                    log("bot: liveAfterChooseLevel(+3s) mapMode=${st.mapMode} occupied=${st.slots.occupied} firstMode=${st.rotation.firstOrNull()?.modePrettyName} socketClosed=${socket.isClosed}")
                }.onFailure { err ->
                    log("bot: liveAfterChooseLevel(+3s) err=${formatThrowable(err)}")
                }
            } else {
                log("bot: skip chooseLevel (persistedGameId blank)")
            }
        } finally {
            runCatching {
                credentialManager.withActiveSession { sid ->
                    cardToolApi.leaveGame(sid, gameId)
                }
            }.onSuccess { log("bot: leaveGame ok") }
                .onFailure { log("bot: leaveGame err=${formatThrowable(it)}") }
            runCatching { socket.close() }
                .onSuccess { log("bot: socket closed") }
                .onFailure { log("bot: socket close err=${formatThrowable(it)}") }
        }
    }

    /** 发送 RSP.updateServer → 过滤 banner 500 噪音 → 延时 1.5s 回查确认。 */
    private suspend fun sendUpdateAndVerify(
        serverId: String,
        gameId: String,
        payload: Map<String, Any?>,
        log: (String) -> Unit
    ) {
        log("rpc: RSP.updateServer(serverId=$serverId)...")
        val updateErr: Throwable? = runCatching {
            credentialManager.withActiveSession { sessionId ->
                withContext(Dispatchers.IO) {
                    cardToolApi.updateServer(sessionId, payload)
                }
            }
        }.exceptionOrNull()

        if (updateErr != null) {
            val ignored = isBannerNoise(updateErr)
            log("rpc: updateServer err (ignoredBannerNoise=$ignored): ${formatThrowable(updateErr)}")
            if (!ignored) {
                throw updateErr
            }
        } else {
            log("rpc: updateServer ok (no error)")
        }

        delay(1_500L)

        log("rpc: readBack RSP.getServerDetails(serverId=$serverId)...")
        val readBack = credentialManager.withActiveSession { sessionId ->
            withContext(Dispatchers.IO) {
                cardToolApi.getRspServerFullDetails(sessionId, serverId)
            }
        }
        val expectedSettings = payload["serverSettings"] as? Map<*, *>
        val expectedName = expectedSettings?.get("name") as? String
        val rbRotPreview = readBack.maps.take(8).joinToString(", ") { "${it.mapCode}:${it.gameMode}" }
        log(
            "rpc: readBack name='${readBack.serverSettings.name}' expected='$expectedName' " +
                "rotSize=${readBack.maps.size} descLen=${readBack.serverSettings.description.length} " +
                "maps=[$rbRotPreview${if (readBack.maps.size > 8) ", ..." else ""}]"
        )
        if (gameId.length == 14) {
            runCatching {
                credentialManager.withActiveSession { sessionId ->
                    withContext(Dispatchers.IO) { cardToolApi.getServerDetails(sessionId, gameId) }
                }
            }.onSuccess { liveAfter ->
                log("rpc: liveAfterUpdate mapMode=${liveAfter.mapMode} occupied=${liveAfter.slots.occupied} firstMode=${liveAfter.rotation.firstOrNull()?.modePrettyName}")
            }.onFailure { err ->
                log("rpc: liveAfterUpdate err=${formatThrowable(err)}")
            }
        }
        if (expectedName != null && readBack.serverSettings.name != expectedName) {
            throw IllegalStateException("服务器未生效，请稍后刷新检查")
        }
    }

    private fun formatThrowable(e: Throwable): String = when (e) {
        is GatewayError -> "GatewayError(method=${e.method}, code=${e.code}, raw='${e.rawMessage}', msg='${e.message}')"
        else -> "${e.javaClass.name}: ${e.message}"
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
