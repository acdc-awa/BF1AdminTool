package com.bf1.admin.tool.serverconfig

import com.bf1.admin.tool.cardtool.MapRotationEntry
import com.bf1.admin.tool.cardtool.extractPinnedMapName

/**
 * BF1（tunguska）模式定义、32×8 地图-模式限制矩阵与中文显示名查找表。
 * 严格对齐 docs/BF1-UPDATE-SERVER-GUIDE.md 与 .tools/update_server_demo.py。
 * 纯 JVM，无 Android 依赖，便于本地 JUnit4 单测验证。
 */
data class GameModeDef(
    val rspCode: String,
    val serverMode: String,
    val zhCn: String,
    val zhTw: String,
    val configurable: Boolean = true
)

data class Bf1MapDef(
    val code: String,
    val zhCn: String,
    val zhTw: String,
    val dlc: String,
    val supportedModes: Set<String>
)

data class RotationItem(
    val mapCode: String,
    val gameMode: String
)

object Bf1Catalog {
    val ALL_MODES: List<GameModeDef> = listOf(
        GameModeDef("CQ0", "Conquest", "征服", "征服", configurable = true),
        GameModeDef("TOW0", "TugOfWar", "前线", "前線", configurable = true),
        GameModeDef("R0", "Rush", "突袭", "突襲", configurable = true),
        GameModeDef("DOM0", "Domination", "抢攻", "搶攻", configurable = true),
        GameModeDef("TDM0", "TeamDeathMatch", "团队死斗", "團隊死鬥", configurable = true),
        GameModeDef("POS0", "Possession", "战争信鸽", "戰爭信鴿", configurable = true),
        GameModeDef("ZC0", "ZoneControl", "空降补给", "空降補給", configurable = true),
        GameModeDef("AA0", "AirAssault", "空中突击", "空中突擊", configurable = true),
        // 只读识别（私服无法直接配置）
        GameModeDef("BTL0", "BreakthroughLarge", "行动模式", "行動模式", configurable = false),
        GameModeDef("BT0", "Breakthrough", "闪击行动", "閃擊行動", configurable = false)
    )

    val CONFIGURABLE_MODES: List<GameModeDef> = ALL_MODES.filter { it.configurable }

    private val MODE_BY_RSP: Map<String, GameModeDef> = ALL_MODES.associateBy { it.rspCode.uppercase() }
    private val MODE_BY_SERVER: Map<String, GameModeDef> = ALL_MODES.associateBy { it.serverMode.lowercase() }

    private val STD_NO_TOW = setOf("CQ0", "R0", "DOM0", "TDM0", "POS0")
    private val STD_WITH_TOW = setOf("CQ0", "TOW0", "R0", "DOM0", "TDM0", "POS0")
    private val TSAR_MODES = setOf("CQ0", "R0", "DOM0", "TDM0", "POS0", "ZC0")
    private val CQ_ONLY = setOf("CQ0")
    private val AA_ONLY = setOf("AA0")

