package com.bf1.admin.tool.blaze

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CompletableFuture
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 响应包解析辅助（纯函数，可单测），对应 CardTool.js 的
 * connectionGroupIdFromLogin / rolesFromGameInfo / playerInPros / fetchFullGameData 提取逻辑。
 */
object BlazeParsing {

    /** 从 Authentication.login 响应提取连接组 ID。 */
    fun connectionGroupIdFromLogin(data: Map<String, Any?>?): Long {
        val sess = data?.get("SESS 3") as? Map<*, *> ?: data?.get("SESS") as? Map<*, *> ?: emptyMap<Any?, Any?>()
        val cgid: Any? = data?.get("CGID 9") ?: sess["CGID 9"]
        return when (cgid) {
            is List<*> -> (cgid.lastOrNull() as? Number)?.toLong() ?: 0L
            is Map<*, *> -> {
                val v = cgid["id"] ?: cgid["ID"] ?: cgid["entityId"]
                (v as? Number)?.toLong() ?: 0L
            }
            is Number -> cgid.toLong()
            else -> 0L
        }
    }

    /**
     * 从 UserSessions.lookupUsers 响应提取 userExtendedData（连接组三要素）。
     * 结构：ULST 43[0].EDAT 3.ULST 49[0] = [30722, 2, CGID] —— 必须取 ULST 49 的第一个元素，
     * 而非遍历整个 ULST 49（CardTool 的 userExtendedData = ULST 49[0]）。
     */
    fun parseUserExtendedData(data: Map<String, Any?>?): List<Long>? {
        val ulst = data?.get("ULST 43") as? List<*>
        val first = ulst?.firstOrNull() as? Map<*, *>
        val edat = first?.get("EDAT 3") as? Map<*, *>
        val inner = edat?.get("ULST 49") as? List<*>
        val ued = inner?.firstOrNull() as? List<*>
        return ued?.mapNotNull { (it as? Number)?.toLong() }
    }

    /** 从 getFullGameData 的 gameInfo 提取可用角色列表（RNFO.CRIT 的 key）。 */
    fun rolesFromGameInfo(gameInfo: Map<String, Any?>?): List<String> {
        val rnfo = gameInfo?.get("RNFO 3") as? Map<*, *> ?: gameInfo?.get("RNFO") as? Map<*, *> ?: return emptyList()
        val crit = rnfo["CRIT 513"] as? Map<*, *> ?: rnfo["CRIT"] as? Map<*, *> ?: return emptyList()
        return crit.keys.mapNotNull { it?.toString() }
    }

    /** 玩家是否在 PROS 列表中（按 personaId 匹配 PID）。 */
    fun playerInPros(players: List<Any?>?, personaId: Long): Boolean {
        return players.orEmpty().any { p ->
            val pid = (p as? Map<*, *>)?.get("PID  0") as? Number
            pid?.toLong() == personaId
        }
    }

    /**
     * 玩家记录是否"像真客户端在服里"（对应 Python joined_like_client）：
     * 有 PNET 字段、CONG 非 0、或 STAT ∈ (2, 4)。
     */
    fun joinedLikeClient(player: Map<String, Any?>?): Boolean {
        if (player == null) return false
        val hasPnet = player.keys.any { it.startsWith("PNET") }
        val cong = player.entries.firstOrNull { it.key.startsWith("CONG") }?.value as? Number
        val stat = player.entries.firstOrNull { it.key.startsWith("STAT") }?.value as? Number
        return hasPnet || (cong?.toLong() ?: 0L) != 0L || stat?.toLong() == 2L || stat?.toLong() == 4L
    }

    /** 从 gameInfo 提取协议版本 VSTR。 */
    fun protocolVersionFrom(gameInfo: Map<String, Any?>?): String =
        gameInfo?.get("VSTR 1")?.toString().orEmpty()

