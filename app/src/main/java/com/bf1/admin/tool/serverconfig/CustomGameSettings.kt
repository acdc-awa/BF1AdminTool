package com.bf1.admin.tool.serverconfig

import org.json.JSONObject

/**
 * BF1 `serverSettings.customGameSettings` 完整 62 项强类型领域模型。
 *
 * - 隐藏保留字段：`kits` 中的 `5`~`9`、`serverType` 中的 `SERVER_TYPE_RANKED` 及服务端未知额外键均原样回传。
 * - `scales` 5 个互斥组强约束：每组同一时刻有且仅有 1 项为 `"on"`。
 * - 注意 `BD4` (125%) < `BD3` (200%)，展示顺序已按数值升序排列。
 */
data class RuleOption(val key: String, val label: String)

data class ScaleOption(val key: String, val label: String, val isDefault: Boolean = false)

data class ScaleGroupDef(
    val id: String,
    val title: String,
    val options: List<ScaleOption>
) {
    val defaultKey: String get() = options.first { it.isDefault }.key
}

enum class RuleToggleGroup(val jsonKey: String, val title: String) {
    KITS("kits", "兵种"),
    VEHICLES("vehicles", "载具"),
    WEAPON_CLASSES("weaponClasses", "武器类别"),
    MISC("misc", "杂项规则")
}

object CustomGameSettingsCatalog {
    val VISIBLE_KITS: List<RuleOption> = listOf(
        RuleOption("1", "突击兵"),
        RuleOption("2", "医疗兵"),
        RuleOption("3", "支援兵"),
        RuleOption("4", "侦察兵"),
        RuleOption("HERO", "精英兵")
    )

    val VEHICLES: List<RuleOption> = listOf(
        RuleOption("L", "地面载具"),
        RuleOption("A", "空中载具")
    )

    val WEAPON_CLASSES: List<RuleOption> = listOf(
        RuleOption("M", "近战 / 刀"),
        RuleOption("S", "霰弹枪"),
        RuleOption("H", "手枪"),
        RuleOption("E", "爆炸物"),
        RuleOption("LMG", "轻机枪"),
        RuleOption("SMG", "冲锋枪"),
        RuleOption("SAR", "半自动步枪"),
        RuleOption("SR", "狙击步枪"),
        RuleOption("KG", "兵种装备"),
        RuleOption("SIR", "制式步枪")
    )

    /** 21 项杂项开关（纯中文标签，不含任何内部键名）。 */
    val MISC: List<RuleOption> = listOf(
        RuleOption("KC", "击杀镜头"),
        RuleOption("MM", "抬头显示"),
        RuleOption("FF", "友军伤害"),
        RuleOption("RH", "自动回血"),
        RuleOption("3S", "3D 索敌"),
        RuleOption("MS", "迷你地图"),
        RuleOption("NT", "名牌显示"),
        RuleOption("3VC", "载具第三视角"),
        RuleOption("SLSO", "仅队长重生"),
        RuleOption("BH", "战争巨兽"),
        RuleOption("MV", "地图投票"),
        RuleOption("F", "永久迷雾"),
        RuleOption("RWM", "填满弹匣"),
        RuleOption("UM", "无限弹药"),
        RuleOption("AAS", "瞄准减速"),
        RuleOption("AAR", "瞄准转向"),
        RuleOption("DTB", "禁用平衡"),
        RuleOption("DSD", "无观战延迟"),
        RuleOption("BPL", "跳过准备"),
        RuleOption("LL", "延迟锁定"),
        RuleOption("LNL", "允许高延迟")
    )

