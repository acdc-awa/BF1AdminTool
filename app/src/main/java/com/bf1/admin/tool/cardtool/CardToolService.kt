package com.bf1.admin.tool.cardtool

import com.bf1.admin.tool.blaze.AbnormalServerProtocolException
import com.bf1.admin.tool.blaze.BlazeClient
import com.bf1.admin.tool.blaze.BlazeConnectionClosedException
import com.bf1.admin.tool.blaze.BlazeLoginResult
import com.bf1.admin.tool.blaze.BlazeParsing
import com.bf1.admin.tool.blaze.BlazeSocket
import com.bf1.admin.tool.data.remote.CardToolApiService
import com.bf1.admin.tool.data.remote.GatewayError
import com.bf1.admin.tool.data.session.CredentialManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * 卡服流程编排：
 * 登录（网关 sessionId + Blaze authCode，均由 CredentialManager 生产）→ 连接 Blaze 登录 →
 * 管理员校验 → 预热（可选，先直连进暖服几次）→ 纯 Blaze 直连进服循环 → 锚定地图轮换；
 * 断线/会话失效自动重建。
 *
 * 进服对齐 bf1_direct_join_stay_forever.py：只用 Blaze 直连。每个 socket 会话由
 * [openBlazeSession] 统一建立（连接 → 登录 → setClientState/updateNetworkInfo 两件套），
 * 之后 getFullGameData → joinGame(gent=0) → 轮询 PROS 确认；不发 HTTP 进服请求
 * （无 Game.reserveSlot），避免观战占位特征被风控。
 *
 * [run] 会修改服务器轮换（写操作）；[anchorNow] 先直连进服占位、再对当前轮换锚定一次；
 * [runDiagnostic] 只登录并查询，不改服务器。通过 [onEvent] 把日志/阶段/结果推给 UI；
 * 协程取消即停止（UI 停止按钮）。
 */