    /**
     * 判断服务端协议版本是否与客户端预期版本（默认 [BlazeClient.DEFAULT_PROTOCOL_VERSION] = "5161504"）不匹配：
     * 不匹配时说明服务端版本异常，应直接拒绝继续。空字符串（如满员/查询失败未能读到 VSTR）不判异常。
     */
    fun isAbnormalProtocolVersion(
        protocolVersion: String,
        expectedVersion: String = BlazeClient.DEFAULT_PROTOCOL_VERSION
    ): Boolean = protocolVersion.isNotEmpty() && protocolVersion != expectedVersion

    /**
     * 解析 GameManager.NotifyPlayerRemoved 通知；若匹配指定 [gameId] 与 [personaId]，返回原因码 REAS，否则返回 null。
     */
    fun playerRemovedReason(packet: BlazePacket, gameId: Long, personaId: Long): Long? {
        if (packet.method != "GameManager.NotifyPlayerRemoved") return null
        val data = packet.data ?: return null
        val gid = (data["GID  0"] as? Number)?.toLong() ?: (data["GID"] as? Number)?.toLong()
        val pid = (data["PID  0"] as? Number)?.toLong() ?: (data["PID"] as? Number)?.toLong()
        if (gid != gameId || pid != personaId) return null
        return (data["REAS 0"] as? Number)?.toLong() ?: (data["REAS"] as? Number)?.toLong() ?: -1L
    }

    /** 将 Blaze NotifyPlayerRemoved 的 REAS 数值转为可读说明。 */
    fun describeRemovedReason(reason: Long): String {
        val label = when (reason) {
            0L -> "PLAYER_JOIN_TIMEOUT(进服超时)"
            1L -> "PLAYER_CONN_LOST(连接断开)"
            2L -> "BLAZESERVER_CONN_LOST(Blaze断连)"
            3L -> "MIGRATION_FAILED(主机迁移失败)"
            4L -> "GAME_DESTROYED(房间已销毁)"
            5L -> "GAME_ENDED(对局结束)"
            6L -> "PLAYER_LEFT(主动离开)"
            7L -> "GROUP_LEFT(小队离开)"
            8L -> "PLAYER_KICKED(被踢出)"
            9L -> "PLAYER_KICKED_WITH_BAN(被封禁踢出)"
            10L -> "PLAYER_JOIN_FROM_QUEUE_FAILED(排队进服失败)"
            11L -> "PLAYER_RESERVATION_TIMEOUT(占位超时)"
            12L -> "HOST_EJECTED(被主机移出)"
            18L -> "服务端拒绝/异常移出"
            else -> "未知原因"
        }
        return "REAS=$reason $label"
    }
}

/** Blaze 登录结果（对应 CardTool createBlazeSession 中提取的信息）。 */
data class BlazeLoginResult(
    val displayName: String,
    val personaId: Long,
    val nucleusId: Long,
    val connectionGroupId: Long,
    val userExtendedData: List<Long>?
)

/** getFullGameData 结果；出错时 [errorName]/[errc] 非空、数据为空。 */
data class FullGameData(
    val gameInfo: Map<String, Any?>?,
    val players: List<Map<String, Any?>>,
    val protocolVersion: String,
    val roles: List<String>,
    val errorName: String? = null,
    val errc: Long? = null
)

/** joinGame 结果。 */
data class JoinResult(
    val ok: Boolean,
    val reason: String?,
    val protocolVersion: String?,
    val prosSeen: Boolean,
    val socketDead: Boolean,
    val roles: List<String> = emptyList(),
    val kicked: Boolean = false,
    val fatal: Boolean = false
)

/**
 * Blaze 高层客户端：封装登录/查身份/进服/查询等操作，对应 CardTool.js 的
 * blazeLogin / lookupUsers / joinServer / fetchFullGameData。
 *
 * 所有发送均带超时；socket 断开时抛 [BlazeConnectionClosedException]，由上层重建。
 */