    val SCALE_GROUPS: List<ScaleGroupDef> = listOf(
        ScaleGroupDef(
            id = "BD",
            title = "子弹伤害",
            options = listOf(
                ScaleOption("BD1", "50%"),
                ScaleOption("BD2", "100%", isDefault = true),
                ScaleOption("BD4", "125%"),
                ScaleOption("BD3", "200%")
            )
        ),
        ScaleGroupDef(
            id = "RT",
            title = "回合时限",
            options = listOf(
                ScaleOption("RT1", "0% 不限时", isDefault = true),
                ScaleOption("RT2", "50%"),
                ScaleOption("RT3", "100%"),
                ScaleOption("RT4", "200%"),
                ScaleOption("RT5", "500%")
            )
        ),
        ScaleGroupDef(
            id = "SR",
            title = "重生时间",
            options = listOf(
                ScaleOption("SR1", "50%"),
                ScaleOption("SR2", "100%", isDefault = true),
                ScaleOption("SR3", "200%")
            )
        ),
        ScaleGroupDef(
            id = "TC",
            title = "兵力值",
            options = listOf(
                ScaleOption("TC1", "50%"),
                ScaleOption("TC2", "100%", isDefault = true),
                ScaleOption("TC3", "200%")
            )
        ),
        ScaleGroupDef(
            id = "VR",
            title = "载具重置时间",
            options = listOf(
                ScaleOption("VR1", "50%"),
                ScaleOption("VR2", "100%", isDefault = true),
                ScaleOption("VR3", "200%")
            )
        )
    )

    val DEFAULT_KITS: Map<String, String> = linkedMapOf(
        "1" to "on", "2" to "on", "3" to "on", "4" to "on",
        "5" to "off", "6" to "off", "7" to "off", "8" to "off", "9" to "off",
        "HERO" to "on"
    )

    val DEFAULT_VEHICLES: Map<String, String> = linkedMapOf(
        "L" to "on", "A" to "on"
    )

    val DEFAULT_WEAPON_CLASSES: Map<String, String> = linkedMapOf(
        "E" to "on", "SIR" to "off", "SAR" to "on", "KG" to "on", "M" to "on",
        "LMG" to "on", "SMG" to "on", "H" to "on", "S" to "on", "SR" to "on"
    )

    val DEFAULT_SERVER_TYPE: Map<String, String> = linkedMapOf(
        "SERVER_TYPE_RANKED" to "on"
    )

    val DEFAULT_MISC: Map<String, String> = linkedMapOf(
        "RWM" to "off", "UM" to "off", "LL" to "off", "AAS" to "on", "LNL" to "off",
        "3S" to "on", "KC" to "on", "MV" to "on", "BH" to "on", "F" to "off",
        "MM" to "on", "DTB" to "off", "FF" to "off", "RH" to "on", "3VC" to "on",
        "SLSO" to "off", "DSD" to "off", "AAR" to "on", "NT" to "on", "BPL" to "off", "MS" to "on"
    )

    val DEFAULT_SCALES: Map<String, String> = linkedMapOf(
        "RT1" to "on", "RT2" to "off", "RT3" to "off", "RT4" to "off", "RT5" to "off",
        "BD1" to "off", "BD2" to "on", "BD3" to "off", "BD4" to "off",
        "VR1" to "off", "VR2" to "on", "VR3" to "off",
        "TC1" to "off", "TC2" to "on", "TC3" to "off",
        "SR1" to "off", "SR2" to "on", "SR3" to "off"
    )
}

