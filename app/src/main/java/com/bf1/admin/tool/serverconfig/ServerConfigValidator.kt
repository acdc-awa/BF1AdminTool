package com.bf1.admin.tool.serverconfig

/**
 * 服务器配置提交前纯 JVM 校验器与全量 RSP.updateServer payload 构造器。
 */
object ServerConfigValidator {
    const val MAX_NAME_BYTES = 63
    const val MAX_DESC_CHARS = 255
    const val MAX_DESC_BYTES = 511
    const val INTERNAL_UPDATE_MESSAGE = "update from AndroidTool"

    fun utf8ByteLength(text: String): Int = text.toByteArray(Charsets.UTF_8).size

    /**
     * 服务器名称校验：
     * - 未修改原有名称且非空时直接放行；
     * - 否则仅允许英文、数字与 ASCII 可打印符号（0x20..0x7E），且 UTF-8 长度 <= 63 字节。
     */
    fun validateName(name: String, originalName: String): String? {
        if (name.isEmpty()) return "服务器名称不能为空"
        if (name == originalName) return null
        val badChar = name.firstOrNull { it.code !in 0x20..0x7E }
        if (badChar != null) return "名称仅限英文、数字及符号"
        if (utf8ByteLength(name) > MAX_NAME_BYTES) return "名称长度不能超过 $MAX_NAME_BYTES"
        return null
    }

    /** 简介校验（以简转繁后的文本为准）：字符数 <= 255 且 UTF-8 字节数 <= 511。 */
    fun validateDescription(rawDescription: String): String? {
        val converted = SimpleToTraditionalConverter.convert(rawDescription)
        if (converted.length > MAX_DESC_CHARS) return "简介不能超过 $MAX_DESC_CHARS 字"
        if (utf8ByteLength(converted) > MAX_DESC_BYTES) return "简介字节数不能超过 $MAX_DESC_BYTES B"
        return null
    }

    /**
     * 地图轮换校验：仅校验非空，不再拦截非矩阵组合。
     * 行动服从 RSP.getServerDetails 拉取的图池可能包含普通地图 + AA0，需允许原样保留/排序/删除；
     * 矩阵限制统一由手动添加选择器（Bf1Catalog.allowedModesForMap）在入口层约束。
     */
    fun validateRotation(rotation: List<RotationItem>): String? {
        if (rotation.isEmpty()) return "请至少添加一张地图"
        return null
    }

    /** 构造全量 RSP.updateServer 请求体（mapRotation.id 与 serverSettings.mapRotationId 保持一致）。 */
    fun buildUpdatePayload(
        serverId: String,
        rotationId: String,
        rotationMod: String,
        rotationName: String,
        rotationDescription: String,
        rotationType: String,
        name: String,
        rawDescription: String,
        password: String,
        rotation: List<RotationItem>,
        customSettings: CustomGameSettings
    ): Map<String, Any?> {
        val effectiveRotationId = rotationId.ifBlank { "100" }
        val convertedDescription = SimpleToTraditionalConverter.convert(rawDescription)
        val mapsPayload = rotation.map { item ->
            mapOf(
                "gameMode" to item.gameMode.uppercase(),
                "mapName" to Bf1Catalog.canonicalMapCode(item.mapCode)
            )
        }
        return mapOf(
            "deviceIdMap" to mapOf("machash" to "1"),
            "serverId" to serverId,
            "bannerSettings" to mapOf(
                "bannerUrl" to "",
                "clearBanner" to true
            ),
            "mapRotation" to mapOf(
                "id" to effectiveRotationId,
                "name" to rotationName.ifBlank { "0" },
                "description" to rotationDescription,
                "mod" to rotationMod.ifBlank { "32" },
                "rotationType" to rotationType,
                "maps" to mapsPayload
            ),
            "serverSettings" to mapOf(
                "name" to name,
                "description" to convertedDescription,
                "message" to INTERNAL_UPDATE_MESSAGE,
                "password" to password,
                "bannerUrl" to "",
                "mapRotationId" to effectiveRotationId,
                "customGameSettings" to customSettings.toJsonString()
            )
        )
    }

    /** 识别 EA 已废弃的 updateServerBanner HTTP 500 伪报错噪音。 */
    fun isBannerNoiseMessage(rawMessage: String): Boolean =
        rawMessage.contains("updateServerBanner", ignoreCase = true) ||
            rawMessage.contains("ERR_AUTHORIZATION_REQUIRED", ignoreCase = true)
}