    /** 官方 32 张多人地图 × 8 种可配模式限制矩阵（精确 assetName，注意 MP_ShovelTown 大写 T）。 */
    val ALL_MAPS: List<Bf1MapDef> = listOf(
        // 本体 + 免费
        Bf1MapDef("MP_MountainFort", "格拉巴山", "格拉巴山", "本体", STD_WITH_TOW),
        Bf1MapDef("MP_Forest", "阿尔贡森林", "阿爾貢森林", "本体", STD_WITH_TOW),
        Bf1MapDef("MP_ItalianCoast", "帝国边境", "帝國邊境", "本体", STD_NO_TOW),
        Bf1MapDef("MP_Chateau", "流血宴厅", "流血宴廳", "本体", STD_WITH_TOW),
        Bf1MapDef("MP_Scar", "圣康坦的伤痕", "聖康坦的傷痕", "本体", STD_WITH_TOW),
        Bf1MapDef("MP_Desert", "西奈沙漠", "西奈沙漠", "本体", STD_WITH_TOW),
        Bf1MapDef("MP_Amiens", "亚眠", "亞眠", "本体", STD_WITH_TOW),
        Bf1MapDef("MP_Suez", "苏伊士", "蘇伊士", "本体", STD_WITH_TOW),
        Bf1MapDef("MP_FaoFortress", "法欧堡", "法歐堡", "本体", STD_NO_TOW),
        Bf1MapDef("MP_Giant", "庞然暗影", "龐然闇影", "免费", STD_NO_TOW),
        // 誓死坚守
        Bf1MapDef("MP_Fields", "苏瓦松", "蘇瓦松", "誓死坚守", STD_WITH_TOW),
        Bf1MapDef("MP_Graveyard", "决裂", "決裂", "誓死坚守", STD_WITH_TOW),
        Bf1MapDef("MP_Underworld", "法乌克斯要塞", "法烏克斯要塞", "誓死坚守", STD_WITH_TOW),
        Bf1MapDef("MP_Verdun", "凡尔登高地", "凡爾登高地", "誓死坚守", STD_WITH_TOW),
        Bf1MapDef("MP_Trench", "尼维尔之夜", "尼維爾之夜", "誓死坚守", STD_WITH_TOW),
        Bf1MapDef("MP_ShovelTown", "攻占托尔", "攻佔托爾", "誓死坚守", STD_WITH_TOW),
        // 以沙皇之名
        Bf1MapDef("MP_Bridge", "勃鲁希洛夫关口", "勃魯西洛夫關口", "以沙皇之名", TSAR_MODES),
        Bf1MapDef("MP_Islands", "阿尔比恩", "阿爾比恩", "以沙皇之名", TSAR_MODES),
        Bf1MapDef("MP_Ravines", "武普库夫山口", "武普庫夫山口", "以沙皇之名", TSAR_MODES),
        Bf1MapDef("MP_Valley", "加利西亚", "加利西亞", "以沙皇之名", TSAR_MODES),
        Bf1MapDef("MP_Tsaritsyn", "察里津", "察里津", "以沙皇之名", TSAR_MODES),
        Bf1MapDef("MP_Volga", "伏尔加河", "窩瓦河", "以沙皇之名", TSAR_MODES),
        // 力挽狂澜
        Bf1MapDef("MP_Beachhead", "海丽丝岬", "海麗絲岬", "力挽狂澜", STD_NO_TOW),
        Bf1MapDef("MP_Harbor", "泽布吕赫", "澤布呂赫", "力挽狂澜", STD_NO_TOW),
        Bf1MapDef("MP_Naval", "黑尔戈兰湾", "黑爾戈蘭灣", "力挽狂澜", CQ_ONLY),
        Bf1MapDef("MP_Ridge", "阿奇巴巴", "阿奇巴巴", "力挽狂澜", STD_NO_TOW),
        // 启示录（注意 MP_Offensive=索姆河，MP_River=卡波雷托）
        Bf1MapDef("MP_Offensive", "索姆河", "索姆河", "启示录", STD_NO_TOW),
        Bf1MapDef("MP_Hell", "帕斯尚尔", "帕斯尚爾", "启示录", STD_NO_TOW),
        Bf1MapDef("MP_River", "卡波雷托", "卡波雷托", "启示录", STD_NO_TOW),
        Bf1MapDef("MP_Alps", "剃刀边缘", "剃刀邊緣", "启示录", AA_ONLY),
        Bf1MapDef("MP_Blitz", "伦敦的呼唤：夜袭", "倫敦的呼喚：夜襲", "启示录", AA_ONLY),
        Bf1MapDef("MP_London", "伦敦的呼唤：灾祸", "倫敦的呼喚：災禍", "启示录", AA_ONLY)
    )

    private val MAP_BY_CODE: Map<String, Bf1MapDef> = ALL_MAPS.associateBy { it.code.lowercase() }

    fun findModeByRspCode(rspCode: String): GameModeDef? = MODE_BY_RSP[rspCode.uppercase()]

    fun findModeByServerMode(serverMode: String): GameModeDef? = MODE_BY_SERVER[serverMode.lowercase()]

    fun findMapByCode(mapCode: String): Bf1MapDef? = MAP_BY_CODE[mapCode.lowercase()]

    /** 规范化地图代码大小写（例如 mp_shoveltown -> MP_ShovelTown）。 */
    fun canonicalMapCode(rawCode: String): String = findMapByCode(rawCode)?.code ?: rawCode

    /** 指定地图在当前矩阵下允许配置的所有模式（保持定义顺序）。 */
    fun allowedModesForMap(mapCode: String): List<GameModeDef> {
        val map = findMapByCode(mapCode) ?: return emptyList()
        return CONFIGURABLE_MODES.filter { it.rspCode in map.supportedModes }
    }

    /** 校验某个 (mapCode, rspCode) 组合是否合法。 */
    fun isValidMapMode(mapCode: String, rspCode: String): Boolean {
        val map = findMapByCode(mapCode) ?: return false
        return rspCode.uppercase() in map.supportedModes
    }

    fun mapDisplayZhCn(mapCode: String): String = findMapByCode(mapCode)?.zhCn ?: mapCode

    fun modeDisplayZhCn(rspCode: String): String = findModeByRspCode(rspCode)?.zhCn ?: rspCode

    /**
     * 将实时状态里的地图与模式转换为简体中文显示（用于「服务器管理」Hub 摘要卡）。
     * 优先按 mapImage 提取的 mapCode 与 serverMode 精确映射，缺失时回退原 prettyName。
     */
    fun formatLiveMapZhCn(currentEntry: MapRotationEntry?, serverMode: String): Pair<String, String> {
        val mapCode = currentEntry?.mapImage?.takeIf { it.isNotBlank() }?.let(::extractPinnedMapName).orEmpty()
        val mapName = if (mapCode.isNotBlank()) {
            findMapByCode(mapCode)?.zhCn ?: currentEntry?.mapPrettyName.orEmpty().ifBlank { mapCode }
        } else {
            currentEntry?.mapPrettyName.orEmpty().ifBlank { "未知地图" }
        }
        val modeName = findModeByServerMode(serverMode)?.zhCn
            ?: currentEntry?.modePrettyName.orEmpty().ifBlank { serverMode.ifBlank { "未知模式" } }
        return mapName to modeName
    }
}