data class CustomGameSettings(
    val version: Int = 10,
    val kits: Map<String, String> = CustomGameSettingsCatalog.DEFAULT_KITS,
    val vehicles: Map<String, String> = CustomGameSettingsCatalog.DEFAULT_VEHICLES,
    val weaponClasses: Map<String, String> = CustomGameSettingsCatalog.DEFAULT_WEAPON_CLASSES,
    val serverType: Map<String, String> = CustomGameSettingsCatalog.DEFAULT_SERVER_TYPE,
    val misc: Map<String, String> = CustomGameSettingsCatalog.DEFAULT_MISC,
    val scales: Map<String, String> = CustomGameSettingsCatalog.DEFAULT_SCALES
) {
    fun isEnabled(group: RuleToggleGroup, key: String): Boolean {
        val value = groupMap(group)[key] ?: return false
        return value.equals("on", ignoreCase = true)
    }

    /** 该选项是否偏离官方默认开关状态。 */
    fun isModifiedFromDefault(group: RuleToggleGroup, key: String): Boolean =
        isEnabled(group, key) != defaultEnabled(group, key)

    /** 该比例档位组是否偏离官方默认档位。 */
    fun isScaleModifiedFromDefault(group: ScaleGroupDef): Boolean =
        selectedScaleKey(group) != group.defaultKey

    /** 返回指定开关组内所有偏离官方默认的中文差异项（如「友军伤害: 开」）。 */
    fun diffLabels(group: RuleToggleGroup): List<String> =
        visibleOptions(group).mapNotNull { opt ->
            val enabled = isEnabled(group, opt.key)
            if (enabled != defaultEnabled(group, opt.key)) {
                "${opt.label}: ${if (enabled) "开" else "关"}"
            } else {
                null
            }
        }

    /** 返回比例档位中所有偏离官方默认的中文差异项（如「子弹伤害: 200%」）。 */
    fun scaleDiffLabels(): List<String> =
        CustomGameSettingsCatalog.SCALE_GROUPS.mapNotNull { group ->
            val key = selectedScaleKey(group)
            if (key != group.defaultKey) {
                val label = group.options.firstOrNull { it.key == key }?.label.orEmpty()
                "${group.title}: $label"
            } else {
                null
            }
        }

    /** 是否存在任何偏离官方默认的自定义规则（含兵种/载具/武器/杂项/比例档位）。 */
    fun hasCustomModifications(): Boolean =
        RuleToggleGroup.entries.any { group ->
            visibleOptions(group).any { isModifiedFromDefault(group, it.key) }
        } || CustomGameSettingsCatalog.SCALE_GROUPS.any { isScaleModifiedFromDefault(it) }

    fun enabledCount(group: RuleToggleGroup): Int = when (group) {
        RuleToggleGroup.KITS -> CustomGameSettingsCatalog.VISIBLE_KITS.count { isEnabled(group, it.key) }
        RuleToggleGroup.VEHICLES -> CustomGameSettingsCatalog.VEHICLES.count { isEnabled(group, it.key) }
        RuleToggleGroup.WEAPON_CLASSES -> CustomGameSettingsCatalog.WEAPON_CLASSES.count { isEnabled(group, it.key) }
        RuleToggleGroup.MISC -> CustomGameSettingsCatalog.MISC.count { isEnabled(group, it.key) }
    }

    fun withToggle(group: RuleToggleGroup, key: String, enabled: Boolean): CustomGameSettings {
        val value = if (enabled) "on" else "off"
        return when (group) {
            RuleToggleGroup.KITS -> copy(kits = LinkedHashMap(kits).apply { put(key, value) })
            RuleToggleGroup.VEHICLES -> copy(vehicles = LinkedHashMap(vehicles).apply { put(key, value) })
            RuleToggleGroup.WEAPON_CLASSES -> copy(weaponClasses = LinkedHashMap(weaponClasses).apply { put(key, value) })
            RuleToggleGroup.MISC -> copy(misc = LinkedHashMap(misc).apply { put(key, value) })
        }
    }

    /** 当前互斥组内处于 "on" 状态的选项 key；异常缺失时回退默认项。 */
    fun selectedScaleKey(group: ScaleGroupDef): String =
        group.options.firstOrNull { scales[it.key].equals("on", ignoreCase = true) }?.key ?: group.defaultKey

    fun selectedScaleIndex(group: ScaleGroupDef): Int {
        val key = selectedScaleKey(group)
        return group.options.indexOfFirst { it.key == key }.coerceAtLeast(0)
    }

    /** 互斥切换：组内仅选中目标 key 为 `"on"`，其余强制为 `"off"`。 */
    fun withScaleSelected(group: ScaleGroupDef, selectedKey: String): CustomGameSettings {
        require(group.options.any { it.key == selectedKey }) { "未知档位: $selectedKey" }
        val next = LinkedHashMap(scales)
        for (opt in group.options) {
            next[opt.key] = if (opt.key == selectedKey) "on" else "off"
        }
        return copy(scales = next)
    }

    /** 序列化为 RSP.updateServer 所需的 JSON 字符串。 */
    fun toJsonString(): String = JSONObject().apply {
        put("version", version)
        put("kits", JSONObject(kits))
        put("vehicles", JSONObject(vehicles))
        put("weaponClasses", JSONObject(weaponClasses))
        put("serverType", JSONObject(serverType))
        put("misc", JSONObject(misc))
        put("scales", JSONObject(scales))
    }.toString()

    private fun groupMap(group: RuleToggleGroup): Map<String, String> = when (group) {
        RuleToggleGroup.KITS -> kits
        RuleToggleGroup.VEHICLES -> vehicles
        RuleToggleGroup.WEAPON_CLASSES -> weaponClasses
        RuleToggleGroup.MISC -> misc
    }

    private fun visibleOptions(group: RuleToggleGroup): List<RuleOption> = when (group) {
        RuleToggleGroup.KITS -> CustomGameSettingsCatalog.VISIBLE_KITS
        RuleToggleGroup.VEHICLES -> CustomGameSettingsCatalog.VEHICLES
        RuleToggleGroup.WEAPON_CLASSES -> CustomGameSettingsCatalog.WEAPON_CLASSES
        RuleToggleGroup.MISC -> CustomGameSettingsCatalog.MISC
    }

    private fun defaultEnabled(group: RuleToggleGroup, key: String): Boolean {
        val defaults = when (group) {
            RuleToggleGroup.KITS -> CustomGameSettingsCatalog.DEFAULT_KITS
            RuleToggleGroup.VEHICLES -> CustomGameSettingsCatalog.DEFAULT_VEHICLES
            RuleToggleGroup.WEAPON_CLASSES -> CustomGameSettingsCatalog.DEFAULT_WEAPON_CLASSES
            RuleToggleGroup.MISC -> CustomGameSettingsCatalog.DEFAULT_MISC
        }
        return defaults[key].equals("on", ignoreCase = true)
    }

    companion object {
        fun officialDefault(): CustomGameSettings = CustomGameSettings()

        /** 解析服务端返回的 customGameSettings JSON 字符串，补齐缺失键并保留所有未知/隐藏键。 */
        fun fromJson(raw: String?): CustomGameSettings {
            if (raw.isNullOrBlank()) return officialDefault()
            val obj = try {
                JSONObject(raw)
            } catch (_: Exception) {
                return officialDefault()
            }
            val version = obj.optInt("version", 10)
            val kits = mergeSection(CustomGameSettingsCatalog.DEFAULT_KITS, obj.optJSONObject("kits"))
            val vehicles = mergeSection(CustomGameSettingsCatalog.DEFAULT_VEHICLES, obj.optJSONObject("vehicles"))
            val weapons = mergeSection(CustomGameSettingsCatalog.DEFAULT_WEAPON_CLASSES, obj.optJSONObject("weaponClasses"))
            val serverType = mergeSection(CustomGameSettingsCatalog.DEFAULT_SERVER_TYPE, obj.optJSONObject("serverType"))
            val misc = mergeSection(CustomGameSettingsCatalog.DEFAULT_MISC, obj.optJSONObject("misc"))
            val scales = normalizeScales(mergeSection(CustomGameSettingsCatalog.DEFAULT_SCALES, obj.optJSONObject("scales")))
            return CustomGameSettings(
                version = version,
                kits = kits,
                vehicles = vehicles,
                weaponClasses = weapons,
                serverType = serverType,
                misc = misc,
                scales = scales
            )
        }

        private fun mergeSection(defaults: Map<String, String>, parsed: JSONObject?): Map<String, String> {
            val out = LinkedHashMap<String, String>(defaults)
            if (parsed != null) {
                val keys = parsed.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val v = parsed.optString(key, "").takeIf { it.isNotEmpty() } ?: continue
                    out[key] = v
                }
            }
            return out
        }

        /** 确保每个互斥组内恰好有 1 项为 "on"。 */
        private fun normalizeScales(raw: Map<String, String>): Map<String, String> {
            val out = LinkedHashMap(raw)
            for (group in CustomGameSettingsCatalog.SCALE_GROUPS) {
                val activeKey = group.options.firstOrNull { out[it.key].equals("on", ignoreCase = true) }?.key
                    ?: group.defaultKey
                for (opt in group.options) {
                    out[opt.key] = if (opt.key == activeKey) "on" else "off"
                }
            }
            return out
        }
    }
}
