package com.bf1.admin.tool.data.remote

import com.bf1.admin.tool.cardtool.RspInfo
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.TimeUnit

class EAApiService {
    companion object {
        private const val API_URL = "https://sparta-gw.battlelog.com/jsonrpc/pc/api"
        private const val CLIENT_VERSION = "release-bf1-lsu35_26385_ad7bf56a_tunguska_all_prod"
        private const val DB_ID = "Tunguska.Shipping2PC.Win32"

        // ---- EA app (Juno) 认证参数，复刻 EAappEmulater / eaid_to_pid.py ----
        private const val JUNO_TOKEN_ENDPOINT = "https://accounts.ea.com/connect/token"
        private const val JUNO_CLIENT_ID = "JUNO_PC_CLIENT"
        private const val JUNO_CLIENT_SECRET =
            "4mRLtYMb6vq9qglomWEaT4ChxsXWcyqbQpuBNfMPOYOiDmYYQmjuaBsF2Zp0RyVeWkfqhE9TuGgAw7te"
        private const val JUNO_REDIRECT_URI = "qrc:///html/login_successful.html"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    // Mutex 防止多个协程同时触发完整兑换流程。
    private val refreshMutex = Mutex()

    // ═══════════════════════════════════════════════════
    // 数据类
    // ═══════════════════════════════════════════════════

    data class PersonaInfo(val displayName: String, val personaId: String)
    data class SessionInfo(
        val sessionId: String,
        val persona: PersonaInfo,
        val rotated: RotatedCookies
    )
    data class RefreshResult(val sessionId: String, val rotated: RotatedCookies)
    data class AdminInfo(val personaId: String, val displayName: String, val avatar: String)
    data class EaPidResult(val personaId: String, val rotated: RotatedCookies)
    /** Juno token 交换结果：access_token 用于查 PID，refresh_token 用于后续静默续期。 */
    data class JunoTokenResult(val accessToken: String, val refreshToken: String)
    /** Juno 授权 URL 及关联参数（调用方须保存 codeVerifier 用于后续 token 交换）。 */
    data class JunoAuthParams(val authUrl: String, val codeVerifier: String, val codeChallenge: String)

    /**
     * EA 原生查 PID 失败（含 Juno 重试失败），携带本轮累积的轮换 cookie。
     * 403 insufficient_scope 恒定触发，Juno 重试失败时若丢弃轮换，连续失败会让旧凭证
     * 逐渐失效；CredentialManager 兜底 gametools 前会先落库本轮轮换。
     */
    class EaPidQueryException(
        message: String,
        cause: Throwable?,
        val rotated: RotatedCookies
    ) : Exception(message, cause)

    /** ORIGIN token 缺少 dp.server.default scope（脚本中触发 Juno 回退的 403）。 */
    class InsufficientScopeException(message: String) : Exception(message)

    /**
     * remid/sid 凭证已过期，需要用户重新登录。
     */
    class CredentialsExpiredException(message: String) : Exception(message)

    // ═══════════════════════════════════════════════════
    // Juno 授权 URL 生成（WebView 登录用）
    // ═══════════════════════════════════════════════════

    /** 生成 Juno PKCE 授权 URL。返回 [JunoAuthParams]，调用方打开 authUrl 到 WebView。 */
    fun buildJunoAuthUrl(): JunoAuthParams {
        val random = SecureRandom()
        val codeVerifier = b64url(ByteArray(32).also { random.nextBytes(it) })
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII))
        val codeChallenge = b64url(digest)
        val nonce = ByteBuffer.wrap(ByteArray(4).also { random.nextBytes(it) }).int.toString()
        val ts = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss:SSS")
            .withZone(ZoneOffset.UTC).format(Instant.now())
        val pcSign = buildPcSign(if (random.nextBoolean()) "v1" else "v2", ts)

        val authUrl = "https://accounts.ea.com/connect/auth".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", JUNO_CLIENT_ID)
            .addQueryParameter("sbiod_enabled", "false")
            .addQueryParameter("response_type", "code")
            .addQueryParameter("locale", "en_US")
            .addQueryParameter("pc_sign", pcSign)
            .addQueryParameter("nonce", nonce)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("code_challenge", codeChallenge)
            .build()
            .toString()

