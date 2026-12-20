package com.bf1.admin.tool.ui.quickmap

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bf1.admin.tool.BF1AdminApp
import com.bf1.admin.tool.data.local.entity.ServerEntity
import com.bf1.admin.tool.serverconfig.QuickMapSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class QuickMapUiState {
    object Loading : QuickMapUiState()
    object NoServer : QuickMapUiState()
    data class Ready(val snapshot: QuickMapSnapshot) : QuickMapUiState()
    data class Error(val message: String) : QuickMapUiState()
}

/**
 * 「快速切图」二级页 ViewModel：拉取服务器轮换列表 + 当前地图高亮，并执行 RSP.chooseLevel。
 */
class QuickMapViewModel(application: Application) : AndroidViewModel(application) {
    private val service = (application as BF1AdminApp).serverConfigService

    private val _uiState = MutableStateFlow<QuickMapUiState>(QuickMapUiState.Loading)
    val uiState: StateFlow<QuickMapUiState> = _uiState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private var lastLoadedServerId: String? = null

    fun load(server: ServerEntity?, forceRefresh: Boolean = false) {
        if (server == null) {
            lastLoadedServerId = null
            _uiState.value = QuickMapUiState.NoServer
            return
        }
        if (!forceRefresh && lastLoadedServerId == server.serverId && _uiState.value is QuickMapUiState.Ready) {
            return
        }
        viewModelScope.launch {
            if (_uiState.value !is QuickMapUiState.Ready || lastLoadedServerId != server.serverId) {
                _uiState.value = QuickMapUiState.Loading
            }
            _isRefreshing.value = true
            try {
                val snapshot = service.loadQuickMapSnapshot(server)
                lastLoadedServerId = server.serverId
                _uiState.value = QuickMapUiState.Ready(snapshot)
            } catch (e: Exception) {
                if (_uiState.value !is QuickMapUiState.Ready) {
                    _uiState.value = QuickMapUiState.Error(e.message ?: "加载地图轮换失败")
                }
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    /**
     * 触发切图并立刻给出 Toast 反馈（「已尝试切换到 XXX」）；
     * 不阻塞界面，延时 2 秒后静默刷新当前高亮地图。
     */
    fun switchTo(
        server: ServerEntity,
        levelIndex: Int,
        mapDisplayName: String,
        onToast: (String) -> Unit
    ) {
        val current = (_uiState.value as? QuickMapUiState.Ready)?.snapshot ?: return
        onToast("已尝试切换到 $mapDisplayName")
        viewModelScope.launch {
            try {
                service.switchMapLevel(current.persistedGameId, levelIndex)
                // 切图命令已发出，先乐观更新高亮，随后静默回查真实状态
                _uiState.value = QuickMapUiState.Ready(current.copy(currentIndex = levelIndex))
                delay(2_000L)
                runCatching {
                    val refreshed = service.loadQuickMapSnapshot(server)
                    if (lastLoadedServerId == server.serverId) {
                        _uiState.value = QuickMapUiState.Ready(refreshed)
                    }
                }
            } catch (e: Exception) {
                onToast("切图失败：${e.message ?: "请稍后重试"}")
            }
        }
    }
}
