package com.bf1.admin.tool.data.remote

import com.bf1.admin.tool.cardtool.RspAdmin
import com.bf1.admin.tool.cardtool.RspServerSettings
import com.bf1.admin.tool.serverconfig.Bf1Catalog
import com.bf1.admin.tool.serverconfig.RotationItem
import org.json.JSONObject

/** RSP.getServerDetails 完整编辑态快照（含密码、customGameSettings、地图轮换元数据）。 */
data class RspServerFullDetails(
    val serverId: String,
    val persistedGameId: String,
    val serverSettings: RspServerSettings,
    val rotationId: String,
    val rotationName: String,
    val rotationDescription: String,
    val rotationMod: String,
    val rotationType: String,
    val maps: List<RotationItem>,
    val adminList: List<RspAdmin>
)

/** 纯 JVM 解析 RSP.getServerDetails 的 result 节点。 */
internal fun parseRspServerFullDetails(result: JSONObject): RspServerFullDetails {
    val server = result.optJSONObject("server") ?: JSONObject()
    val settings = result.optJSONObject("serverSettings") ?: JSONObject()
    val currentRotId = settings.optString("mapRotationId").ifBlank { "100" }

    val rotations = result.optJSONArray("mapRotations")
    var chosenRot: JSONObject? = null
    if (rotations != null && rotations.length() > 0) {
        for (i in 0 until rotations.length()) {
            val r = rotations.optJSONObject(i) ?: continue
            val rid = r.optString("mapRotationId").ifBlank { r.optString("id") }
            if (rid == currentRotId) {
                chosenRot = r
                break
            }
        }
        if (chosenRot == null) {
            chosenRot = rotations.optJSONObject(0)
        }
    }

    val maps = mutableListOf<RotationItem>()
    val rawMaps = chosenRot?.optJSONArray("maps")
    if (rawMaps != null) {
        for (i in 0 until rawMaps.length()) {
            val m = rawMaps.optJSONObject(i) ?: continue
            val mapName = m.optString("mapName").trim()
            val gameMode = m.optString("gameMode").trim()
            if (mapName.isNotEmpty() && gameMode.isNotEmpty()) {
                maps.add(
                    RotationItem(
                        mapCode = Bf1Catalog.canonicalMapCode(mapName),
                        gameMode = gameMode.uppercase()
                    )
                )
            }
        }
    }

    val admins = mutableListOf<RspAdmin>()
    val rawAdmins = result.optJSONArray("adminList")
    if (rawAdmins != null) {
        for (i in 0 until rawAdmins.length()) {
            val a = rawAdmins.optJSONObject(i) ?: continue
            val pid = jsonOptString(a, "personaId").orEmpty()
            if (pid.isNotEmpty()) {
                admins.add(RspAdmin(personaId = pid, displayName = a.optString("displayName")))
            }
        }
    }

    val effectiveRotId = chosenRot?.let {
        it.optString("mapRotationId").ifBlank { it.optString("id") }
    }.orEmpty().ifBlank { currentRotId }

    return RspServerFullDetails(
        serverId = server.optString("serverId"),
        persistedGameId = server.optString("persistedGameId"),
        serverSettings = RspServerSettings(
            name = settings.optString("name"),
            description = settings.optString("description"),
            message = settings.optString("message"),
            password = settings.optString("password"),
            mapRotationId = effectiveRotId,
            bannerUrl = settings.optString("bannerUrl"),
            customGameSettings = settings.optString("customGameSettings", "").takeIf { it.isNotEmpty() }
        ),
        rotationId = effectiveRotId,
        rotationName = chosenRot?.optString("name").orEmpty().ifBlank { "0" },
        rotationDescription = chosenRot?.optString("description").orEmpty(),
        rotationMod = chosenRot?.optString("mod").orEmpty().ifBlank { "32" },
        rotationType = chosenRot?.optString("rotationType").orEmpty(),
        maps = maps,
        adminList = admins
    )
}
