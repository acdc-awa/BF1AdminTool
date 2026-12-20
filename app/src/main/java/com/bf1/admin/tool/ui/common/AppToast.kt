package com.bf1.admin.tool.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicLong

/** 全局统一提示语义类型。 */
enum class AppToastType {
    INFO,
    SUCCESS,
    ERROR
}

data class AppToastData(
    val id: Long,
    val message: String,
    val type: AppToastType,
    val durationMs: Long
)

@Stable
class AppToastState {
    private val idGen = AtomicLong(0L)
    var current by mutableStateOf<AppToastData?>(null)
        private set

    fun show(
        message: String,
        type: AppToastType = inferToastType(message),
        durationMs: Long = inferDurationMs(message)
    ) {
        val text = message.trim()
        if (text.isEmpty()) return
        current = AppToastData(
            id = idGen.incrementAndGet(),
            message = text,
            type = type,
            durationMs = durationMs
        )
    }

    fun dismiss() {
        current = null
    }

    companion object {
        internal fun inferToastType(message: String): AppToastType {
            val lower = message.lowercase()
            return when {
                message.contains("失败") ||
                    message.contains("错误") ||
                    message.contains("无法") ||
                    message.contains("过期") ||
                    message.contains("仅服务器拥有者") ||
                    message.contains("无效") ||
                    message.contains("已满") ||
                    lower.contains("error") ||
                    lower.contains("failed") -> AppToastType.ERROR

                message.contains("成功") ||
                    message.contains("已复制") ||
                    message.contains("已更新") ||
                    message.contains("已添加") ||
                    message.contains("已解封") ||
                    message.contains("已切换") ||
                    message.contains("已尝试切换") ||
                    message.contains("已重开") ||
                    message.contains("已刷新") ||
                    message.contains("最新") -> AppToastType.SUCCESS

                else -> AppToastType.INFO
            }
        }

        internal fun inferDurationMs(message: String): Long {
            val lines = message.count { it == '\n' } + 1
            return when {
                lines >= 3 || message.length > 48 -> 3800L
                lines == 2 || message.length > 26 -> 3000L
                else -> 2400L
            }
        }
    }
}

val LocalAppToast = staticCompositionLocalOf<AppToastState> {
    error("LocalAppToast not provided")
}

@Composable
fun rememberAppToastState(): AppToastState = remember { AppToastState() }

/**
 * 全局顶部悬浮 Toast 宿主：
 * 使用非聚焦 Popup 渲染在 TopAppBar 正下方、内容区顶部（不遮挡顶栏、底栏与键盘），
 * 且在 AlertDialog 弹出时仍可清晰可见。
 */
@Composable
fun AppToastHost(state: AppToastState) {
    val active = state.current
    var rendered by remember { mutableStateOf<AppToastData?>(null) }
    var visibleState by remember { mutableStateOf(MutableTransitionState(false)) }

    LaunchedEffect(active?.id) {
        if (active != null) {
            rendered = active
            val nextState = MutableTransitionState(false)
            visibleState = nextState
            // 保持 currentState = false 初始态，下一刻切 targetState = true 确保首帧完整播放弹出动画
            withFrameNanos { }
            nextState.targetState = true
            delay(active.durationMs)
            nextState.targetState = false
            delay(240)
            if (state.current?.id == active.id) {
                state.dismiss()
            }
        } else {
            visibleState.targetState = false
            delay(240)
            if (state.current == null) {
                rendered = null
            }
        }
    }

    val data = rendered ?: return
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val accentColor = when (data.type) {
        AppToastType.SUCCESS -> if (isDark) Color(0xFF6DD58C) else Color(0xFF1E7E45)
        AppToastType.ERROR -> MaterialTheme.colorScheme.error
        AppToastType.INFO -> MaterialTheme.colorScheme.primary
    }
    val iconContainerColor = accentColor.copy(alpha = if (isDark) 0.18f else 0.12f)
    val icon = when (data.type) {
        AppToastType.SUCCESS -> Icons.Default.CheckCircle
        AppToastType.ERROR -> Icons.Default.ErrorOutline
        AppToastType.INFO -> Icons.Default.Info
    }
    val containerColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.98f)
    }
    val borderColor = when (data.type) {
        AppToastType.ERROR -> accentColor.copy(alpha = 0.45f)
        AppToastType.SUCCESS -> accentColor.copy(alpha = 0.35f)
        AppToastType.INFO -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }

    // 在宿主窗口内读取状态栏高度，叠加标准 TopAppBar(64dp) + 内容区顶部留白(8dp)
    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    val topBarAndGapPx = with(density) { (64.dp + 8.dp).toPx().roundToInt() }

    Popup(
        alignment = Alignment.TopCenter,
        offset = IntOffset(0, statusBarTopPx + topBarAndGapPx),
        properties = PopupProperties(
            focusable = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            clippingEnabled = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedVisibility(
                visibleState = visibleState,
                enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                    slideInVertically(animationSpec = tween(260, easing = FastOutSlowInEasing)) { -it / 2 } +
                    scaleIn(initialScale = 0.92f, animationSpec = tween(240, easing = FastOutSlowInEasing)),
                exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                    slideOutVertically(animationSpec = tween(200, easing = FastOutSlowInEasing)) { -it / 2 } +
                    scaleOut(targetScale = 0.94f, animationSpec = tween(180, easing = FastOutSlowInEasing))
            ) {
                Surface(
                    modifier = Modifier
                        .widthIn(min = 120.dp, max = 340.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { state.dismiss() },
                    shape = RoundedCornerShape(18.dp),
                    color = containerColor,
                    border = BorderStroke(1.dp, borderColor),
                    shadowElevation = 8.dp,
                    tonalElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = iconContainerColor,
                            modifier = Modifier.size(26.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = data.message,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
