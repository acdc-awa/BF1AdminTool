package com.bf1.admin.tool.serverconfig

import com.bf1.admin.tool.cardtool.MapRotationEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Bf1CatalogAndMatrixTest {

    @Test
    fun catalogCountsMatchKnowledgeDoc() {
        assertEquals(32, Bf1Catalog.ALL_MAPS.size)
        assertEquals(8, Bf1Catalog.CONFIGURABLE_MODES.size)
        assertEquals(2, Bf1Catalog.ALL_MODES.count { !it.configurable })

        val expectedModeMapCounts = mapOf(
            "CQ0" to 29,
            "TOW0" to 13,
            "R0" to 28,
            "DOM0" to 28,
            "TDM0" to 28,
            "POS0" to 28,
            "ZC0" to 6,
            "AA0" to 3
        )
        for ((mode, expectedCount) in expectedModeMapCounts) {
            val actual = Bf1Catalog.ALL_MAPS.count { mode in it.supportedModes }
            assertEquals("模式 $mode 支持地图数不匹配", expectedCount, actual)
        }
    }

    @Test
    fun correctedMapCodesAndCaseNormalization() {
        assertEquals("索姆河", Bf1Catalog.mapDisplayZhCn("MP_Offensive"))
        assertEquals("卡波雷托", Bf1Catalog.mapDisplayZhCn("MP_River"))
        assertEquals("攻占托尔", Bf1Catalog.mapDisplayZhCn("MP_ShovelTown"))
        assertEquals("MP_ShovelTown", Bf1Catalog.canonicalMapCode("mp_shoveltown"))
    }

    @Test
    fun matrixRestrictionsEnforced() {
        assertTrue(Bf1Catalog.isValidMapMode("MP_Amiens", "CQ0"))
        assertTrue(Bf1Catalog.isValidMapMode("MP_Amiens", "TOW0"))
        assertFalse(Bf1Catalog.isValidMapMode("MP_ItalianCoast", "TOW0"))

        assertEquals(listOf("CQ0"), Bf1Catalog.allowedModesForMap("MP_Naval").map { it.rspCode })
        assertEquals(listOf("AA0"), Bf1Catalog.allowedModesForMap("MP_Alps").map { it.rspCode })
        assertFalse(Bf1Catalog.isValidMapMode("MP_Amiens", "ZC0"))
        assertTrue(Bf1Catalog.isValidMapMode("MP_Tsaritsyn", "ZC0"))
        assertFalse(Bf1Catalog.isValidMapMode("MP_Amiens", "BTL0"))
    }

    @Test
    fun liveMapFormatUsesSimplifiedChinese() {
        val entry = MapRotationEntry(
            mapImage = "content/maps/MP_Amiens_01.jpg",
            mapPrettyName = "亞眠",
            modePrettyName = "行動模式"
        )
        val (mapZh, modeZh) = Bf1Catalog.formatLiveMapZhCn(entry, "BreakthroughLarge")
        assertEquals("亚眠", mapZh)
        assertEquals("行动模式", modeZh)
    }
}
