package com.bf1.admin.tool.blaze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Blaze 响应解析辅助（对应 CardTool connectionGroupIdFromLogin / rolesFromGameInfo / playerInPros）。 */
class BlazeParsingTest {

    @Test
    fun connectionGroupIdFromLoginPrefersTopLevelCgid() {
        val data = mapOf(
            "SESS 3" to mapOf("BUID 0" to 1L),
            "CGID 9" to listOf(30722L, 2L, 12345L)
        )
        assertEquals(12345L, BlazeParsing.connectionGroupIdFromLogin(data))
    }

    @Test
    fun connectionGroupIdFallsBackToSessionCgid() {
        val data = mapOf("SESS 3" to mapOf("CGID 9" to listOf(30722L, 2L, 999L)))
        assertEquals(999L, BlazeParsing.connectionGroupIdFromLogin(data))
    }

    @Test
    fun connectionGroupIdHandlesObjectForm() {
        val data = mapOf("SESS 3" to emptyMap<String, Any?>(), "CGID 9" to mapOf("id" to 42L))
        assertEquals(42L, BlazeParsing.connectionGroupIdFromLogin(data))
    }

    @Test
    fun connectionGroupIdReturnsZeroWhenMissing() {
        assertEquals(0L, BlazeParsing.connectionGroupIdFromLogin(null))
        assertEquals(0L, BlazeParsing.connectionGroupIdFromLogin(mapOf("SESS 3" to emptyMap<String, Any?>())))
    }

    @Test
    fun rolesFromGameInfoReadsCritKeys() {
        val gameInfo = mapOf<String, Any?>(
            "RNFO 3" to mapOf("CRIT 513" to mapOf("soldier" to 1L, "commander" to 1L))
        )
        assertEquals(listOf("soldier", "commander"), BlazeParsing.rolesFromGameInfo(gameInfo))
        assertEquals(emptyList<String>(), BlazeParsing.rolesFromGameInfo(null))
    }

    @Test
    fun playerInProsMatchesByPersonaId() {
        val players = listOf(
            mapOf("PID  0" to 111L, "ROLE 1" to "soldier"),
            mapOf("PID  0" to 222L)
        )
        assertTrue(BlazeParsing.playerInPros(players, 111L))
        assertTrue(BlazeParsing.playerInPros(players, 222L))
        assertFalse(BlazeParsing.playerInPros(players, 333L))
        assertFalse(BlazeParsing.playerInPros(emptyList(), 1L))
        assertFalse(BlazeParsing.playerInPros(null, 1L))
    }

    /** ULST 49 的第一个元素就是连接组数组 [30722, 2, CGID]（CardTool 同款取法）。 */
    @Test
    fun parseUserExtendedDataTakesFirstElementOfUlst49() {
        val data = mapOf<String, Any?>(
            "ULST 43" to listOf(
                mapOf<String, Any?>("EDAT 3" to mapOf("ULST 49" to listOf(listOf(30722L, 2L, 14376255790206L))))
            )
        )
        assertEquals(listOf(30722L, 2L, 14376255790206L), BlazeParsing.parseUserExtendedData(data))
    }

    @Test
    fun parseUserExtendedDataHandlesNullAndEmpty() {
        assertNull(BlazeParsing.parseUserExtendedData(null))
        assertNull(BlazeParsing.parseUserExtendedData(mapOf("ULST 43" to emptyList<Any?>())))
        assertNull(BlazeParsing.parseUserExtendedData(mapOf("ULST 43" to listOf(emptyMap<String, Any?>()))))
    }

    @Test
    fun protocolVersionExtractedFromGameInfo() {
        val gameInfo = mapOf<String, Any?>("VSTR 1" to "5161504")
        assertEquals("5161504", BlazeParsing.protocolVersionFrom(gameInfo))
        assertEquals("", BlazeParsing.protocolVersionFrom(null))
    }

    @Test
    fun abnormalProtocolVersionRejectsNonMatchingVersion() {
        assertFalse(BlazeParsing.isAbnormalProtocolVersion("5161504"))
        assertFalse(BlazeParsing.isAbnormalProtocolVersion(""))
        assertTrue(BlazeParsing.isAbnormalProtocolVersion("5161505"))
        assertTrue(BlazeParsing.isAbnormalProtocolVersion("5161514"))
        assertTrue(BlazeParsing.isAbnormalProtocolVersion("3779779"))
        assertEquals("服务端版本不匹配，无法进行", AbnormalServerProtocolException("5161505").message)
    }

    @Test
    fun playerRemovedReasonMatchesGidAndPid() {
        val matching = BlazePacket(
            method = "GameManager.NotifyPlayerRemoved",
            type = BlazeCodec.TYPE_RECEIVE_MESSAGE,
            id = 0,
            length = 0,
            error = null,
            errc = null,
            data = mapOf("GID  0" to 11626746440999L, "PID  0" to 1007839878566L, "REAS 0" to 18L)
        )
        assertEquals(18L, BlazeParsing.playerRemovedReason(matching, 11626746440999L, 1007839878566L))
        assertNull(BlazeParsing.playerRemovedReason(matching, 999L, 1007839878566L))
        assertNull(BlazeParsing.playerRemovedReason(matching, 11626746440999L, 999L))
        assertTrue(BlazeParsing.describeRemovedReason(18L).contains("REAS=18"))
        assertTrue(BlazeParsing.describeRemovedReason(8L).contains("PLAYER_KICKED"))
    }

    @Test
    fun fatalJoinErrorDistinguishesUnrecoverableFromFull() {
        assertTrue(BlazeClient.isFatalJoinError("GAMEMANAGER_ERR_INVALID_GAME_ID"))
        assertTrue(BlazeClient.isFatalJoinError("GAMEMANAGER_ERR_PLAYER_BANNED"))
        assertTrue(BlazeClient.isFatalJoinError("GAMEMANAGER_ERR_GAME_ENTRY_CRITERIA_FAILED"))
        assertTrue(BlazeClient.isFatalJoinError("AUTH_ERR_INVALID_PASSWORD"))
        assertTrue(BlazeClient.isFatalJoinError("GAMEMANAGER_ERR_GAME_PROTOCOL_VERSION_MISMATCH"))
        assertFalse(BlazeClient.isFatalJoinError("GAMEMANAGER_ERR_PARTICIPANT_SLOTS_FULL"))
        assertFalse(BlazeClient.isFatalJoinError("GAMEMANAGER_ERR_QUEUE_FULL"))
        assertFalse(BlazeClient.isFatalJoinError("GAMEMANAGER_ERR_GAME_BUSY"))
    }
}