        return JunoAuthParams(authUrl, codeVerifier, codeChallenge)
    }

    // ═══════════════════════════════════════════════════
    // Juno Token 端点
    // ═══════════════════════════════════════════════════

    /**
     * WebView 登录完成后用 code 换 access_token + refresh_token。
     * POST /connect/token grant_type=authorization_code。
     */
    fun exchangeJunoCode(code: String, codeVerifier: String): JunoTokenResult {
        val tokenBody = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("code_verifier", codeVerifier)
            .add("client_id", JUNO_CLIENT_ID)
            .add("client_secret", JUNO_CLIENT_SECRET)
            .add("redirect_uri", JUNO_REDIRECT_URI)
            .add("token_format", "JWS")
            .build()
        val tokenRequest = Request.Builder().url(JUNO_TOKEN_ENDPOINT)
            .header("User-Agent", "EAApp/13.0 (Windows)")
            .post(tokenBody)
            .build()

        client.newCall(tokenRequest).execute().use { response ->
            val body = response.body?.string()
                ?: throw Exception("Empty response exchanging juno code")
            if (response.code != 200) {
                throw Exception("Juno code 交换失败: HTTP ${response.code}: $body")
            }
            val json = JSONObject(body)
            val accessToken = json.optString("access_token", "").ifEmpty {
                throw Exception("Juno token 响应没有 access_token: $body")
            }
            val refreshToken = json.optString("refresh_token", "").ifEmpty {
                throw Exception("Juno token 响应没有 refresh_token: $body")
            }
            return JunoTokenResult(accessToken, refreshToken)
        }
    }

    /**
     * 用已存储的 refresh_token 静默换新的 access_token。
     * POST /connect/token grant_type=refresh_token。
     * EA 会同时下发新的 refresh_token（rotation），调用方自行持久化。
     */
    fun refreshJunoAccessToken(refreshToken: String): JunoTokenResult {
        val tokenBody = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", JUNO_CLIENT_ID)
            .add("client_secret", JUNO_CLIENT_SECRET)
            .add("token_format", "JWS")
            .build()
        val tokenRequest = Request.Builder().url(JUNO_TOKEN_ENDPOINT)
            .header("User-Agent", "EAApp/13.0 (Windows)")
            .post(tokenBody)
            .build()

        client.newCall(tokenRequest).execute().use { response ->
            val body = response.body?.string()
                ?: throw Exception("Empty response refreshing juno token")
            if (response.code != 200) {
                throw Exception("Juno refresh 失败: HTTP ${response.code}: $body")
            }
            val json = JSONObject(body)
            val accessToken = json.optString("access_token", "").ifEmpty {
                throw Exception("Juno refresh 响应没有 access_token: $body")
            }
            // refresh_token rotation：EA 可能下发新的 refresh_token
            val newRefreshToken = json.optString("refresh_token", "").ifEmpty { refreshToken }
            return JunoTokenResult(accessToken, newRefreshToken)
        }
    }

    // ═══════════════════════════════════════════════════
    // 被动 Cookie 更新（对应 EAappEmulater 的 UpdateCookie）
    // ═══════════════════════════════════════════════════

    /**
     * 单次认证流程内累积 Set-Cookie。
     *
     * 刻意做成按次创建的局部对象而非 service 上的共享字段：轮换结果必须与产生它的
     * 那次调用绑定，否则会被写到别的账号头上。
     */
    private class CookieCollector {
        var rotated: RotatedCookies = RotatedCookies()
            private set

        fun absorb(response: okhttp3.Response) {
            rotated = accumulateRotatedCookies(rotated, response.headers("Set-Cookie"))
        }
    }

    // ═══════════════════════════════════════════════════
    // 对外接口
    // ═══════════════════════════════════════════════════

    /**
     * 认证流程：Juno access_token + remid/sid → persona + auth_code + sessionId。
     * auth_code 使用 display=junoWeb%2Flogin 桥接参数直接从 cookie 换取，不依赖 access_token。
     */
    suspend fun authenticate(
        junoAccessToken: String,
        remid: String,
        sid: String
    ): Result<SessionInfo> = runCatching {
        val cookies = CookieCollector()
        val cookieHeader = "remid=$remid; sid=$sid"
        val persona = getPersonaInfo(junoAccessToken)
        val authCode = getAuthCode(cookieHeader, cookies)
        val sessionId = getSessionId(authCode)
        SessionInfo(sessionId, persona, cookies.rotated)
    }

    suspend fun refreshSessionId(remid: String, sid: String): RefreshResult = refreshMutex.withLock {
        val cookies = CookieCollector()
        val cookieHeader = "remid=$remid; sid=$sid"
        val authCode = getAuthCode(cookieHeader, cookies)
        RefreshResult(getSessionId(authCode), cookies.rotated)
    }

    /**
     * Juno（EA app）OAuth 完整流程：PKCE + pc_sign 授权 → code → token 交换。
     * ORIGIN token 缺 dp.server.default scope（403 insufficient_scope）时自动调用。
     */
    private fun getAccessTokenJuno(remid: String, sid: String, cookies: CookieCollector): String {
        val random = SecureRandom()
        val codeVerifier = b64url(ByteArray(32).also { random.nextBytes(it) })
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII))
        val codeChallenge = b64url(digest)
        val nonce = ByteBuffer.wrap(ByteArray(4).also { random.nextBytes(it) }).int.toString()
        val ts = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss:SSS")
            .withZone(ZoneOffset.UTC).format(Instant.now())
        val pcSign = buildPcSign(if (random.nextBoolean()) "v1" else "v2", ts)

        val authUrl = "https://accounts.ea.com/connect/auth".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", JUNO_CLIENT_ID)
            .addQueryParameter("sbiod_enabled", "false")
            .addQueryParameter("response_type", "code")
            .addQueryParameter("locale", "en_US")
            .addQueryParameter("pc_sign", pcSign)
            .addQueryParameter("nonce", nonce)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("code_challenge", codeChallenge)
            .build()

        val authRequest = Request.Builder().url(authUrl)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/118.0.0.0 Safari/537.36")
            .header("Cookie", "remid=$remid; sid=$sid")
            .build()

        client.newCall(authRequest).execute().use { response ->
            cookies.absorb(response)
            val location = response.header("Location")
            val isRedirect = response.code in 301..308
            if (!isRedirect || location == null || !location.contains("login_successful.html")) {
                throw Exception("Juno 授权未成功: HTTP ${response.code}, Location=$location")
            }
            // qrc:/// 是自定义 scheme，不走 HttpUrl 解析；且与 getAuthCode 的取法保持一致
            val callback = if ('#' in location) location.replaceFirst('#', '&') else location
            if (callback.contains("error=")) throw Exception("Juno 授权返回错误: $callback")
            val code = callback.substringAfter("code=", "").substringBefore("&")
            if (code.isEmpty()) throw Exception("Juno 回调里没有 code: $location")

            val tokenBody = FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("code_verifier", codeVerifier)
                .add("client_id", JUNO_CLIENT_ID)
                .add("client_secret", JUNO_CLIENT_SECRET)
                .add("redirect_uri", JUNO_REDIRECT_URI)
                .add("token_format", "JWS")
                .build()
            val tokenRequest = Request.Builder().url(JUNO_TOKEN_ENDPOINT)
                .header("User-Agent", "EAApp/13.0 (Windows)")
                .post(tokenBody)
                .build()

            client.newCall(tokenRequest).execute().use { tokenResponse ->
                cookies.absorb(tokenResponse)
                val tokenBodyStr = tokenResponse.body?.string()
                    ?: throw Exception("Empty response exchanging juno token")
                if (tokenResponse.code != 200) {
                    throw Exception("Juno token 交换失败: HTTP ${tokenResponse.code}: $tokenBodyStr")
                }
                return JSONObject(tokenBodyStr).optString("access_token", "").ifEmpty {
                    throw Exception("Juno token 响应没有 access_token: $tokenBodyStr")
                }
            }
        }
    }

    /**
     * 直接用 Juno access_token 查 PID（refresh_token 静默续期后使用）。
     * 与 [resolvePlayerNameByEAID] 不同：跳过了 ORIGIN cookie → 403 → Juno cookie 的全流程，
     * 直接把已获得的 Juno token 用于 personas 查询。
     */
    fun resolvePlayerNameByJunoToken(accessToken: String, eaid: String): EaPidResult {
        val cookies = CookieCollector()
        return queryPersonas(accessToken, eaid, cookies)
    }

    /**
     * cookie 查 PID：remid/sid → Juno PKCE → access_token → gateway personas。
     */
    fun resolvePlayerNameByEAID(remid: String, sid: String, eaid: String): EaPidResult {
        val cookies = CookieCollector()
        try {
            val junoToken = getAccessTokenJuno(remid, sid, cookies)
            return queryPersonas(junoToken, eaid, cookies)
        } catch (e: Exception) {
            throw EaPidQueryException(
                "Juno cookie 查 PID 失败: ${e.message}",
                e, cookies.rotated
            )
        }
    }

    /**
     * gateway personas 查询（按 displayName）。403 insufficient_scope（ORIGIN token
     * 缺 dp.server.default scope）时抛 [InsufficientScopeException]，由
     * [resolvePlayerNameByEAID] 换 Juno token 重试一次。
     */
    private fun queryPersonas(accessToken: String, eaid: String, cookies: CookieCollector): EaPidResult {
        val url = "https://gateway.ea.com/proxy/identity/personas".toHttpUrl()
            .newBuilder()
            .addQueryParameter("namespaceName", "cem_ea_id")
            .addQueryParameter("displayName", eaid)
            .build()
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("X-Expand-Results", "true")
            .header("Authorization", "Bearer $accessToken")
            .build()

        client.newCall(request).execute().use { response ->
            cookies.absorb(response)
            val body = response.body?.string()
                ?: throw Exception("Empty response getting personas")
            if (!response.isSuccessful) {
                if (isInsufficientScope(response.code, body)) {
                    throw InsufficientScopeException("ORIGIN token 缺少 scope (HTTP ${response.code})")
                }
                throw Exception("personas 请求失败: HTTP ${response.code}: $body")
            }
            return EaPidResult(parsePersonaId(JSONObject(body)), cookies.rotated)
        }
    }

    // ═══════════════════════════════════════════════════
    // EA API：access_token → 玩家身份
    // ═══════════════════════════════════════════════════

    private fun getPersonaInfo(accessToken: String): PersonaInfo {
        val request = Request.Builder()
            .url("https://gateway.ea.com/proxy/identity/pids/me/personas")
            .header("Authorization", "Bearer $accessToken")
            .header("X-Expand-Results", "true")
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string()
                ?: throw Exception("Empty response getting persona")
            val json = JSONObject(body)
            val personas = json.optJSONObject("personas")
                ?.optJSONArray("persona")
                ?: throw Exception("No personas found")

            for (i in 0 until personas.length()) {
                val p = personas.getJSONObject(i)
                if (p.optString("namespaceName") == "cem_ea_id") {
                    return PersonaInfo(
                        displayName = p.optString("displayName"),
                        personaId = jsonOptString(p, "personaId")
                            ?: throw Exception("cem_ea_id persona 缺少 personaId")
                    )
                }
            }
            throw Exception("No cem_ea_id persona found")
        }
    }

    // ═══════════════════════════════════════════════════
    // EA API：cookie → auth_code（换 Battlelog sessionId 用）
    // ═══════════════════════════════════════════════════

    /**
     * cookie 换 auth_code。使用 display=junoWeb%2Flogin 桥接参数，
     * 不需要 access_token —— Juno 和 ORIGIN 体系的 cookie 都接受。
     */
    private fun getAuthCode(
        cookieHeader: String,
        cookies: CookieCollector
    ): String {
        val url = "https://accounts.ea.com/connect/auth" +
                "?client_id=sparta-backend-as-user-pc" +
                "&response_type=code" +
                "&display=junoWeb%2Flogin" +
                "&prompt=none" +
                "&release_type=prod"

        val request = Request.Builder().url(url)
            .header("Cookie", cookieHeader)
            .build()

        client.newCall(request).execute().use { response ->
            cookies.absorb(response)
            val location = response.header("Location")
            if (response.code != 302)
                throw Exception("Expected 302 for auth code, got ${response.code}")
            if (location == null)
                throw Exception("No Location header for auth code")
            val code = location.substringAfter("code=", "").substringBefore("&")
            if (code.isEmpty())
                throw Exception("No code in redirect: $location")
            return code
        }
    }

    // ═══════════════════════════════════════════════════
    // Battlelog API：auth_code → sessionId
    // ═══════════════════════════════════════════════════

    private fun getSessionId(authCode: String): String {
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", "Authentication.getEnvIdViaAuthCode")
            put("params", JSONObject().apply {
                put("authCode", authCode)
                put("locale", "zh-tw")
            })
            put("id", UUID.randomUUID().toString())
        }

        val request = Request.Builder()
            .url(API_URL)
            .header("X-ClientVersion", CLIENT_VERSION)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val respBody = response.body?.string()
                ?: throw Exception("Empty response getting session")
            val json = JSONObject(respBody)
            val result = json.optJSONObject("result")
                ?: throw Exception("No result: $respBody")
            return result.optString("sessionId", "").ifEmpty {
                throw Exception("No sessionId in result: $respBody")
            }
        }
    }

    // ═══════════════════════════════════════════════════
    // Battlelog API：服务器 & 管理员操作
    // ═══════════════════════════════════════════════════

    /**
     * GameServer.getFullServerDetails：按 14 位 gameId 查询服务器完整信息。
     * 响应同时含 gameId（serverInfo）与 serverId（rspInfo.server），
     * 是添加服务器时同时拿到两个 ID 的唯一可靠途径（RSP.getServerDetails 只返回 serverId）。
     */
    fun getFullServerDetails(sessionId: String, gameId: String): RspInfo {
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", "GameServer.getFullServerDetails")
            put("params", JSONObject().apply {
                put("game", "tunguska")
                put("gameId", gameId)
            })
            put("id", UUID.randomUUID().toString())
        }

        val request = Request.Builder()
            .url(API_URL)
            .header("X-GatewaySession", sessionId)
            .header("X-ClientVersion", CLIENT_VERSION)
            .header("X-DbId", DB_ID)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val respBody = response.body?.string()
                ?: throw Exception("Empty response getting full server details")
            val json = JSONObject(respBody)
            if (json.has("error")) {
                val err = json.getJSONObject("error")
                throw GatewayError(err.optInt("code"), err.optString("message"), "GameServer.getFullServerDetails")
            }
            val result = json.optJSONObject("result")
                ?: throw Exception("No result: $respBody")
            return parseFullServerDetails(result)
        }
    }

    /**
     * RSP.getServerDetails：按不变的 8 位 serverId 查询最新服务器名与 persistedGameId (UUID)。
     */
    fun getRspServerIdentity(sessionId: String, serverId: String): RspServerIdentity {
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", "RSP.getServerDetails")
            put("params", JSONObject().apply {
                put("game", "tunguska")
                put("serverId", serverId)
            })
            put("id", UUID.randomUUID().toString())
        }

        val request = Request.Builder()
            .url(API_URL)
            .header("X-GatewaySession", sessionId)
            .header("X-ClientVersion", CLIENT_VERSION)
            .header("X-DbId", DB_ID)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val respBody = response.body?.string()
                ?: throw Exception("Empty response getting RSP server details")
            val json = JSONObject(respBody)
            if (json.has("error")) {
                val err = json.getJSONObject("error")
                throw GatewayError(err.optInt("code"), err.optString("message"), "RSP.getServerDetails")
            }
            val result = json.optJSONObject("result")
                ?: throw Exception("No result: $respBody")
            return parseRspServerIdentity(result)
        }
    }

    /**
     * GameServer.searchServers：按服务器名搜索在线服务器，用于通过 guid == persistedGameId 找回最新 14 位 gameId。
     */
    fun searchServersByName(sessionId: String, serverName: String, limit: Int = 50): List<SearchServerEntry> {
        val filterJson = JSONObject().apply {
            put("name", serverName)
        }.toString()
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", "GameServer.searchServers")
            put("params", JSONObject().apply {
                put("game", "tunguska")
                put("limit", limit)
                put("filterJson", filterJson)
            })
            put("id", UUID.randomUUID().toString())
        }

        val request = Request.Builder()
            .url(API_URL)
            .header("X-GatewaySession", sessionId)
            .header("X-ClientVersion", CLIENT_VERSION)
            .header("X-DbId", DB_ID)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val respBody = response.body?.string()
                ?: throw Exception("Empty response searching servers")
            val json = JSONObject(respBody)
            if (json.has("error")) {
                val err = json.getJSONObject("error")
                throw GatewayError(err.optInt("code"), err.optString("message"), "GameServer.searchServers")
            }
            val result = json.optJSONObject("result")
                ?: throw Exception("No result: $respBody")
            return parseSearchServersResult(result)
        }
    }

    fun getAdminList(sessionId: String, serverId: String): List<AdminInfo> =
        getAdminAndVipList(sessionId, serverId).admins

    fun getVipList(sessionId: String, serverId: String): List<AdminInfo> =
        getAdminAndVipList(sessionId, serverId).vips

    fun getBanList(sessionId: String, serverId: String): List<AdminInfo> =
        getServerMemberLists(sessionId, serverId).banned

    /** 一次 RSP.getServerDetails 同时解析管理员、VIP、封禁列表与服务器拥有者 PID，减少冗余 RPC。 */
    data class ServerMemberLists(
        val admins: List<AdminInfo>,
        val vips: List<AdminInfo>,
        val banned: List<AdminInfo> = emptyList(),
        val ownerPersonaId: String? = null
    )

    fun getServerMemberLists(sessionId: String, serverId: String): ServerMemberLists =
        getAdminAndVipList(sessionId, serverId)

    fun getAdminAndVipList(sessionId: String, serverId: String): ServerMemberLists {
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", "RSP.getServerDetails")
            put("params", JSONObject().apply {
                put("game", "tunguska")
                put("serverId", serverId)
            })
            put("id", UUID.randomUUID().toString())
        }

        val request = Request.Builder()
            .url(API_URL)
            .header("X-GatewaySession", sessionId)
            .header("X-ClientVersion", CLIENT_VERSION)
            .header("X-DbId", DB_ID)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val respBody = response.body?.string()
                ?: throw Exception("Empty response getting server details")
            val json = JSONObject(respBody)
            if (json.has("error")) {
                val err = json.getJSONObject("error")
                throw GatewayError(err.optInt("code"), err.optString("message"), "RSP.getServerDetails")
            }
            val result = json.optJSONObject("result")
                ?: throw Exception("No result: $respBody")
            return ServerMemberLists(
                admins = parseMemberArray(result.optJSONArray("adminList")),
                vips = parseMemberArray(result.optJSONArray("vipList")),
                banned = parseMemberArray(result.optJSONArray("bannedList")),
                ownerPersonaId = result.optJSONObject("owner")?.let { jsonOptString(it, "personaId") }
            )
        }
    }

    private fun parseMemberArray(arr: org.json.JSONArray?): List<AdminInfo> {
        if (arr == null) return emptyList()
        val list = mutableListOf<AdminInfo>()
        for (i in 0 until arr.length()) {
            val a = arr.getJSONObject(i)
            val personaId = jsonOptString(a, "personaId") ?: continue
            list.add(
                AdminInfo(
                    personaId = personaId,
                    displayName = a.optString("displayName"),
                    avatar = a.optString("avatar")
                )
            )
        }
        return list
    }

    fun addAdmin(sessionId: String, serverId: String, personaId: String): String {
        return rspMemberRpcCall(sessionId, "RSP.addServerAdmin", serverId, "personaId", personaId)
    }

    fun removeAdmin(sessionId: String, serverId: String, personaId: String): String {
        return rspMemberRpcCall(sessionId, "RSP.removeServerAdmin", serverId, "personaId", personaId)
    }

    /** 添加服务器 VIP：EA 网关该接口接收 personaName（玩家名）而非 personaId。 */
    fun addVip(sessionId: String, serverId: String, personaName: String): String {
        return rspMemberRpcCall(sessionId, "RSP.addServerVip", serverId, "personaName", personaName)
    }

    /** 移除服务器 VIP：接收 personaId。 */
    fun removeVip(sessionId: String, serverId: String, personaId: String): String {
        return rspMemberRpcCall(sessionId, "RSP.removeServerVip", serverId, "personaId", personaId)
    }

    /** 添加服务器封禁（BAN 位）：EA 网关该接口接收 personaName（玩家名）。 */
    fun addBan(sessionId: String, serverId: String, personaName: String): String {
        return rspMemberRpcCall(sessionId, "RSP.addServerBan", serverId, "personaName", personaName)
    }

    /** 解除服务器封禁（移除 BAN 位）：接收 personaId。 */
    fun removeBan(sessionId: String, serverId: String, personaId: String): String {
        return rspMemberRpcCall(sessionId, "RSP.removeServerBan", serverId, "personaId", personaId)
    }

    /**
     * 原生 Battlelog Gateway 反查 PID → 玩家名（EA ID）：`RSP.getPersonasByIds`。
     * 直接复用现有 sessionId，无需 Juno token 或 cookie 轮换。
     */
    fun getPersonaDisplayNameById(sessionId: String, personaId: String): String {
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", "RSP.getPersonasByIds")
            put("params", JSONObject().apply {
                put("game", "tunguska")
                put("personaIds", org.json.JSONArray().put(personaId))
            })
            put("id", UUID.randomUUID().toString())
        }

        val request = Request.Builder()
            .url(API_URL)
            .header("X-GatewaySession", sessionId)
            .header("X-ClientVersion", CLIENT_VERSION)
            .header("X-DbId", DB_ID)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val respBody = response.body?.string()
                ?: throw Exception("Empty response from RSP.getPersonasByIds")
            val json = JSONObject(respBody)
            if (json.has("error")) {
                val err = json.getJSONObject("error")
                throw GatewayError(err.optInt("code"), err.optString("message"), "RSP.getPersonasByIds")
            }
            val result = json.optJSONObject("result")
                ?: throw PersonaNotFoundException("未找到 PID $personaId 对应的玩家")
            return parseRspPersonasByIds(result, personaId)
        }
    }

    private fun rspMemberRpcCall(
        sessionId: String,
        method: String,
        serverId: String,
        targetKey: String,
        targetValue: String
    ): String {
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", method)
            put("params", JSONObject().apply {
                put("game", "tunguska")
                put("serverId", serverId)
                put(targetKey, targetValue)
            })
            put("id", UUID.randomUUID().toString())
        }

        val request = Request.Builder()
            .url(API_URL)
            .header("X-GatewaySession", sessionId)
            .header("X-ClientVersion", CLIENT_VERSION)
            .header("X-DbId", DB_ID)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val respBody = response.body?.string()
                ?: throw Exception("Empty response from $method")
            val json = JSONObject(respBody)
            if (json.has("error")) {
                val error = json.getJSONObject("error")
                val rawMsg = error.optString("message", respBody)
                val friendly = when {
                    rawMsg.contains("RspErrServerVipMax") -> "服务器 VIP 已满"
                    rawMsg.contains("RspErrServerAdminMax") -> "服务器管理员已满"
                    rawMsg.contains("RspErrServerBanMax") -> "服务器封禁名单已满"
                    else -> "API error: $rawMsg"
                }
                throw Exception(friendly)
            }
            return json.optJSONObject("result")?.toString() ?: "success"
        }
    }

    /** gametools 兜底查 PID：EA 原生查询（[resolvePlayerNameByEAID]）失败时使用。 */
    fun resolvePlayerNameGametools(playerName: String): String {
        val url = "https://api.gametools.network/bf1/player/?name=$playerName"
        val request = Request.Builder().url(url).build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string()
                ?: throw Exception("Empty response resolving player name")
            val json = JSONObject(body)
            val id = jsonOptString(json, "id")
                ?: throw Exception("Player not found: $playerName")
            return id
        }
    }

    /** gametools 兜底反查 PID → 玩家名（EA ID）。 */
    fun resolvePersonaIdGametools(personaId: String): String {
        val url = "https://api.gametools.network/bf1/player/".toHttpUrl()
            .newBuilder()
            .addQueryParameter("playerid", personaId)
            .build()
        val request = Request.Builder().url(url).build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string()
                ?: throw Exception("Empty response resolving personaId")
            if (!response.isSuccessful) {
                throw PersonaNotFoundException("未找到 PID $personaId 对应的玩家")
            }
            val json = JSONObject(body)
            val name = jsonOptString(json, "userName")?.trim()
            if (name.isNullOrEmpty()) {
                throw PersonaNotFoundException("未找到 PID $personaId 对应的玩家")
            }
            return name
        }
    }

    fun getWelcomeMessage(sessionId: String): String? {
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", "Onboarding.welcomeMessage")
            put("params", JSONObject().apply {
                put("game", "tunguska")
                put("minutesToUTC", "-480")
            })
            put("id", UUID.randomUUID().toString())
        }

        val request = Request.Builder()
            .url(API_URL)
            .header("X-GatewaySession", sessionId)
            .header("X-ClientVersion", CLIENT_VERSION)
            .header("X-DbId", DB_ID)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val respBody = response.body?.string() ?: return null
                val json = JSONObject(respBody)
                val result = json.optJSONObject("result") ?: return null
                result.optString("firstMessage").takeIf { it.isNotEmpty() }
            }
        } catch (e: Exception) {
            null
        }
    }
}

/** EA gateway personas 请求是否因 ORIGIN token scope 不足而 403。 */
internal fun isInsufficientScope(code: Int, body: String): Boolean =
    code == 403 && body.contains("insufficient_scope")
