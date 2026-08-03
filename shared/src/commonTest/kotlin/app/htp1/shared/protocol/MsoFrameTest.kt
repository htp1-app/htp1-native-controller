package app.htp1.shared.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MsoFrameTest {

    @Test
    fun splitsOnFirstSpaceOnly() {
        val frame = MsoFrame.parse("""mso {"volume":-35,"unitname":"Living Room"}""")
        assertEquals("mso", frame.verb)
        assertEquals("""{"volume":-35,"unitname":"Living Room"}""", frame.payload)
    }

    @Test
    fun verbOnlyFrameHasNullPayload() {
        val frame = MsoFrame.parse("getmso")
        assertEquals("getmso", frame.verb)
        assertNull(frame.payload)
    }

    @Test
    fun unknownVerbsParseFine() {
        val frame = MsoFrame.parse("vuupdate [1,2,3]")
        assertEquals("vuupdate", frame.verb)
        assertEquals("[1,2,3]", frame.payload)
    }

    @Test
    fun payloadMayContainSpaces() {
        val frame = MsoFrame.parse("""hstatreply "a b c d"""")
        assertEquals("hstatreply", frame.verb)
        assertEquals(""""a b c d"""", frame.payload)
    }

    @Test
    fun leadingSpaceYieldsWholeStringVerb() {
        // indexOf(' ') > 0 guard: a frame starting with a space is not split
        val frame = MsoFrame.parse(" odd")
        assertEquals(" odd", frame.verb)
        assertNull(frame.payload)
    }

    @Test
    fun encodeRoundTrips() {
        assertEquals("getmso", MsoFrame("getmso", null).encode())
        assertEquals(
            """changemso [{"op":"replace","path":"/volume","value":-30}]""",
            MsoFrame("changemso", """[{"op":"replace","path":"/volume","value":-30}]""").encode(),
        )
    }
}
