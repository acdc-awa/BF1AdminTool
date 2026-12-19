package com.bf1.admin.tool.data.remote

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class RspServerDetailsParserTest {

    @Test
    fun parsesMatchingRotationSettingsAndAdmins() {
        val json = JSONObject(
            """
            {
              "server": {
                "serverId": "12610359",
                "persistedGameId": "uuid-abc-123"
              },
              "serverSettings": {
                "name": "[CN] Test Server",
                "description": "繁體簡介",
                "message": "hi",
                "password": "pw1",
                "mapRotationId": "200",
                "bannerUrl": "",
                "customGameSettings": "{\"version\":10}"
              },
              "mapRotations": [
                {
                  "mapRotationId": "100",
                  "name": "0",
                  "mod": "32",
                  "maps": [{ "gameMode": "CQ0", "mapName": "MP_Desert" }]
                },
                {
                  "mapRotationId": "200",
                  "name": "1",
                  "description": "desc",
                  "mod": "64",
                  "rotationType": "custom",
                  "maps": [
                    { "gameMode": "cq0", "mapName": "mp_shoveltown" },
                    { "gameMode": "TOW0", "mapName": "MP_Amiens" }
                  ]
                }
              ],
              "adminList": [
                { "personaId": 1001234567890, "displayName": "Alpha" }
              ]
            }
            """.trimIndent()
        )

        val detail = parseRspServerFullDetails(json)
        assertEquals("12610359", detail.serverId)
        assertEquals("uuid-abc-123", detail.persistedGameId)
        assertEquals("pw1", detail.serverSettings.password)
        assertEquals("200", detail.rotationId)
        assertEquals("64", detail.rotationMod)
        assertEquals("custom", detail.rotationType)
        assertEquals(2, detail.maps.size)
        assertEquals("MP_ShovelTown", detail.maps[0].mapCode)
        assertEquals("CQ0", detail.maps[0].gameMode)
        assertEquals(1, detail.adminList.size)
        assertEquals("1001234567890", detail.adminList[0].personaId)
    }
}
