package com.bf1.admin.tool.data.remote

import org.json.JSONObject

/** 查询的 EAID 无对应 persona（含响应结构异常导致的取不到 ID）。 */
class PersonaNotFoundException(message: String) : Exception(message)

/**
 * gateway.ea.com/proxy/identity/personas 响应解析（实测结构，见
 * D:\战地1管理工具\用户名查PID\eaid_to_pid.py）：
 *
 * { "personas": { "persona": [ { "personaId": "...", "displayName": "..." } ] } }
 *
 * 多个 persona 时取第一个（与脚本行为一致）。
 */
internal fun parsePersonaId(json: JSONObject): String {
    val personas = json.optJSONObject("personas")
        ?: throw PersonaNotFoundException("personas 字段缺失")
    val persona = personas.optJSONArray("persona")
    if (persona == null || persona.length() == 0) {
        throw PersonaNotFoundException("未找到该 EAID 对应的账号")
    }
    return requirePersonaId(persona.getJSONObject(0), "personaId", "persona 缺少 personaId")
}

/**
 * Battlelog Gateway `RSP.getPersonasByIds` 响应解析（PID → EA ID / displayName）。
 *
 * 实测返回 map 结构：`{ "<personaId>": { "personaId": "...", "displayName": "..." } }`。
 */
internal fun parseRspPersonasByIds(result: JSONObject, personaId: String): String {
    val direct = result.optJSONObject(personaId)
    if (direct != null) {
        val name = jsonOptString(direct, "displayName")?.trim()
        if (!name.isNullOrEmpty()) return name
    }
    val keys = result.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        val obj = result.optJSONObject(key) ?: continue
        val pid = jsonOptString(obj, "personaId")
        if (pid == personaId || key == personaId) {
            val name = jsonOptString(obj, "displayName")?.trim()
            if (!name.isNullOrEmpty()) return name
        }
    }
    throw PersonaNotFoundException("未找到 PID $personaId 对应的玩家")
}
