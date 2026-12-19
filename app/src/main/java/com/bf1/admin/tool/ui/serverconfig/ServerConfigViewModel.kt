package com.bf1.admin.tool.ui.serverconfig

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bf1.admin.tool.BF1AdminApp
import com.bf1.admin.tool.data.local.entity.ServerEntity
import com.bf1.admin.tool.serverconfig.CustomGameSettings
import com.bf1.admin.tool.serverconfig.LoadedServerConfig
import com.bf1.admin.tool.serverconfig.RotationItem
import com.bf1.admin.tool.serverconfig.RuleToggleGroup
import com.bf1.admin.tool.serverconfig.ScaleGroupDef
import com.bf1.admin.tool.serverconfig.ServerConfigDraft
import com.bf1.admin.tool.serverconfig.ServerConfigValidator
import com.bf1.admin.tool.serverconfig.UpdateServerResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 「服务器配置」二级页 ViewModel：
 * 持有从 RSP.getServerDetails 拉取的权威快照 [original] 与编辑态草稿 [draft]，
 * 负责校验、恢复官方默认规则、重置为服务器当前配置，以及静默提交更新。
 */
class ServerConfigViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BF1AdminApp
    private val service = app.serverConfigService

    val isCardToolRunning: StateFlow<Boolean> = app.isCardToolRunning.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isUpdating = MutableStateFlow(false)
    val isUpdating: StateFlow<Boolean> = _isUpdating.asStateFlow()

    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    private val _original = MutableStateFlow<LoadedServerConfig?>(null)
    val original: StateFlow<LoadedServerConfig?> = _original.asStateFlow()

    private val _draft = MutableStateFlow<ServerConfigDraft?>(null)
    val draft: StateFlow<ServerConfigDraft?> = _draft.asStateFlow()

    private val _message = MutableSharedFlow<String>()
    val message: SharedFlow<String> = _message.asSharedFlow()

    // 临时诊断：更新失败时弹出可复制的完整错误日志（排查完毕后移除）
    private val _errorDebugDialog = MutableStateFlow<Pair<String, String>?>(null)
    val errorDebugDialog: StateFlow<Pair<String, String>?> = _errorDebugDialog.asStateFlow()

    fun dismissErrorDebugDialog() {
        _errorDebugDialog.value = null
    }

    private var loadedForServerId: Long? = null

    fun loadIfNeeded(server: ServerEntity?) {
        if (server == null) {
            _original.value = null
            _draft.value = null
            _loadError.value = "未选择服务器"
            loadedForServerId = null
            return
        }
        if (loadedForServerId == server.id && _original.value != null) return
        load(server)
    }

    fun load(server: ServerEntity?) {
        if (server == null || _isLoading.value) return
        viewModelScope.launch {
            _isLoading.value = true
            _loadError.value = null
            try {
                val loaded = service.loadEditableConfig(server)
                _original.value = loaded
                _draft.value = ServerConfigDraft.fromLoaded(loaded)
                loadedForServerId = server.id
            } catch (e: Exception) {
                _loadError.value = e.message ?: "无法读取服务器配置"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun updateName(value: String) {
        _draft.value = _draft.value?.copy(name = value)
    }

    fun updateDescription(value: String) {
        _draft.value = _draft.value?.copy(description = value)
    }

    fun updatePassword(value: String) {
        _draft.value = _draft.value?.copy(password = value)
    }

    fun appendMapMode(mapCode: String, gameMode: String) {
        val cur = _draft.value ?: return
        _draft.value = cur.copy(rotation = cur.rotation + RotationItem(mapCode, gameMode))
    }

    fun moveMapUp(index: Int) {
        val cur = _draft.value ?: return
        if (index <= 0 || index >= cur.rotation.size) return
        val next = cur.rotation.toMutableList()
        val tmp = next[index - 1]
        next[index - 1] = next[index]
        next[index] = tmp
        _draft.value = cur.copy(rotation = next)
    }

    fun moveMapDown(index: Int) {
        val cur = _draft.value ?: return
        if (index < 0 || index >= cur.rotation.lastIndex) return
        val next = cur.rotation.toMutableList()
        val tmp = next[index + 1]
        next[index + 1] = next[index]
        next[index] = tmp
        _draft.value = cur.copy(rotation = next)
    }

    fun removeMapAt(index: Int) {
        val cur = _draft.value ?: return
        if (index < 0 || index >= cur.rotation.size) return
        val next = cur.rotation.toMutableList().apply { removeAt(index) }
        _draft.value = cur.copy(rotation = next)
    }

    fun toggleRule(group: RuleToggleGroup, key: String, enabled: Boolean) {
        val cur = _draft.value ?: return
        _draft.value = cur.copy(customSettings = cur.customSettings.withToggle(group, key, enabled))
    }

    fun selectScale(group: ScaleGroupDef, optionKey: String) {
        val cur = _draft.value ?: return
        _draft.value = cur.copy(customSettings = cur.customSettings.withScaleSelected(group, optionKey))
    }

    /** 恢复官方默认规则（仅重置自定义规则，不动名称/简介/图池/密码）。 */
    fun resetToOfficialDefaults() {
        val cur = _draft.value ?: return
        _draft.value = cur.copy(customSettings = CustomGameSettings.officialDefault())
        viewModelScope.launch { _message.emit("已恢复官方默认规则（尚未提交）") }
    }

    /** 重置为服务器当前配置（撤销全部未保存改动）。 */
    fun resetDraftToOriginal() {
        val orig = _original.value ?: return
        _draft.value = ServerConfigDraft.fromLoaded(orig)
        viewModelScope.launch { _message.emit("已重置为服务器当前配置") }
    }

    /** 返回提交前校验错误（null 表示通过）。 */
    fun validateBeforeConfirm(): String? {
        if (isCardToolRunning.value) return "卡行动正在运行中，请先停止任务后再更新服务器。"
        val orig = _original.value ?: return "配置尚未加载完成"
        val cur = _draft.value ?: return "配置尚未加载完成"
        ServerConfigValidator.validateName(cur.name, orig.name)?.let { return it }
        ServerConfigValidator.validateDescription(cur.description)?.let { return it }
        ServerConfigValidator.validateRotation(cur.rotation)?.let { return it }
        return null
    }

    fun submitUpdate(server: ServerEntity) {
        if (_isUpdating.value) return
        val orig = _original.value ?: return
        val cur = _draft.value ?: return
        viewModelScope.launch {
            _isUpdating.value = true
            try {
                when (val result = service.submitUpdate(server, orig, cur)) {
                    is UpdateServerResult.Success -> {
                        val updatedLoaded = orig.copy(
                            name = cur.name,
                            description = cur.description,
                            password = cur.password,
                            rotation = cur.rotation,
                            customSettings = cur.customSettings
                        )
                        _original.value = updatedLoaded
                        _draft.value = ServerConfigDraft.fromLoaded(updatedLoaded)
                        _message.emit("服务器配置已更新")
                        // 临时诊断：成功时也弹出调试日志，方便查看假人占位与更新前后模式变化
                        result.debugLog?.let {
                            _errorDebugDialog.value = "更新完成（临时调试日志）" to it
                        }
                    }
                    is UpdateServerResult.Error -> {
                        _errorDebugDialog.value = result.message to (result.debugLog ?: result.message)
                    }
                }
            } finally {
                _isUpdating.value = false
            }
        }
    }
}