class CardToolService(
    private val credentialManager: CredentialManager,
    private val api: CardToolApiService = CardToolApiService()
) {

    sealed class Event {
        data class Log(
            val message: String,
            val isError: Boolean = false,
            val isDebug: Boolean = false
        ) : Event()
        data class Phase(val phase: String) : Event()
        data class Finished(val success: Boolean, val message: String) : Event()
    }

    private fun log(
        config: CardToolConfig,
        onEvent: (Event) -> Unit,
        message: String,
        isError: Boolean = false,
        isDebug: Boolean = false
    ) {
        if (isDebug && !config.debugLogs) return
        onEvent(Event.Log(message = message, isError = isError, isDebug = isDebug))
    }

    /** 一次已建立的 Blaze 会话：连接 + 登录 + 两件套上报都已完成。 */
    private class BlazeSession(val socket: BlazeSocket, val client: BlazeClient, val login: BlazeLoginResult)

    /** 只读诊断：登录 + 管理员校验 + getFullGameData，不改任何服务器状态。 */
    suspend fun runDiagnostic(config: CardToolConfig, onEvent: (Event) -> Unit) {
        runScoped(config, onEvent, diagnosticOnly = true)
    }

    /** 完整卡服流程（写操作，会改动服务器轮换）。 */
    suspend fun run(config: CardToolConfig, onEvent: (Event) -> Unit) {
        runScoped(config, onEvent, diagnosticOnly = false)
    }

    /**
     * 手动锚定（写操作）：不跑卡服循环，直接对服务器**当前轮换**执行一次锚定，
     * 用于自动锚定失败后补救。
     *
     * 锚定必须在「服里有人」时执行（否则 chooseLevel 打进的轮换不会被服务器保留），
     * 所以这里先纯 Blaze 直连进服占位，确认进服成功后再锚定，锚定后短暂保持连接再断开。
     */
    suspend fun anchorNow(config: CardToolConfig, onEvent: (Event) -> Unit) {
        try {
            onEvent(Event.Phase("手动锚定"))
            val gameId = requireGameId(config)
            log(config, onEvent, "手动锚定：获取 Gateway Session", isDebug = true)
            val sessionId = credentialManager.getActiveSessionId()

            log(config, onEvent, "手动锚定：查询服务器（getFullServerDetails）", isDebug = true)
            val rsp = api.getFullServerDetails(sessionId, config.gameId)
            log(config, onEvent, "服务器: ${rsp.serverSettings.name} (serverId=${rsp.serverId})", isDebug = true)

            val adminIds = rsp.adminList.map { it.personaId }.toSet() + rsp.ownerPersonaId
            // 与自动卡服共用同一条会话建立路径：连接 → 登录 → 两件套上报（setClientState + updateNetworkInfo）
            val session = openBlazeSession(config, onEvent)
            val client = session.client
            val login = session.login
            try {
                if (login.personaId.toString() !in adminIds) {
                    log(config, onEvent, "手动锚定：警告，当前账号不是该服务器管理员", isError = true)
                }

                // 锚定前置条件：服里必须有人。直连进服占位（对齐 bf1_direct_join_stay_forever.py）。
                log(config, onEvent, "手动锚定：Blaze 直连进服占位（锚定需要有人在服内）", isDebug = true)
                val joinResult = client.joinGame(
                    gameId = gameId,
                    personaId = login.personaId,
                    platformId = login.nucleusId,
                    connectionGroupId = login.connectionGroupId,
                    userExtendedData = login.userExtendedData,
                    protocolVersionCache = "",
                    joinConfirmTimeoutMs = config.joinTimeoutMs,
                    joinPollIntervalMs = config.joinPollIntervalMs
                )
                if (!joinResult.ok) {
                    onEvent(Event.Finished(false, "手动锚定失败：进服失败 ${joinResult.reason}"))
                    return
                }
                log(config, onEvent, "手动锚定：已进服，等待状态稳定...")
                delay(2000)

                val current = api.getServerDetails(sessionId, config.gameId)
                log(config, onEvent, "当前图池: ${formatPoolBrief(current)}")
                log(
                    config,
                    onEvent,
                    "图池详情: mapMode=${current.mapMode} guid=${current.guid}",
                    isDebug = true
                )
                if (current.guid.isEmpty()) {
                    onEvent(Event.Finished(false, "手动锚定失败：服务器 guid 为空"))
                    return
                }
                if (current.rotation.isEmpty()) {
                    onEvent(Event.Finished(false, "手动锚定失败：当前轮换为空"))
                    return
                }

                val pinned = buildPinnedRotation(current.rotation, config.mode)
                log(config, onEvent, "锚定轮换: ${pinned.size} 图，gameMode=${pinned.firstOrNull()?.get("gameMode")}", isDebug = true)
                val anchorPayload = buildServerUpdatePayload(
                    serverId = rsp.serverId,
                    name = rsp.serverSettings.name,
                    description = rsp.serverSettings.description,
                    message = "${System.currentTimeMillis()} CardTool",
                    password = rsp.serverSettings.password,
                    customGameSettings = rsp.serverSettings.customGameSettings,
                    playerLimit = config.player,
                    mapsOverride = pinned
                )
                val error = performAnchor(config, sessionId, current.guid, anchorPayload, "手动锚定", onEvent)
                if (error == null) {
                    holdUntilRemoved(config, client, session.socket, gameId, login.personaId, "手动锚定", onEvent)
                    onEvent(Event.Finished(true, "手动锚定完成，请尽快进入服务器"))
                } else {
                    onEvent(Event.Finished(false, "手动锚定失败: $error"))
                }
            } finally {
                session.socket.close()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onEvent(Event.Finished(false, e.message ?: "手动锚定失败"))
        }
    }

    private suspend fun runScoped(config: CardToolConfig, onEvent: (Event) -> Unit, diagnosticOnly: Boolean) {
        try {
            log(config, onEvent, "正在初始化", isDebug = true)
            // 网关 sessionId 与管理页共用同一份缓存（同一网关、同一换法），
            // Blaze authCode 一次性、每次登录现取。
            val sessionId = credentialManager.getActiveSessionId()
            val session = openBlazeSession(config, onEvent)
            try {
                if (diagnosticOnly) {
                    runDiagnosticBody(config, session.login, session.client, sessionId, onEvent)
                } else {
                    runCardBody(config, session.login, session.client, session.socket, sessionId, onEvent)
                }
            } finally {
                session.socket.close()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onEvent(Event.Finished(false, e.message ?: "未知错误"))
        }
    }

    // ═══════════════════════════════════════════════════
    // 只读诊断
    // ═══════════════════════════════════════════════════

    private suspend fun runDiagnosticBody(
        config: CardToolConfig,
        login: BlazeLoginResult,
        client: BlazeClient,
        sessionId: String,
        onEvent: (Event) -> Unit
    ) {
        val gameId = requireGameId(config)
        val rsp = api.getFullServerDetails(sessionId, config.gameId)
        log(config, onEvent, "服务器: ${rsp.serverSettings.name} (serverId=${rsp.serverId})")

        val adminIds = rsp.adminList.map { it.personaId }.toSet() + rsp.ownerPersonaId
        val isAdmin = login.personaId.toString() in adminIds
        log(config, onEvent, if (isAdmin) "管理员身份已确认" else "警告：当前账号不是该服务器管理员", isError = !isAdmin)

        log(config, onEvent, "查询服务器...")
        val data = client.getFullGameData(gameId)
        if (data.errorName != null) {
            log(config, onEvent, "getFullGameData 失败: ${data.errorName} (errc=${data.errc})", isError = true)
        }
        log(
            config,
            onEvent,
            "getFullGameData: protocolVersion=${data.protocolVersion} " +
                "players=${data.players.size} roles=${data.roles.joinToString(",")}"
        )
        val name = data.gameInfo?.get("GNAM 1")?.toString().orEmpty()
        if (name.isNotEmpty()) log(config, onEvent, "服务器名(GAME): $name")
        if (BlazeParsing.isAbnormalProtocolVersion(data.protocolVersion)) {
            val msg = "服务端版本不匹配，无法进行"
            log(config, onEvent, msg, isError = true)
            onEvent(Event.Finished(false, msg))
            return
        }
        onEvent(Event.Finished(true, "诊断完成：登录/Blaze/服务器查询链路正常"))
    }

    // ═══════════════════════════════════════════════════
    // 完整卡服流程
    // ═══════════════════════════════════════════════════

    private suspend fun runCardBody(
        config: CardToolConfig,
        initialLogin: BlazeLoginResult,
        initialClient: BlazeClient,
        initialSocket: BlazeSocket,
        initialSessionId: String,
        onEvent: (Event) -> Unit
    ) {
        val gameId = requireGameId(config)
        val modeName = config.modeName ?: throw IllegalArgumentException("模式未选定")
        var login = initialLogin
        var client = initialClient
        var socket = initialSocket
        var sessionId = initialSessionId
        var protocolVersionCache = ""
        var rolesCache: List<String> = emptyList()
        var socketDead = false
        // updateServer 的 bannerSettings 已废弃：服务端仍会走 updateServerBanner 并因鉴权返回
        // ERR_AUTHORIZATION_REQUIRED，该报错无影响、不再提示。其他失败（如 session 失效）提示一次。
        var lastUpdateServerWarn: String? = null

        /** 发 updateServer：banner 废弃字段的报错忽略，其他失败只记一次日志（对齐原版 `.catch(()=>{})`）。 */
        suspend fun updateQuiet(payload: Map<String, Any?>, tag: String) {
            runCatching { api.updateServer(sessionId, payload) }.onFailure { e ->
                if (isBannerNoise(e)) return@onFailure
                val detail = describe(e)
                if (detail != lastUpdateServerWarn) {
                    lastUpdateServerWarn = detail
                    log(config, onEvent, "[$tag] RSP.updateServer 失败: $detail", isError = true)
                }
            }
        }

        // 保证无论正常完成、异常中止还是协程取消，当前活跃的 BlazeSocket（含重连后的新连接）都会被关闭
        try {
            // 1. 服务器详情 + 管理员校验
            val rsp = api.getFullServerDetails(sessionId, config.gameId)
            val adminIds = rsp.adminList.map { it.personaId }.toSet() + rsp.ownerPersonaId
            if (login.personaId.toString() !in adminIds) {
                throw IllegalStateException("该用户不是服务器管理员")
            }
            log(config, onEvent, "管理员身份已确认: ${rsp.serverSettings.name}", isDebug = true)
            val minMapText = if (config.minMap > 0) "≥${config.minMap}图" else "不限图数"
            log(config, onEvent, "开始卡服: ${config.modePrettyName} [${config.player}人, $minMapText]")

            // 1.5 预检服务端协议版本与在线人数（在预热和初始 RSP.updateServer 之前拦截，避免改坏异常服或打断正常对局）
            val precheck = runCatching { client.getFullGameData(gameId) }.getOrNull()
            if (precheck != null) {
                if (precheck.protocolVersion.isNotEmpty()) {
                    log(config, onEvent, "目标服 Blaze 协议版本: ${precheck.protocolVersion}", isDebug = true)
                    if (BlazeParsing.isAbnormalProtocolVersion(precheck.protocolVersion)) {
                        throw AbnormalServerProtocolException(precheck.protocolVersion)
                    }
                    protocolVersionCache = precheck.protocolVersion
                }
                if (precheck.roles.isNotEmpty()) rolesCache = precheck.roles
                if (precheck.players.isNotEmpty()) {
                    val msg = "目标服当前已有 ${precheck.players.size} 名玩家，仅允许空服开卡"
                    log(config, onEvent, msg, isError = true)
                    onEvent(Event.Finished(false, msg))
                    return
                }
            }

            // 1.8 确认可以卡服后，先统一重置为亚眠（征服）图池并确认生效，保证后续卡服初始状态一致
            if (!ensureAmiensRotation(config, rsp, sessionId, ::updateQuiet, onEvent)) {
                return
            }

            val payloadBase = buildServerUpdatePayload(
                serverId = rsp.serverId,
                name = rsp.serverSettings.name,
                description = rsp.serverSettings.description,
                message = "${System.currentTimeMillis()} CardTool",
                password = rsp.serverSettings.password,
                customGameSettings = rsp.serverSettings.customGameSettings,
                playerLimit = config.player
            )

            // 2. 预热阶段（可选，仅支持单个预设服）；若预热导致连接断开，同步给主循环立即重连
            val didPrime = config.primeGid.isNotBlank()
            if (didPrime) {
                if (runPrimePhase(config, login, client, socket, sessionId, onEvent)) {
                    socketDead = true
                }
            }
            // 无预热时，首轮可直接复用预检到的 getFullGameData，省去一次重复查询
            var initialGameData = if (!didPrime && precheck?.errorName == null) precheck else null

            // 3. 原版：进循环前先打一次基础轮换（失败忽略）
            log(config, onEvent, "发送初始 RSP.updateServer（原版在循环前调用一次）", isDebug = true)
            updateQuiet(payloadBase, "初始")

            // 4. 主循环（Blaze 直连进服 → updateServer → sleep 2s → getServerDetails → 锚定/重试）
            onEvent(Event.Phase("开始卡服"))
            var loopCount = 0
            var consecutiveJoinFailures = 0
            var consecutiveKicks = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                loopCount++
                onEvent(Event.Phase("卡服中 #$loopCount"))
                try {
                    if (socketDead || socket.isClosed) {
                        log(config, onEvent, "[#$loopCount] 连接断开，正在重连...")
                        val re = reconnect(config, onEvent)
                        socket.close()
                        socket = re.socket
                        client = re.client
                        login = re.login
                        socketDead = false
                        initialGameData = null
                        log(config, onEvent, "[#$loopCount] 重连成功")
                        log(config, onEvent, "[#$loopCount] 重连账号: ${re.login.displayName} (personaId=${re.login.personaId})", isDebug = true)
                    }

                    // 纯 Blaze 直连进服（对齐 bf1_direct_join_stay_forever.py）：
                    // 不发任何 HTTP 进服请求、不 reserveSlot；joinGame 内部完成
                    // getFullGameData（首轮可复用预检）→ joinGame(gent=0) → 轮询 PROS 确认
                    log(config, onEvent, "[#$loopCount] Blaze 直连进服（无 HTTP reserveSlot）", isDebug = true)
                    val prefetched = initialGameData.also { initialGameData = null }
                    val joinResult = client.joinGame(
                        gameId = gameId,
                        personaId = login.personaId,
                        platformId = login.nucleusId,
                        connectionGroupId = login.connectionGroupId,
                        userExtendedData = login.userExtendedData,
                        protocolVersionCache = protocolVersionCache,
                        rolesCache = rolesCache,
                        joinConfirmTimeoutMs = config.joinTimeoutMs,
                        joinPollIntervalMs = config.joinPollIntervalMs,
                        prefetchedGameData = prefetched
                    )
                    joinResult.protocolVersion?.let { protocolVersionCache = it }
                    if (joinResult.roles.isNotEmpty()) rolesCache = joinResult.roles
                    if (!joinResult.ok) {
                        log(config, onEvent, "[#$loopCount] 进服失败: ${joinResult.reason}", isError = true)
                        if (joinResult.fatal) {
                            onEvent(Event.Finished(false, "进服被拒绝，无法继续：${joinResult.reason}"))
                            return
                        }
                        consecutiveJoinFailures++
                        if (joinResult.kicked) {
                            consecutiveKicks++
                            if (consecutiveKicks >= MAX_CONSECUTIVE_KICKS) {
                                onEvent(
                                    Event.Finished(
                                        false,
                                        "连续被服务端踢出 $MAX_CONSECUTIVE_KICKS 次，已自动停止：${joinResult.reason}"
                                    )
                                )
                                return
                            }
                        }
                        if (consecutiveJoinFailures >= MAX_CONSECUTIVE_JOIN_FAILURES) {
                            onEvent(
                                Event.Finished(
                                    false,
                                    "连续进服失败 $MAX_CONSECUTIVE_JOIN_FAILURES 次，已自动停止：${joinResult.reason}"
                                )
                            )
                            return
                        }
                        if (joinResult.socketDead) {
                            socketDead = true
                            continue
                        }
                        runCatching { api.leaveGame(sessionId, config.gameId) }
                        delay(1000)
                        continue
                    }
                    consecutiveJoinFailures = 0
                    consecutiveKicks = 0
                    log(config, onEvent, "[#$loopCount] 进服成功", isDebug = true)

                    updateQuiet(payloadBase, "循环#$loopCount")
                    delay(2000)

                    val current = api.getServerDetails(sessionId, config.gameId)
                    val poolBrief = formatPoolBrief(current, targetMinMap = config.minMap.takeIf { it > 0 })
                    val mapsDesc = if (config.minMap > 0) "${current.rotation.size}/${config.minMap}" else "${current.rotation.size}(不限)"
                    log(
                        config,
                        onEvent,
                        "[#$loopCount] 图池详情: mapMode=${current.mapMode} (需要 $modeName) " +
                            "maps=$mapsDesc guid=${current.guid}",
                        isDebug = true
                    )

                    if (current.mapMode == modeName && config.isMapCountSatisfied(current.rotation.size)) {
                        log(config, onEvent, "[#$loopCount] $poolBrief ✓ 正在锚定")
                        val pinned = buildPinnedRotation(current.rotation, config.mode)
                        log(config, onEvent, "[#$loopCount] 锚定轮换: ${pinned.size} 图，gameMode=${pinned.firstOrNull()?.get("gameMode")}", isDebug = true)
                        val anchorPayload = buildServerUpdatePayload(
                            serverId = rsp.serverId,
                            name = rsp.serverSettings.name,
                            description = rsp.serverSettings.description,
                            message = "${System.currentTimeMillis()} CardTool",
                            password = rsp.serverSettings.password,
                            customGameSettings = rsp.serverSettings.customGameSettings,
                            playerLimit = config.player,
                            mapsOverride = pinned
                        )
                        var error = performAnchor(config, sessionId, current.guid, anchorPayload, "#$loopCount 自动锚定", onEvent)
                        if (error != null && !socket.isClosed && client.pollPlayerRemovedReason(gameId, login.personaId) == null) {
                            log(config, onEvent, "[#$loopCount] 锚定失败（$error），1.5 秒后在服内自动重试一次", isError = true)
                            delay(ANCHOR_RETRY_DELAY_MS)
                            if (!socket.isClosed && client.pollPlayerRemovedReason(gameId, login.personaId) == null) {
                                error = performAnchor(config, sessionId, current.guid, anchorPayload, "#$loopCount 自动锚定重试", onEvent)
                            }
                        }
                        if (error != null) {
                            val msg = "锚定失败，可点「手动锚定」重试：$error"
                            log(config, onEvent, "[#$loopCount] $msg", isError = true)
                            onEvent(Event.Finished(false, msg))
                            return
                        }
                        // 锚定成功后保持占位直到服务端移出（通常约 30 秒），给管理员留足进服窗口
                        holdUntilRemoved(config, client, socket, gameId, login.personaId, "#$loopCount", onEvent)
                        onEvent(Event.Finished(true, "卡服完成，请尽快进入服务器"))
                        return
                    }

                    // 条件不满足 → 离开重试（对齐原版顺序）
                    log(config, onEvent, "[#$loopCount] $poolBrief")
                    runCatching { api.leaveGame(sessionId, config.gameId) }
                    delay(1000)
                    updateQuiet(payloadBase, "重试#$loopCount")
                    updateQuiet(payloadBase, "重试#$loopCount")
                    delay(3000)
                    if (current.slots.occupied > 1) {
                        log(config, onEvent, "[#$loopCount] 服务器有其他玩家进入，等待中")
                        delay(10_000)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: AbnormalServerProtocolException) {
                    throw e
                } catch (e: Exception) {
                    log(config, onEvent, "[#$loopCount] 循环出错: ${describe(e)}", isError = true)
                    if (e is BlazeConnectionClosedException) {
                        socketDead = true
                    } else if (e is GatewayError && (e.code == -32501 || e.code == -32504)) {
                        // 缓存的 session 已被网关废弃：强制失效后重换（走 CredentialManager 统一路径）
                        log(config, onEvent, "[#$loopCount] Gateway Session 失效，强制重换...")
                        credentialManager.invalidateActiveSession()
                        sessionId = credentialManager.getActiveSessionId()
                    }
                    delay(3000)
                }
            }
        } finally {
            socket.close()
        }
    }

    /** 锚定成功后持续占位，直到服务端移出（约 30 秒）、连接断开、达到 60 秒上限或用户手动停止。 */
    private suspend fun holdUntilRemoved(
        config: CardToolConfig,
        client: BlazeClient,
        socket: BlazeSocket,
        gameId: Long,
        personaId: Long,
        tag: String,
        onEvent: (Event) -> Unit
    ) {
        onEvent(Event.Phase("占位等待"))
        log(config, onEvent, "[$tag] 锚定完成，占位中，请尽快进服")
        val reas = client.waitUntilPlayerRemoved(gameId, personaId, maxWaitMs = 60_000)
        when {
            reas != null -> log(config, onEvent, "[$tag] 占位结束：已被移出 (${BlazeParsing.describeRemovedReason(reas)})")
            socket.isClosed -> log(config, onEvent, "[$tag] 占位结束：连接已断开")
            else -> log(config, onEvent, "[$tag] 占位超时 (60s)，主动断开")
        }
    }

    /**
     * 预热阶段：先进出暖服若干次（仅支持单个预设服）。
     * @return 若预热期间 Blaze 连接已断开返回 true，供主循环立即重建连接。
     */
    private suspend fun runPrimePhase(
        config: CardToolConfig,
        login: BlazeLoginResult,
        client: BlazeClient,
        socket: BlazeSocket,
        sessionId: String,
        onEvent: (Event) -> Unit
    ): Boolean {
        val primeGid = config.primeGid.trim()
        if (primeGid.isEmpty() || primeGid == config.gameId) return false
        val g = primeGid.toLongOrNull() ?: return false
        var dead = false
        onEvent(Event.Phase("预热中 (0/${config.primeRounds})"))
        log(config, onEvent, "预热暖服 $primeGid (${config.primeRounds}次)")
        log(
            config,
            onEvent,
            "预热参数：暖服 $primeGid 共 ${config.primeRounds} 次，每次停留 ${config.primeStaySeconds} 秒",
            isDebug = true
        )
        for (round in 1..config.primeRounds) {
            currentCoroutineContext().ensureActive()
            if (dead || socket.isClosed) {
                dead = true
                break
            }
            onEvent(Event.Phase("预热中 ($round/${config.primeRounds})"))
            log(config, onEvent, "预热 ($round/${config.primeRounds}) 直连进暖服 $primeGid", isDebug = true)
            val r = try {
                client.joinGame(
                    gameId = g,
                    personaId = login.personaId,
                    platformId = login.nucleusId,
                    connectionGroupId = login.connectionGroupId,
                    userExtendedData = login.userExtendedData,
                    protocolVersionCache = "",
                    postJoinState = false,
                    joinConfirmTimeoutMs = 12_000,
                    joinPollIntervalMs = 500
                )
            } catch (e: BlazeConnectionClosedException) {
                log(config, onEvent, "预热期间 Blaze 连接断开，跳过剩余预热", isError = true)
                dead = true
                break
            }
            if (!r.ok) {
                log(config, onEvent, "预热进服失败($primeGid): ${r.reason}", isError = true)
                if (r.socketDead) {
                    dead = true
                    break
                }
                continue
            }
            log(config, onEvent, "预热已在暖服 $primeGid，停留 ${config.primeStaySeconds} 秒", isDebug = true)
            delayWithPing(config.primeStaySeconds * 1000L, client, socket)
            runCatching { api.leaveGame(sessionId, primeGid) }
            log(config, onEvent, "预热已离开暖服 $primeGid", isDebug = true)
            delay(1500)
        }
        log(config, onEvent, "预热完成")
        return dead || socket.isClosed
    }

    // ═══════════════════════════════════════════════════
    // 工具
    // ═══════════════════════════════════════════════════

    /**
     * 建立一次 Blaze 会话：取一次性 authCode → 连接 → 登录 → 发「两件套」
     * （Util.setClientState(MODE=1) + UserSessions.updateNetworkInfo，对应 Python connect_session）。
     *
     * 自动卡服、断线重连、手动锚定都必须走这里，保证三条路径的进服前置条件完全一致。
     */
    private suspend fun openBlazeSession(config: CardToolConfig, onEvent: (Event) -> Unit): BlazeSession {
        log(config, onEvent, "获取 Blaze AuthCode...", isDebug = true)
        // authCode 一次性：每次建立/重建会话都必须现取新码（轮换落库由 CredentialManager 负责）
        val authCode = credentialManager.acquireBlazeAuthCode()
        val (host, port) = api.getBlazeServerAddress()
        log(config, onEvent, "Blaze 服务器: $host:$port", isDebug = true)
        log(config, onEvent, "连接 Blaze 并登录...", isDebug = true)
        val socket = BlazeSocket(host, port)
        try {
            socket.connect()
            log(config, onEvent, "Blaze TCP/TLS 已连接", isDebug = true)
            val client = BlazeClient(socket, onDebugError = { msg -> log(config, onEvent, "[blaze] $msg", isDebug = true) })
            val login = client.login(authCode)
            log(config, onEvent, "已登录 User: ${login.displayName} (personaId=${login.personaId})", isDebug = true)
            // 每个 socket 会话只发一次两件套（对齐 Python connect_session，join 之前）
            runCatching { client.reportClientState() }
                .onFailure { log(config, onEvent, "上报客户端状态失败: ${it.message}", isError = true) }
            return BlazeSession(socket, client, login)
        } catch (e: Exception) {
            socket.close()
            throw e
        }
    }

    private suspend fun reconnect(config: CardToolConfig, onEvent: (Event) -> Unit): BlazeSession =
        openBlazeSession(config, onEvent)

    private fun requireGameId(config: CardToolConfig): Long =
        config.gameId.toLongOrNull() ?: throw IllegalArgumentException("gameId 无效：${config.gameId}")

    /**
     * 执行一次锚定：chooseLevel → updateServer（吞错）→ 等 1 秒 → chooseLevel。
     * 成败只由两次 chooseLevel 决定；updateServer 里 banner 是废弃字段，服务端固定回
     * ERR_AUTHORIZATION_REQUIRED，属噪音不再提示，与原版 CardTool 的 `.catch(()=>{})` 一致。
     * @return 成功返回 null，失败返回错误描述
     */
    private suspend fun performAnchor(
        config: CardToolConfig,
        sessionId: String,
        persistedGameId: String,
        anchorPayload: Map<String, Any?>,
        tag: String,
        onEvent: (Event) -> Unit
    ): String? = try {
        log(config, onEvent, "[$tag] RSP.chooseLevel #1 persistedGameId=$persistedGameId levelIndex=0", isDebug = true)
        api.chooseLevel(sessionId, persistedGameId, 0)
        runCatching { api.updateServer(sessionId, anchorPayload) }
            .onFailure {
                if (!isBannerNoise(it)) {
                    log(config, onEvent, "[$tag] RSP.updateServer 失败: ${describe(it)}", isError = true)
                }
            }
        delay(1000)
        log(config, onEvent, "[$tag] RSP.chooseLevel #2 persistedGameId=$persistedGameId levelIndex=0", isDebug = true)
        api.chooseLevel(sessionId, persistedGameId, 0)
        null
    } catch (e: Exception) {
        describe(e)
    }

    /**
     * updateServer 的 bannerSettings 是废弃字段（内容随意），服务端仍会调用 updateServerBanner
     * 并因鉴权返回 ERR_AUTHORIZATION_REQUIRED（component 2049 / errc 0x40080000）。
     * 该报错无实际影响，直接当噪音过滤掉。
     */
    private fun isBannerNoise(e: Throwable): Boolean {
        val text = when (e) {
            is GatewayError -> "${e.rawMessage} ${e.message.orEmpty()}"
            else -> e.message.orEmpty()
        }
        return text.contains("updateServerBanner", ignoreCase = true) ||
            text.contains("ERR_AUTHORIZATION_REQUIRED", ignoreCase = true)
    }

    /**
     * 卡服前将服务器统一初始化为亚眠（征服）图池并确认生效。
     * 若当前已是纯亚眠征服则直接跳过；否则下发亚眠图池并轮询确认，未确认成功则中止卡服。
     */
    private suspend fun ensureAmiensRotation(
        config: CardToolConfig,
        rsp: RspInfo,
        sessionId: String,
        updateQuiet: suspend (Map<String, Any?>, String) -> Unit,
        onEvent: (Event) -> Unit
    ): Boolean {
        onEvent(Event.Phase("初始化亚眠图池"))
        val initial = runCatching { api.getServerDetails(sessionId, config.gameId) }.getOrNull()
        if (initial != null && isAmiensConquestRotation(initial)) {
            log(config, onEvent, "当前已是亚眠（征服）图池，跳过初始化", isDebug = true)
            return true
        }
        val amiensPayload = buildServerUpdatePayload(
            serverId = rsp.serverId,
            name = rsp.serverSettings.name,
            description = rsp.serverSettings.description,
            message = "${System.currentTimeMillis()} CardTool",
            password = rsp.serverSettings.password,
            customGameSettings = rsp.serverSettings.customGameSettings,
            playerLimit = config.player,
            mapsOverride = AMIENS_CONQUEST_ROTATION
        )
        log(config, onEvent, "正在将服务器初始化为亚眠（征服）图池...", isDebug = true)
        updateQuiet(amiensPayload, "初始化亚眠")

        var lastState: ServerState? = null
        for (attempt in 1..AMIENS_CONFIRM_MAX_ATTEMPTS) {
            currentCoroutineContext().ensureActive()
            delay(AMIENS_CONFIRM_INTERVAL_MS)
            val state = runCatching { api.getServerDetails(sessionId, config.gameId) }.getOrNull()
            lastState = state
            if (state != null && isAmiensConquestRotation(state)) {
                log(config, onEvent, "已重置为亚眠图池")
                return true
            }
            if (attempt == 2) {
                log(config, onEvent, "亚眠图池尚未生效，补发一次 RSP.updateServer", isDebug = true)
                updateQuiet(amiensPayload, "初始化亚眠重试")
            }
        }
        val actual = lastState?.let {
            val maps = it.rotation.joinToString(",") { r -> r.mapPrettyName.ifEmpty { extractPinnedMapName(r.mapImage) } }
            "mapMode=${it.mapMode}, rotation=[$maps]"
        } ?: "无法读取当前图池"
        val msg = "初始化亚眠图池失败，未确认切换成功（当前：$actual）"
        log(config, onEvent, msg, isError = true)
        onEvent(Event.Finished(false, msg))
        return false
    }

    /** 较长等待期间每 15 秒发送一次 Util.ping 保持 Blaze 连接活跃。 */
    private suspend fun delayWithPing(totalMs: Long, client: BlazeClient, socket: BlazeSocket) {
        var remaining = totalMs
        while (remaining > 0 && !socket.isClosed) {
            val step = minOf(remaining, PING_INTERVAL_MS)
            delay(step)
            remaining -= step
            if (remaining > 0 && !socket.isClosed) {
                client.ping()
            }
        }
    }

    /** 将图池状态格式化为紧凑单行摘要，如「西奈沙漠 · 行動模式 12/24图 (1/64)」。 */
    private fun formatPoolBrief(state: ServerState, targetMinMap: Int? = null): String {
        val firstMap = state.rotation.firstOrNull()?.mapPrettyName.orEmpty().ifEmpty { "未知地图" }
        val modesText = state.rotation.map { it.modePrettyName }.filter { it.isNotEmpty() }.distinct().joinToString("/")
        val mapPart = if (modesText.isNotEmpty()) "$firstMap · $modesText" else firstMap
        val countPart = if (targetMinMap != null) "${state.rotation.size}/${targetMinMap}图" else "${state.rotation.size}图"
        return "$mapPart $countPart (${state.slots.occupied}/${state.slots.soldierMax})"
    }

    /** 错误详情：GatewayError 展开原始 code/message/method，便于定位服务端拒绝原因。 */
    private fun describe(e: Throwable): String = when (e) {
        is GatewayError -> "code=${e.code} method=${e.method} raw=${e.rawMessage} (${e.message})"
        else -> e.message ?: e.javaClass.simpleName
    }

    companion object {
        private const val MAX_CONSECUTIVE_JOIN_FAILURES = 5
        private const val MAX_CONSECUTIVE_KICKS = 3
        private const val ANCHOR_RETRY_DELAY_MS = 1_500L
        private const val PING_INTERVAL_MS = 15_000L
        private const val AMIENS_CONFIRM_MAX_ATTEMPTS = 3
        private const val AMIENS_CONFIRM_INTERVAL_MS = 2_000L
    }

}
