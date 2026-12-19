package com.bf1.admin.tool.ui.cardtool

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bf1.admin.tool.BF1AdminApp
import com.bf1.admin.tool.cardtool.CardToolConfig
import com.bf1.admin.tool.cardtool.CardToolService
import com.bf1.admin.tool.data.local.entity.AccountEntity
import com.bf1.admin.tool.data.local.entity.ServerEntity
import com.bf1.admin.tool.data.remote.EAApiService
import com.bf1.admin.tool.data.repository.ServerRefreshResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 卡服页 ViewModel。
 *
 * activeAccount / activeServer 由 Room 数据流派生，设置页切换账号/服务器、
 * 添加/删除服务器、回填 gameId 后这里自动同步，无需手动维护状态。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CardToolViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as BF1AdminApp
    private val accountRepo = app.accountRepository
    private val serverRepo = app.serverRepository
    private val serverRefreshService = app.serverRefreshService
    private val service = CardToolService(app.credentialManager, app.cardToolApiService)

    val accounts: StateFlow<List<AccountEntity>> = accountRepo.allAccounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeAccount: StateFlow<AccountEntity?> = accounts
        .map { list -> list.firstOrNull { it.isActive } ?: list.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val servers: StateFlow<List<ServerEntity>> = activeAccount.filterNotNull()
        .flatMapLatest { serverRepo.getServersByOwner(it.personaId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeServer: StateFlow<ServerEntity?> = servers
        .map { list -> list.firstOrNull { it.isActive } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // ── 运行状态 ──

    data class LogLine(val text: String, val isError: Boolean = false, val timestamp: Long = System.currentTimeMillis())

    /** 最近一次执行结果（Finished 事件），用于日志卡顶部的高亮摘要条。 */
    data class ResultSummary(val success: Boolean, val message: String)

    private val _logs = MutableStateFlow<List<LogLine>>(emptyList())
    val logs: StateFlow<List<LogLine>> = _logs.asStateFlow()

    private val _lastResult = MutableStateFlow<ResultSummary?>(null)
    val lastResult: StateFlow<ResultSummary?> = _lastResult.asStateFlow()

    private val _phase = MutableStateFlow<String?>(null)
    val phase: StateFlow<String?> = _phase.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _message = MutableSharedFlow<String>()
    val message: SharedFlow<String> = _message.asSharedFlow()

    private var runJob: Job? = null

    fun switchServer(server: ServerEntity) {
        val account = activeAccount.value ?: return
        viewModelScope.launch {
            serverRepo.switchActive(account.personaId, server.id)
        }
    }

    /** 只读诊断：先严格校准最新 gameId，再登录 + 查询，不改服务器。 */
    fun startDiagnostic(config: CardToolConfig) = startWithCalibration(config, "诊断中") { calibrated, emit ->
        service.runDiagnostic(calibrated, emit)
    }

    /** 完整卡服流程（写操作）：先严格校准最新 gameId，再执行卡服。 */
    fun startCard(config: CardToolConfig) = startWithCalibration(config, "准备中") { calibrated, emit ->
        service.run(calibrated, emit)
    }

    /** 手动锚定：先严格校准最新 gameId，再 Blaze 直连进服占位并锚定一次。 */
    fun startManualAnchor(config: CardToolConfig) = startWithCalibration(config, "手动锚定") { calibrated, emit ->
        service.anchorNow(calibrated, emit)
    }

    private fun startWithCalibration(
        config: CardToolConfig,
        nextPhase: String,
        action: suspend (CardToolConfig, (CardToolService.Event) -> Unit) -> Unit
    ) {
        if (_isRunning.value) return
        val server = activeServer.value
        _logs.value = emptyList()
        _lastResult.value = null
        _phase.value = "校准服务器"
        _isRunning.value = true
        app.isCardToolRunning.value = true
        runJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val onEvent: (CardToolService.Event) -> Unit = { event ->
                    when (event) {
                        is CardToolService.Event.Log -> {
                            appendLog(LogLine(event.message, event.isError))
                        }
                        is CardToolService.Event.Phase -> _phase.value = event.phase
                        is CardToolService.Event.Finished -> {
                            _isRunning.value = false
                            app.isCardToolRunning.value = false
                            _phase.value = null
                            appendLog(
                                LogLine(
                                    if (event.success) "完成: ${event.message}" else "失败: ${event.message}",
                                    isError = !event.success
                                )
                            )
                            _lastResult.value = ResultSummary(event.success, event.message)
                            _message.tryEmit(event.message)
                        }
                    }
                }

                if (server == null) {
                    onEvent(CardToolService.Event.Finished(false, "未选择目标服务器，请先在设置中选择服务器"))
                    return@launch
                }

                if (config.debugLogs) {
                    onEvent(CardToolService.Event.Log("正在校准服务器信息（GameID / GUID）..."))
                }
                val calibration = try {
                    serverRefreshService.calibrateForCardTool(server)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: EAApiService.CredentialsExpiredException) {
                    onEvent(CardToolService.Event.Finished(false, "校准失败：EA 凭证已过期，请重新登录"))
                    return@launch
                } catch (e: Exception) {
                    onEvent(CardToolService.Event.Finished(false, "校准失败：${e.message ?: "未知错误"}"))
                    return@launch
                }

                when (calibration) {
                    is ServerRefreshResult.Failed -> {
                        onEvent(CardToolService.Event.Finished(false, "校准服务器失败：${calibration.reason}"))
                        return@launch
                    }
                    is ServerRefreshResult.Success -> {
                        val latest = calibration.server
                        val latestGameId = latest.gameId.orEmpty()
                        if (calibration.gameIdChanged) {
                            onEvent(
                                CardToolService.Event.Log(
                                    "GameID 已更新：${server.gameId ?: "无"} → $latestGameId"
                                )
                            )
                        }
                        if (calibration.serverIdChanged) {
                            onEvent(
                                CardToolService.Event.Log(
                                    "ServerID 已更新：${server.serverId} → ${latest.serverId}"
                                )
                            )
                        }
                        if (calibration.nameChanged) {
                            onEvent(CardToolService.Event.Log("服务器名称已更新：${latest.serverName}"))
                        }
                        if (config.debugLogs && !calibration.gameIdChanged && !calibration.serverIdChanged && !calibration.nameChanged) {
                            onEvent(CardToolService.Event.Log("校准通过：${latest.serverName} (GameID=$latestGameId)"))
                        }
                        onEvent(CardToolService.Event.Phase(nextPhase))
                        action(config.copy(gameId = latestGameId), onEvent)
                    }
                }
            } finally {
                _isRunning.value = false
                app.isCardToolRunning.value = false
            }
        }
    }

    fun stop() {
        runJob?.cancel()
        runJob = null
        if (_isRunning.value) {
            _isRunning.value = false
            app.isCardToolRunning.value = false
            _phase.value = null
            appendLog(LogLine("已停止", isError = true))
        }
    }

    /** 追加日志并限制最大保留条数，避免长时挂机卡服导致列表无限增长。 */
    private fun appendLog(line: LogLine) {
        val next = _logs.value + line
        _logs.value = if (next.size > MAX_LOG_LINES) next.takeLast(MAX_LOG_LINES) else next
    }

    /** 清空日志（运行中允许，不影响任务）。 */
    fun clearLogs() {
        _logs.value = emptyList()
    }

    override fun onCleared() {
        runJob?.cancel()
        if (_isRunning.value) app.isCardToolRunning.value = false
        super.onCleared()
    }

    companion object {
        private const val MAX_LOG_LINES = 800
    }
}
