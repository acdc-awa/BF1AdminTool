package com.bf1.admin.tool.serverconfig

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomGameSettingsAndValidatorTest {

    @Test
    fun customSettingsRoundTripPreservesHiddenAndUnknownFields() {
        val raw = """{"version":10,"kits":{"1":"on","2":"on","3":"on","4":"on","5":"on","6":"off","7":"off","8":"off","9":"off","HERO":"off"},"vehicles":{"L":"on","A":"off"},"weaponClasses":{"E":"on","SIR":"on","SAR":"on","KG":"on","M":"on","LMG":"on","SMG":"on","H":"on","S":"on","SR":"on"},"serverType":{"SERVER_TYPE_RANKED":"off"},"misc":{"KC":"off","F":"on"},"scales":{"BD1":"off","BD2":"off","BD3":"off","BD4":"on","RT1":"on"}}"""
        val parsed = CustomGameSettings.fromJson(raw)
        assertEquals("on", parsed.kits["5"])
        assertEquals("off", parsed.kits["HERO"])
        assertEquals("off", parsed.serverType["SERVER_TYPE_RANKED"])
        assertFalse(parsed.isEnabled(RuleToggleGroup.VEHICLES, "A"))
        assertTrue(parsed.isEnabled(RuleToggleGroup.WEAPON_CLASSES, "SIR"))
        assertEquals("BD4", parsed.selectedScaleKey(CustomGameSettingsCatalog.SCALE_GROUPS[0]))

        val serialized = JSONObject(parsed.toJsonString())
        assertEquals(10, serialized.getInt("version"))
        assertEquals("on", serialized.getJSONObject("kits").getString("5"))
        assertEquals("off", serialized.getJSONObject("serverType").getString("SERVER_TYPE_RANKED"))
    }

    @Test
    fun scalesGroupOrderAndMutualExclusion() {
        val bd = CustomGameSettingsCatalog.SCALE_GROUPS.first { it.id == "BD" }
        assertEquals(listOf("BD1", "BD2", "BD4", "BD3"), bd.options.map { it.key })
        val rt = CustomGameSettingsCatalog.SCALE_GROUPS.first { it.id == "RT" }
        assertEquals("0% 不限时", rt.options.first().label)

        val updated = CustomGameSettings.officialDefault().withScaleSelected(bd, "BD3")
        val onKeys = bd.options.filter { updated.scales[it.key] == "on" }.map { it.key }
        assertEquals(listOf("BD3"), onKeys)
    }

    @Test
    fun simplifiedToTaiwanTraditionalConversion() {
        assertEquals("伺服器預設資訊", SimpleToTraditionalConverter.convert("服务器默认信息"))
        assertEquals("阿爾貢森林 · 前線 · 戰爭信鴿", SimpleToTraditionalConverter.convert("阿尔贡森林 · 前线 · 战争信鸽"))
        assertEquals("禁止外掛與惡意刷分，記憶體連線網路最佳化", SimpleToTraditionalConverter.convert("禁止外挂与恶意刷分，内存连接网络优化"))
    }

    @Test
    fun validatorsAndPayloadBuilder() {
        // 原名未改放行（哪怕含非 ASCII）
        assertNull(ServerConfigValidator.validateName("老兵服", "老兵服"))
        // 修改后含中文拦截
        assertNotNull(ServerConfigValidator.validateName("老兵服2", "老兵服"))
        // 超过 63 字节拦截
        assertNotNull(ServerConfigValidator.validateName("a".repeat(64), "old"))
        assertNull(ServerConfigValidator.validateName("[CN] BF1 Conquest #01", "old"))

        // 简介超限拦截
        assertNull(ServerConfigValidator.validateDescription("欢迎来到老兵征服服！"))
        assertNotNull(ServerConfigValidator.validateDescription("中".repeat(200))) // 600 UTF-8 bytes > 511

        // 图池仅校验非空；行动服拉取的普通图 + AA0 等非矩阵组合提交时放行（矩阵限制收口在手动添加选择器）
        assertNotNull(ServerConfigValidator.validateRotation(emptyList()))
        assertNull(ServerConfigValidator.validateRotation(listOf(RotationItem("MP_Amiens", "AA0"))))
        assertNull(ServerConfigValidator.validateRotation(listOf(RotationItem("MP_Amiens", "CQ0"))))

        // Payload 结构校验
        val payload = ServerConfigValidator.buildUpdatePayload(
            serverId = "12610359",
            rotationId = "100",
            rotationMod = "32",
            rotationName = "0",
            rotationDescription = "",
            rotationType = "",
            name = "[CN] BF1 Test",
            rawDescription = "欢迎来到服务器",
            password = "secret",
            rotation = listOf(RotationItem("mp_shoveltown", "CQ0")),
            customSettings = CustomGameSettings.officialDefault()
        )
        val rot = payload["mapRotation"] as Map<*, *>
        val settings = payload["serverSettings"] as Map<*, *>
        assertEquals("100", rot["id"])
        assertEquals("100", settings["mapRotationId"])
        assertEquals("update from AndroidTool", settings["message"])
        assertEquals("歡迎來到伺服器", settings["description"])
        assertTrue(settings["customGameSettings"] is String)
        val firstMap = (rot["maps"] as List<*>).first() as Map<*, *>
        assertEquals("MP_ShovelTown", firstMap["mapName"])

        // Banner HTTP 500 噪音识别
        assertTrue(
            ServerConfigValidator.isBannerNoiseMessage(
                "Internal error processing updateServerBanner: ERR_AUTHORIZATION_REQUIRED"
            )
        )
        assertFalse(ServerConfigValidator.isBannerNoiseMessage("Session expired"))
    }

    @Test
    fun `diffLabels and hasCustomModifications track deviations from official default`() {
        val base = CustomGameSettings.officialDefault()
        assertFalse(base.hasCustomModifications())
        assertTrue(base.diffLabels(RuleToggleGroup.KITS).isEmpty())
        assertTrue(base.diffLabels(RuleToggleGroup.VEHICLES).isEmpty())
        assertTrue(base.diffLabels(RuleToggleGroup.WEAPON_CLASSES).isEmpty())
        assertTrue(base.diffLabels(RuleToggleGroup.MISC).isEmpty())
        assertTrue(base.scaleDiffLabels().isEmpty())

        val modified = base
            .withToggle(RuleToggleGroup.WEAPON_CLASSES, "SIR", true)
            .withToggle(RuleToggleGroup.MISC, "FF", true)
            .withToggle(RuleToggleGroup.MISC, "MV", false)
            .withScaleSelected(CustomGameSettingsCatalog.SCALE_GROUPS[0], "BD3") // 子弹伤害 200%
            .withScaleSelected(CustomGameSettingsCatalog.SCALE_GROUPS[3], "TC3") // 兵力值 200%

        assertTrue(modified.hasCustomModifications())
        assertTrue(modified.isModifiedFromDefault(RuleToggleGroup.WEAPON_CLASSES, "SIR"))
        assertFalse(modified.isModifiedFromDefault(RuleToggleGroup.WEAPON_CLASSES, "SMG"))
        assertEquals(listOf("制式步枪: 开"), modified.diffLabels(RuleToggleGroup.WEAPON_CLASSES))
        assertEquals(listOf("友军伤害: 开", "地图投票: 关"), modified.diffLabels(RuleToggleGroup.MISC))
        assertEquals(listOf("子弹伤害: 200%", "兵力值: 200%"), modified.scaleDiffLabels())
        assertTrue(modified.isScaleModifiedFromDefault(CustomGameSettingsCatalog.SCALE_GROUPS[0]))
        assertFalse(modified.isScaleModifiedFromDefault(CustomGameSettingsCatalog.SCALE_GROUPS[1]))
    }
}
