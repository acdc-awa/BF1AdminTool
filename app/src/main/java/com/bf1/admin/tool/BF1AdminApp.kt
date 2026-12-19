package com.bf1.admin.tool

import android.app.Application
import com.bf1.admin.tool.data.local.AppDatabase
import com.bf1.admin.tool.data.remote.CardToolApiService
import com.bf1.admin.tool.data.remote.EAApiService
import com.bf1.admin.tool.data.repository.AccountRepository
import com.bf1.admin.tool.data.repository.AdminRepository
import com.bf1.admin.tool.data.repository.ServerRefreshService
import com.bf1.admin.tool.data.repository.ServerRepository
import com.bf1.admin.tool.data.session.CredentialManager
import com.bf1.admin.tool.data.session.SessionRefreshScheduler
import com.bf1.admin.tool.serverconfig.ServerConfigService
import kotlinx.coroutines.flow.MutableStateFlow

class BF1AdminApp : Application() {
    /** 跨页面共享的卡行动运行态标记：用于锁定顶栏上下文切换与拦截服务器配置更新。 */
    val isCardToolRunning: MutableStateFlow<Boolean> = MutableStateFlow(false)

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(this)
    }

    val accountRepository: AccountRepository by lazy {
        AccountRepository(database.accountDao(), this)
    }

    val serverRepository: ServerRepository by lazy {
        ServerRepository(database.serverDao())
    }

    /** 共享网络层实例：单一 okhttp 连接池；所有兑换经同一组底层 API。 */
    val eaApiService: EAApiService by lazy { EAApiService() }

    val cardToolApiService: CardToolApiService by lazy { CardToolApiService() }

    val adminRepository: AdminRepository by lazy {
        AdminRepository(eaApiService)
    }

    /** 单一凭证生产者：所有 remid/sid 兑换与轮换落库的唯一入口。 */
    val credentialManager: CredentialManager by lazy {
        CredentialManager(
            context = this,
            accountRepository = accountRepository,
            sessionCacheDao = database.sessionCacheDao(),
            eaApi = eaApiService,
            cardToolApi = cardToolApiService
        )
    }

    /** 服务器元数据按需刷新服务（serverId → 最新服名 & gameId）。 */
    val serverRefreshService: ServerRefreshService by lazy {
        ServerRefreshService.create(
            context = this,
            serverRepository = serverRepository,
            credentialManager = credentialManager,
            eaApiService = eaApiService
        )
    }

    /** 服务器配置更新与实时状态服务（RSP.updateServer + 静默行动服保活）。 */
    val serverConfigService: ServerConfigService by lazy {
        ServerConfigService(
            credentialManager = credentialManager,
            cardToolApi = cardToolApiService,
            serverRepository = serverRepository,
            serverRefreshService = serverRefreshService,
            isCardToolRunning = isCardToolRunning
        )
    }

    override fun onCreate() {
        super.onCreate()
        SessionRefreshScheduler.schedule(this)
    }
}
