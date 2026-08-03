package app.htp1.shared.protocol

/**
 * One text frame of the HTP-1 protocol: `<verb> <json>` split on the FIRST space
 * only, or a bare verb with no payload (`getmso`).
 *
 * Parsing never throws: unknown verbs are legal (the firmware emits verbs this
 * app doesn't consume, e.g. `vuupdate`), and payload JSON is left as raw text
 * for the consumer to decode so a malformed payload can surface as a typed
 * event instead of an exception.
 */
data class MsoFrame(val verb: String, val payload: String?) {

    fun encode(): String = if (payload == null) verb else "$verb $payload"

    companion object {
        fun parse(text: String): MsoFrame {
            val i = text.indexOf(' ')
            return if (i > 0) {
                MsoFrame(text.substring(0, i), text.substring(i + 1))
            } else {
                MsoFrame(text, null)
            }
        }
    }
}
