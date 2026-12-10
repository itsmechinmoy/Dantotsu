package ani.dantotsu.connections.discord.rpc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class DiscordRpcCodecTest {

    private fun activity(presence: DiscordPresence, pid: Int = 42, appId: Long = 123L): JsonObject {
        val frame = Json.parseToJsonElement(DiscordRpcCodec.encodeSetActivity(presence, pid, appId)).jsonObject
        assertEquals("SET_ACTIVITY", frame["cmd"]!!.jsonPrimitive.content)
        assertEquals(pid, frame["args"]!!.jsonObject["pid"]!!.jsonPrimitive.int)
        assertTrue(frame["nonce"]!!.jsonPrimitive.content.isNotBlank())
        return frame["args"]!!.jsonObject["activity"]!!.jsonObject
    }

    @Test
    fun encodeSetActivity_minimalPresence() {
        val a = activity(DiscordPresence(name = "Dantotsu"))
        assertEquals("Dantotsu", a["name"]!!.jsonPrimitive.content)
        assertEquals(123L, a["application_id"]!!.jsonPrimitive.long)
        assertEquals(DiscordActivityType.WATCHING.value, a["type"]!!.jsonPrimitive.int)
        assertNull(a["details"])
        assertNull(a["timestamps"])
        assertNull(a["assets"])
        assertNull(a["buttons"])
    }

    @Test
    fun encodeSetActivity_includesOptionalSections() {
        val a = activity(
            DiscordPresence(
                name = "Dantotsu",
                type = DiscordActivityType.PLAYING,
                details = "Episode 3",
                state = "Show",
                largeImageKey = "https://img/large.png",
                largeImageText = "Large",
                startTimestamp = 1000L,
                endTimestamp = 2000L,
                buttons = listOf(DiscordPresenceButton("Watch", "https://example.org/w")),
            )
        )
        assertEquals(0, a["type"]!!.jsonPrimitive.int)
        assertEquals("Episode 3", a["details"]!!.jsonPrimitive.content)
        assertEquals("Show", a["state"]!!.jsonPrimitive.content)
        assertEquals(1000L, a["timestamps"]!!.jsonObject["start"]!!.jsonPrimitive.long)
        assertEquals(2000L, a["timestamps"]!!.jsonObject["end"]!!.jsonPrimitive.long)
        assertEquals("https://img/large.png", a["assets"]!!.jsonObject["large_image"]!!.jsonPrimitive.content)
        assertNull(a["assets"]!!.jsonObject["small_image"])
        val button = a["buttons"]!!.jsonArray.single().jsonObject
        assertEquals("Watch", button["label"]!!.jsonPrimitive.content)
        assertEquals("https://example.org/w", button["url"]!!.jsonPrimitive.content)
    }

    @Test
    fun encodeSetActivity_stripsControlCharactersAndCapsLength() {
        val a = activity(
            DiscordPresence(
                name = "Dantotsu",
                details = "  hello\u0000​world  ",
                state = "x".repeat(500),
            )
        )
        assertEquals("helloworld", a["details"]!!.jsonPrimitive.content)
        assertEquals(DiscordRpcCodec.STATE_MAX, a["state"]!!.jsonPrimitive.content.length)
    }

    @Test
    fun encodeSetActivity_blankOptionalFieldsAreOmitted() {
        val a = activity(DiscordPresence(name = "Dantotsu", details = "   ", state = ""))
        assertNull(a["details"])
        assertNull(a["state"])
    }

    @Test
    fun encodeSetActivity_doesNotSplitSurrogatePairs() {
        val emoji = "😀"
        val a = activity(DiscordPresence(name = "Dantotsu", details = emoji.repeat(200)))
        val details = a["details"]!!.jsonPrimitive.content
        assertEquals(DiscordRpcCodec.DETAILS_MAX, details.codePointCount(0, details.length))
        assertTrue(details.length % 2 == 0)
    }

    @Test
    fun presence_validatesNameAndButtons() {
        assertThrows(IllegalArgumentException::class.java) { DiscordPresence(name = " ") }
        val b = DiscordPresenceButton("a", "https://a")
        assertThrows(IllegalArgumentException::class.java) {
            DiscordPresence(name = "x", buttons = listOf(b, b, b))
        }
    }

    @Test
    fun encodeClear_sendsNullActivity() {
        val frame = Json.parseToJsonElement(DiscordRpcCodec.encodeClear(7)).jsonObject
        assertEquals(JsonNull, frame["args"]!!.jsonObject["activity"])
        assertEquals(7, frame["args"]!!.jsonObject["pid"]!!.jsonPrimitive.int)
    }

    @Test
    fun parseInbound_garbageIsEmptyFrame() {
        assertEquals(DiscordRpcCodec.InboundFrame.EMPTY, DiscordRpcCodec.parseInbound("not json"))
        assertEquals(DiscordRpcCodec.InboundFrame.EMPTY, DiscordRpcCodec.parseInbound("[1,2,3]"))
    }

    @Test
    fun parseInbound_ready() {
        val f = DiscordRpcCodec.parseInbound("""{"cmd":"DISPATCH","evt":"READY","data":{}}""")
        assertTrue(f.isReady)
        assertFalse(f.isError)
        assertFalse(f.isActivityResponse)
    }

    @Test
    fun parseInbound_activityResponse() {
        val f = DiscordRpcCodec.parseInbound("""{"cmd":"SET_ACTIVITY","evt":null,"nonce":"abc"}""")
        assertTrue(f.isActivityResponse)
        assertEquals("abc", f.nonce)
    }

    @Test
    fun parseInbound_errorFrameIsRejectionNotSuccess() {
        val f = DiscordRpcCodec.parseInbound(
            """{"cmd":"SET_ACTIVITY","evt":"ERROR","data":{"code":4000,"message":"bad"}}"""
        )
        assertTrue(f.isError)
        assertFalse(f.isActivityResponse)
        assertEquals(4000, f.errorCode)
        assertEquals("bad", f.errorMessage)
        assertNotNull(f.command)
    }
}