class BlazeClient(
    private val socket: BlazeSocket,
    private val requestTimeoutMs: Long = 15_000,
    private val onDebug: ((String) -> Unit)? = null,
    private val onDebugError: ((String) -> Unit)? = null
) {
    private fun debug(msg: String) {
        onDebug?.invoke(msg)
    }

    /** 错误诊断通道（B3/B4）：仅错误/解析失败时输出，对排障有用，应转发给 UI。 */
    private fun debugError(msg: String) {
        onDebugError?.invoke(msg)
    }
    /** Authentication.login，返回 [BlazeLoginResult]。 */
    suspend fun login(authCode: String): BlazeLoginResult {
        val resp = send("Authentication.login", BlazePackets.login(authCode))
        if (resp.error != null) {
            val e = resp.error
            val raw = resp.rawBytes?.joinToString("") { "%02x".format(it) }.orEmpty()
            throw BlazeProtocolException(
                "Blaze 登录失败: ${e.message} " +
                    "(component=${e.component} errc=0x${resp.errc?.toString(16)} " +
                    "raw=${raw.take(160)})"
            )
        }
        val data = resp.data
            ?: throw BlazeProtocolException("Blaze 登录响应无数据")
        val sess = data["SESS 3"] as? Map<*, *>
            ?: throw BlazeProtocolException("Blaze 登录响应缺少 SESS")
        val displayName = (sess["PDTL 3"] as? Map<*, *>)?.get("DSNM 1")?.toString().orEmpty()
        val personaId = (sess["BUID 0"] as? Number)?.toLong() ?: 0L
        val nucleusId = (sess["UID  0"] as? Number)?.toLong() ?: 0L
        val connectionGroupId = BlazeParsing.connectionGroupIdFromLogin(data)
        val userExtendedData = lookupUserExtendedData(displayName)
        debug("登录: displayName=$displayName personaId=$personaId nucleusId=$nucleusId cgid=$connectionGroupId")
        debug("lookupUsers: userExtendedData=$userExtendedData")
        return BlazeLoginResult(
            displayName = displayName,
            personaId = personaId,
            nucleusId = nucleusId,
            connectionGroupId = connectionGroupId,
            userExtendedData = userExtendedData
        )
    }

    /** UserSessions.lookupUsers → userExtendedData（连接组三要素），失败返回 null。 */
    private suspend fun lookupUserExtendedData(displayName: String): List<Long>? {
        val resp = send("30722.50", BlazePackets.lookupUsers(displayName))
        if (resp.error != null) {
            debugError("lookupUsers 错误: ${resp.error.message} (component=${resp.error.component} errc=0x${resp.errc?.toString(16)})")
            return null
        }
        val ued = BlazeParsing.parseUserExtendedData(resp.data)
        if (ued == null) {
            debugError("lookupUsers 解析失败: keys=${resp.data?.keys}")
        }
        return ued
    }

    /** 进服前上报客户端状态（MODE=1）与网络信息。 */
    suspend fun reportClientState() {
        send("Util.setClientState", BlazePackets.setClientState(1), timeoutMs = 8_000)
        send("UserSessions.updateNetworkInfo", BlazePackets.updateNetworkInfo(), timeoutMs = 8_000)
    }

    /** 发送 Util.ping 心跳包保持 Blaze 长连接活跃。 */
    suspend fun ping(timeoutMs: Long = 5_000): Boolean =
        runCatching {
            val resp = send("Util.ping", emptyMap(), timeoutMs = timeoutMs)
            resp.error == null
        }.getOrDefault(false)

    /** GameManager.getFullGameData；出错时不抛异常，把 errorName/errc 带回给调用方。 */
    suspend fun getFullGameData(gameId: Long, timeoutMs: Long = 20_000): FullGameData {
        val resp = send("GameManager.getFullGameData", BlazePackets.getFullGameData(gameId), timeoutMs = timeoutMs)
        if (resp.error != null) {
            return FullGameData(null, emptyList(), "", emptyList(), resp.error.name, resp.errc)
        }
        val data = resp.data
            ?: return FullGameData(null, emptyList(), "", emptyList(), "NO_DATA", null)
        val lgam = data["LGAM 43"] as? List<*> ?: emptyList<Any?>()
        val block = lgam.firstOrNull() as? Map<*, *>
        val gameInfo = (block?.get("GAME 3") as? Map<*, *>)?.mapKeys { it.key.toString() }
        @Suppress("UNCHECKED_CAST")
        val players = (block?.get("PROS 43") as? List<*>)?.filterIsInstance<Map<String, Any?>>() ?: emptyList()
        return FullGameData(
            gameInfo = gameInfo,
            players = players,
            protocolVersion = gameInfo?.get("VSTR 1")?.toString().orEmpty(),
            roles = BlazeParsing.rolesFromGameInfo(gameInfo)
        )
    }

    /**
     * GameManager.joinGame（纯 Blaze 直连）。
     *
     * 进服前用 getFullGameData 拿真实协议版本与角色；满员（[PARTICIPANT_SLOTS_FULL_ERRC]）
     * 或查询失败时复用 [protocolVersionCache]/[rolesCache]（对应 Python direct_join 的复用逻辑）。
     * joinGame 报错后由 [shouldRebuildSession] 判定是否要重建整个会话。
     */
    suspend fun joinGame(
        gameId: Long,
        personaId: Long,
        platformId: Long,
        connectionGroupId: Long,
        userExtendedData: List<Long>?,
        protocolVersionCache: String,
        rolesCache: List<String> = emptyList(),
        postJoinState: Boolean = true,
        joinConfirmTimeoutMs: Long = 12_000,
        joinPollIntervalMs: Long = 500,
        prefetchedGameData: FullGameData? = null
    ): JoinResult {
        val gameData = prefetchedGameData ?: runCatching { getFullGameData(gameId) }.getOrNull()
        if (gameData != null && BlazeParsing.isAbnormalProtocolVersion(gameData.protocolVersion)) {
            throw AbnormalServerProtocolException(gameData.protocolVersion)
        }
        val slotsFull = gameData?.errc == PARTICIPANT_SLOTS_FULL_ERRC
        val protocolVersion = gameData?.protocolVersion?.takeIf { it.isNotEmpty() }
            ?: protocolVersionCache.ifEmpty { DEFAULT_PROTOCOL_VERSION }
        val roles = gameData?.roles?.takeIf { it.isNotEmpty() } ?: rolesCache
        if (slotsFull) {
            debug("getFullGameData 满员(errc=$PARTICIPANT_SLOTS_FULL_ERRC)，复用 protocolVersion=$protocolVersion roles=$roles")
        } else if (gameData?.errorName != null) {
            debugError("getFullGameData 失败: ${gameData.errorName}，复用 protocolVersion=$protocolVersion roles=$roles")
        }
        val role = roles.firstOrNull { it == "soldier" } ?: roles.firstOrNull() ?: "soldier"
        val connectionGroup = if (userExtendedData != null && userExtendedData.size >= 3) {
            userExtendedData.take(3)
        } else {
            listOf(30722L, 2L, connectionGroupId)
        }

        debug(
            "joinGame: gameId=$gameId personaId=$personaId platformId=$platformId " +
                "connectionGroup=$connectionGroup protocolVersion=$protocolVersion role=$role"
        )
        // 清空上一轮遗留的通知，避免误匹配旧的 NotifyPlayerRemoved
        socket.clearNotifications()
        val resp = try {
            send(
                "GameManager.joinGame",
                BlazePackets.joinGame(
                    gameId = gameId,
                    personaId = personaId,
                    platformId = platformId,
                    connectionGroup = connectionGroup,
                    protocolVersion = protocolVersion,
                    role = role,
                    gent = 0
                ),
                timeoutMs = 12_000
            )
        } catch (e: BlazeConnectionClosedException) {
            return JoinResult(false, "连接已断开", protocolVersion, false, true, roles)
        }
        if (resp.error != null) {
            return JoinResult(
                ok = false,
                reason = "joinGame 返回错误: ${resp.error.message} (${resp.error.name})",
                protocolVersion = protocolVersion,
                prosSeen = false,
                socketDead = shouldRebuildSession(resp.error.name),
                roles = roles,
                fatal = isFatalJoinError(resp.error.name)
            )
        }

        // 若刚进服就被服务端移出（如 REAS=18 / REAS=8），直接快速失败，避免白等 12 秒
        pollPlayerRemovedReason(gameId, personaId)?.let { reas ->
            val desc = BlazeParsing.describeRemovedReason(reas)
            debugError("进服后被服务端移出: $desc")
            return JoinResult(
                ok = false,
                reason = "被服务端踢出 ($desc)",
                protocolVersion = protocolVersion,
                prosSeen = false,
                socketDead = false,
                roles = roles,
                kicked = true,
                fatal = reas == 9L
            )
        }

        // 进服后伪装真客户端（对应 Python send_state_bundle）；失败只记日志，不影响进服判定
        if (postJoinState) {
            runCatching { sendPostJoinState(gameId, personaId, connectionGroup.last(), gameData?.gameInfo) }
                .onFailure { debugError("post-join 状态包失败: ${it.message}") }
            // 等 UserSessions 的 game 绑定通知（不丢弃 NotifyPlayerRemoved）
            runCatching { waitSessionGameBinding(gameId, personaId, 1_500) }
                .onSuccess { if (it) debug("已收到 UserSessionExtendedDataUpdate 绑定通知") }
        }

        // 确认进服：只认 PROS 里出现自己的 PID（对齐 Python wait_until_seen）。
        // 期间持续检查 NotifyPlayerRemoved，收到踢出通知立即失败返回。
        val deadline = System.currentTimeMillis() + joinConfirmTimeoutMs
        var lastErrorName: String? = null
        var lastErrc: Long? = null
        while (System.currentTimeMillis() < deadline) {
            pollPlayerRemovedReason(gameId, personaId)?.let { reas ->
                val desc = BlazeParsing.describeRemovedReason(reas)
                debugError("进服确认期间被服务端移出: $desc")
                return JoinResult(
                    ok = false,
                    reason = "被服务端踢出 ($desc)",
                    protocolVersion = protocolVersion,
                    prosSeen = false,
                    socketDead = false,
                    roles = roles,
                    kicked = true,
                    fatal = reas == 9L
                )
            }
            val state = runCatching { getFullGameData(gameId) }.getOrNull()
            lastErrorName = state?.errorName
            lastErrc = state?.errc
            val player = state?.players?.let { playerRecord(it, personaId) }
            if (player != null) {
                val likeClient = BlazeParsing.joinedLikeClient(player)
                debug("确认进服: PID 已在 PROS (joinedLikeClient=$likeClient)")
                return JoinResult(true, null, protocolVersion, true, false, roles)
            }
            kotlinx.coroutines.delay(joinPollIntervalMs)
        }
        val tail = lastErrorName?.let { " (最近一次 getFullGameData: $it errc=$lastErrc)" }.orEmpty()
        return JoinResult(
            ok = false,
            reason = "进服确认超时，未在玩家列表中找到 personaId=$personaId$tail",
            protocolVersion = protocolVersion,
            prosSeen = false,
            socketDead = false,
            roles = roles
        )
    }

    /** 非阻塞检查是否收到了当前玩家在目标服的 NotifyPlayerRemoved 通知，返回 REAS 或 null。 */
    fun pollPlayerRemovedReason(gameId: Long, personaId: Long): Long? {
        val packet = socket.pollMatchingNotification {
            BlazeParsing.playerRemovedReason(it, gameId, personaId) != null
        } ?: return null
        return BlazeParsing.playerRemovedReason(packet, gameId, personaId)
    }

    /**
     * 持续占位等待，直到收到服务端 NotifyPlayerRemoved（通常约 30 秒空闲/未连真客户端后踢出）、
     * 连接断开，或达到上限 [maxWaitMs]。协程取消时立即退出。
     * @return 收到踢出通知时返回 REAS 码；连接断开或超时返回 null。
     */
    suspend fun waitUntilPlayerRemoved(
        gameId: Long,
        personaId: Long,
        maxWaitMs: Long = 60_000,
        pollIntervalMs: Long = 250,
        pingIntervalMs: Long = 15_000
    ): Long? {
        val now = System.currentTimeMillis()
        val deadline = now + maxWaitMs
        var nextPingAt = now + pingIntervalMs
        while (System.currentTimeMillis() < deadline && !socket.isClosed) {
            pollPlayerRemovedReason(gameId, personaId)?.let { return it }
            if (pingIntervalMs > 0 && System.currentTimeMillis() >= nextPingAt) {
                ping()
                nextPingAt = System.currentTimeMillis() + pingIntervalMs
                if (socket.isClosed) break
            }
            kotlinx.coroutines.delay(pollIntervalMs)
        }
        return pollPlayerRemovedReason(gameId, personaId)
    }

    /** 等 UserSessions.UserSessionExtendedDataUpdate 通知里出现该 persona+gameId 的绑定（不丢弃其他通知）。 */
    suspend fun waitSessionGameBinding(gameId: Long, personaId: Long, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline && !socket.isClosed) {
            val packet = socket.pollMatchingNotification { p ->
                p.method == "UserSessions.UserSessionExtendedDataUpdate" &&
                    sessionHasGame(p.data, personaId, gameId)
            }
            if (packet != null) return true
            // 如果已经收到被踢通知，提前结束等待，交由外层立即报错
            if (socket.hasNotification { BlazeParsing.playerRemovedReason(it, gameId, personaId) != null }) break
            kotlinx.coroutines.delay(100)
        }
        return false
    }

    /** 进服后「伪装真客户端」状态包：mesh / 玩家属性 / MODE=3 / telemetry。 */
    private suspend fun sendPostJoinState(
        gameId: Long,
        personaId: Long,
        localConnectionGroupId: Long,
        gameInfo: Map<String, Any?>?
    ) {
        val groups = connectionGroups(gameInfo, localConnectionGroupId)
        for (group in groups) {
            runCatching { send("GameManager.meshEndpointsConnected", BlazePackets.meshEndpointsConnected(gameId, group), 8_000) }
        }
        runCatching { send("GameManager.updateMeshConnection", BlazePackets.updateMeshConnection(gameId, personaId), 8_000) }
        for ((key, value) in listOf(
            "latency" to "40",
            "InGame" to "true",
            "OriginalPartyLeader" to "false",
            "UserState" to "Loading",
            "UserState" to "Playing"
        )) {
            runCatching { send("GameManager.setPlayerAttributes", BlazePackets.setPlayerAttributes(gameId, personaId, key, value), 8_000) }
        }
        runCatching { send("Util.setClientState", BlazePackets.setClientState(3), 8_000) }
        val telemetryTargets = groups.filter { it != localConnectionGroupId }.ifEmpty { groups }
        for (target in telemetryTargets) {
            runCatching { send("GameManager.reportTelemetry", BlazePackets.reportTelemetry(gameId, localConnectionGroupId, target), 8_000) }
        }
    }

    private fun playerRecord(players: List<Map<String, Any?>>, personaId: Long): Map<String, Any?>? =
        players.firstOrNull { (it["PID  0"] as? Number)?.toLong() == personaId }

    private fun sessionHasGame(data: Map<String, Any?>?, personaId: Long, gameId: Long): Boolean {
        val d = data ?: return false
        if ((d["USID"] as? Number)?.toLong() != personaId && (d["USID 0"] as? Number)?.toLong() != personaId) return false
        val sessionData = d["DATA"] as? Map<*, *> ?: d["DATA 3"] as? Map<*, *> ?: return false
        val ulst = sessionData["ULST"] as? List<*> ?: sessionData["ULST 43"] as? List<*> ?: return false
        return ulst.any { item ->
            item is List<*> && item.size >= 3 &&
                item[0]?.toString() == "GameManager" &&
                (item[2] as? Number)?.toLong() == gameId
        }
    }

    private fun connectionGroups(gameInfo: Map<String, Any?>?, localConnectionGroupId: Long): List<Long> {
        val groups = LinkedHashSet<Long>()
        if (localConnectionGroupId != 0L) groups.add(localConnectionGroupId)
        for (key in listOf("PHST", "THST", "DHST")) {
            val entry = gameInfo?.entries?.firstOrNull { it.key.startsWith(key) }?.value as? Map<*, *>
            val cong = (entry?.get("CONG") as? Number)?.toLong()
                ?: (entry?.get("CONG 0") as? Number)?.toLong()
            if (cong != null && cong != 0L) groups.add(cong)
        }
        return groups.toList()
    }

    // ── 底层发送 ──

    private suspend fun send(
        method: String,
        data: Map<String, Any?>,
        timeoutMs: Long = requestTimeoutMs
    ): BlazePacket = withTimeout(timeoutMs) {
        socket.send(BlazeRequest(method = method, data = data)).awaitResult()
    }

    companion object {
        /** GameManager 4.4 PARTICIPANT_SLOTS_FULL：服务器满员时 getFullGameData 返回的 errc（0x40040000）。 */
        const val PARTICIPANT_SLOTS_FULL_ERRC = 1074003968L

        /** 默认协议版本（与 CardTool / Python DEFAULT_PROTOCOL_VERSION 一致）。 */
        const val DEFAULT_PROTOCOL_VERSION = "5161504"

        /**
         * joinGame 报错后是否需要重建整个 Blaze 会话（对应 Python stay_forever 的
         * close_session + connect_session），而不是在同一 socket 上继续重试。
         */
        fun shouldRebuildSession(errorName: String): Boolean =
            errorName.contains("AUTHENTICATION_REQUIRED") ||
                errorName.contains("UNRESPONSIVE_GAME_STATE") ||
                errorName.contains("INVALID_SESSION") ||
                errorName.contains("SESSION_EXPIRED") ||
                errorName.contains("TIMEOUT")

        /**
         * 明确不可恢复的 joinGame 拒绝错误（封禁、密码/准入不符、游戏不存在、权限不足、协议版本不匹配），
         * 遇到时应立即停止而不是继续盲目重试；满员（*_FULL）不在此列，交由连续失败次数止损。
         */
        fun isFatalJoinError(errorName: String): Boolean =
            errorName == "GAMEMANAGER_ERR_INVALID_GAME_ID" ||
                errorName == "GAMEMANAGER_ERR_PLAYER_BANNED" ||
                errorName == "AUTH_ERR_BANNED" ||
                errorName == "AUTH_ERR_PERSONA_BANNED" ||
                errorName == "GAMEMANAGER_ERR_GAME_ENTRY_CRITERIA_FAILED" ||
                errorName == "AUTH_ERR_INVALID_PASSWORD" ||
                errorName == "GAMEMANAGER_ERR_PERMISSION_DENIED" ||
                errorName == "ERR_AUTHORIZATION_REQUIRED" ||
                errorName == "GAMEMANAGER_ERR_GAME_PROTOCOL_VERSION_MISMATCH"
    }
}

/** Blaze 协议错误（响应结构不符合预期）。 */
class BlazeProtocolException(message: String) : Exception(message)

/** 服务端协议版本与客户端预期版本不匹配，应立即中止卡服流程，避免继续重试或破坏图池。 */
class AbnormalServerProtocolException(val protocolVersion: String) :
    Exception("服务端版本不匹配，无法进行")

private suspend fun <T> CompletableFuture<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    whenComplete { value, error ->
        if (error != null) cont.resumeWithException(error) else cont.resume(value)
    }
    cont.invokeOnCancellation { cancel(true) }
}
