package app.htp1.shared.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * One RFC 6902 operation as the HTP-1 uses them. The unit emits only `replace`;
 * clients send `replace`, `add`, and `remove`.
 *
 * Structural equality of [value] (kotlinx `JsonElement` equality is deep) is
 * load-bearing: echo reconciliation removes acknowledged ops from the
 * awaiting-response queue by comparing op+path+value.
 */
@Serializable
data class PatchOp(
    val op: String,
    val path: String,
    val value: JsonElement? = null,
) {
    companion object {
        fun replace(path: String, value: JsonElement) = PatchOp("replace", path, value)
        fun replace(path: String, value: String) = replace(path, JsonPrimitive(value))
        fun replace(path: String, value: Int) = replace(path, JsonPrimitive(value))
        fun replace(path: String, value: Boolean) = replace(path, JsonPrimitive(value))
        fun add(path: String, value: JsonElement) = PatchOp("add", path, value)
        fun remove(path: String) = PatchOp("remove", path)
    }
}
