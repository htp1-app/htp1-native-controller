package app.htp1.shared.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JsonPatchTest {

    private val root: JsonObject = Json.parseToJsonElement(
        """
        {
          "volume": -40,
          "muted": false,
          "cal": {
            "zeroPoint": -10,
            "slots": [
              {"name": "Flat", "valid": true},
              {"name": "Movie", "valid": true}
            ]
          },
          "inputs": {"h1": {"label": "Apple TV", "visible": true}},
          "peq": {"slots": [{"channels": {"sub1": {"gaindB": 0.0}}}]}
        }
        """.trimIndent()
    ).jsonObject

    @Test
    fun replaceTopLevel() {
        val result = JsonPatch.apply(root, listOf(PatchOp.replace("/volume", -30)))
        assertTrue(result.failures.isEmpty())
        assertEquals(-30, result.root["volume"]!!.jsonPrimitive.content.toInt())
        // immutability: original untouched
        assertEquals(-40, root["volume"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun replaceNestedObjectPath() {
        val result = JsonPatch.apply(root, listOf(PatchOp.replace("/cal/zeroPoint", 0)))
        assertTrue(result.failures.isEmpty())
        assertEquals(0, result.root["cal"]!!.jsonObject["zeroPoint"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun replaceInsideArrayByIndex() {
        val result = JsonPatch.apply(
            root,
            listOf(PatchOp.replace("/cal/slots/1/name", JsonPrimitive("Music"))),
        )
        assertTrue(result.failures.isEmpty())
        val slots = result.root["cal"]!!.jsonObject["slots"]!!.jsonArray
        assertEquals("Music", slots[1].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("Flat", slots[0].jsonObject["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun addCreatesNewObjectKey() {
        val result = JsonPatch.apply(
            root,
            listOf(PatchOp.add("/inputs/h1/delay", JsonPrimitive(50))),
        )
        assertTrue(result.failures.isEmpty())
        assertEquals(
            50,
            result.root["inputs"]!!.jsonObject["h1"]!!.jsonObject["delay"]!!.jsonPrimitive.content.toInt(),
        )
    }

    @Test
    fun removeObjectKey() {
        val result = JsonPatch.apply(root, listOf(PatchOp.remove("/inputs/h1/visible")))
        assertTrue(result.failures.isEmpty())
        assertTrue("visible" !in result.root["inputs"]!!.jsonObject["h1"]!!.jsonObject)
    }

    @Test
    fun arrayNeverGrows() {
        val result = JsonPatch.apply(
            root,
            listOf(PatchOp.add("/cal/slots/2", JsonPrimitive("phantom"))),
        )
        assertEquals(1, result.failures.size)
        assertEquals(2, result.root["cal"]!!.jsonObject["slots"]!!.jsonArray.size)
    }

    @Test
    fun failedOpIsIsolatedFromSucceedingOps() {
        val result = JsonPatch.apply(
            root,
            listOf(
                PatchOp.replace("/volume", -25),
                PatchOp.replace("/nosuch/path", 1),
                PatchOp.replace("/muted", true),
            ),
        )
        assertEquals(1, result.failures.size)
        assertEquals("/nosuch/path", result.failures[0].op.path)
        assertEquals(-25, result.root["volume"]!!.jsonPrimitive.content.toInt())
        assertEquals(true, result.root["muted"]!!.jsonPrimitive.content.toBoolean())
    }

    @Test
    fun pointerUnescaping() {
        assertEquals(listOf("a/b", "c~d"), JsonPatch.parsePointer("/a~1b/c~0d"))
    }

    @Test
    fun removeMissingKeyFails() {
        val result = JsonPatch.apply(root, listOf(PatchOp.remove("/inputs/h9")))
        assertEquals(1, result.failures.size)
    }

    @Test
    fun structuralEqualityOfOpsForEchoRemoval() {
        val sent = PatchOp.replace("/volume", -30)
        val echoed = Json.decodeFromString<PatchOp>(
            """{"op":"replace","path":"/volume","value":-30}"""
        )
        assertEquals(sent, echoed)
    }
}
