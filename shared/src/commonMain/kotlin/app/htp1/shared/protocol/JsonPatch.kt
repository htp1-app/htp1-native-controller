package app.htp1.shared.protocol

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * The RFC 6902 subset the HTP-1 protocol actually uses, applied immutably
 * (path-copy) over kotlinx [JsonObject] trees.
 *
 * Deliberate deviations from full RFC 6902, ported from the proven reference
 * client behavior:
 * - Only `replace`, `add`, `remove` (the wire never carries move/copy/test).
 * - Arrays are never grown: `add` on an array index behaves like `replace` on
 *   an existing index and fails otherwise (no insert-shift, no `-` append).
 *   The unit owns its array sizes; a patch must not invent elements the unit
 *   never reported.
 * - Per-op best effort: a failing op is recorded and skipped; it never throws
 *   and never corrupts the ops that did apply.
 */
object JsonPatch {

    data class Result(val root: JsonObject, val failures: List<Failure>)
    data class Failure(val op: PatchOp, val reason: String)

    fun apply(root: JsonObject, ops: List<PatchOp>): Result {
        var current: JsonObject = root
        val failures = mutableListOf<Failure>()
        for (op in ops) {
            when (val outcome = applyOne(current, op)) {
                is OneResult.Ok -> current = outcome.root
                is OneResult.Err -> failures += Failure(op, outcome.reason)
            }
        }
        return Result(current, failures)
    }

    /** JSON Pointer segments with `~1` -> `/` and `~0` -> `~` unescaping. */
    fun parsePointer(path: String): List<String>? {
        if (path.isEmpty()) return emptyList()
        if (!path.startsWith("/")) return null
        return path.split("/").drop(1).map { it.replace("~1", "/").replace("~0", "~") }
    }

    private sealed interface OneResult {
        data class Ok(val root: JsonObject) : OneResult
        data class Err(val reason: String) : OneResult
    }

    private fun applyOne(root: JsonObject, op: PatchOp): OneResult {
        val segments = parsePointer(op.path)
            ?: return OneResult.Err("invalid pointer: ${op.path}")
        if (segments.isEmpty()) return OneResult.Err("empty pointer not supported")
        if (op.op != "remove" && op.value == null) {
            return OneResult.Err("${op.op} requires a value")
        }
        return when (val updated = update(root, segments, op)) {
            is UpdateResult.Ok -> when (updated.element) {
                is JsonObject -> OneResult.Ok(updated.element)
                else -> OneResult.Err("root must remain an object")
            }
            is UpdateResult.Err -> OneResult.Err(updated.reason)
        }
    }

    private sealed interface UpdateResult {
        data class Ok(val element: JsonElement) : UpdateResult
        data class Err(val reason: String) : UpdateResult
    }

    private fun update(node: JsonElement, segments: List<String>, op: PatchOp): UpdateResult {
        val key = segments.first()
        val isLeaf = segments.size == 1
        return when (node) {
            is JsonObject -> {
                if (isLeaf) {
                    applyLeafToObject(node, key, op)
                } else {
                    val child = node[key]
                        ?: return UpdateResult.Err("missing intermediate: $key")
                    when (val result = update(child, segments.drop(1), op)) {
                        is UpdateResult.Ok ->
                            UpdateResult.Ok(JsonObject(node + (key to result.element)))
                        is UpdateResult.Err -> result
                    }
                }
            }
            is JsonArray -> {
                val index = key.toIntOrNull()
                    ?: return UpdateResult.Err("non-numeric array index: $key")
                if (index !in node.indices) {
                    return UpdateResult.Err("array index $index out of bounds (size ${node.size})")
                }
                if (isLeaf) {
                    applyLeafToArray(node, index, op)
                } else {
                    when (val result = update(node[index], segments.drop(1), op)) {
                        is UpdateResult.Ok -> UpdateResult.Ok(
                            JsonArray(node.mapIndexed { i, e -> if (i == index) result.element else e })
                        )
                        is UpdateResult.Err -> result
                    }
                }
            }
            else -> UpdateResult.Err("cannot traverse into primitive at: $key")
        }
    }

    private fun applyLeafToObject(node: JsonObject, key: String, op: PatchOp): UpdateResult =
        when (op.op) {
            "replace", "add" ->
                UpdateResult.Ok(JsonObject(node + (key to op.value!!)))
            "remove" ->
                if (key in node) UpdateResult.Ok(JsonObject(node - key))
                else UpdateResult.Err("remove of missing key: $key")
            else -> UpdateResult.Err("unsupported op: ${op.op}")
        }

    private fun applyLeafToArray(node: JsonArray, index: Int, op: PatchOp): UpdateResult =
        when (op.op) {
            // add-on-array intentionally behaves like replace: never grow (see class doc)
            "replace", "add" -> UpdateResult.Ok(
                JsonArray(node.mapIndexed { i, e -> if (i == index) op.value!! else e })
            )
            "remove" -> UpdateResult.Ok(
                JsonArray(node.filterIndexed { i, _ -> i != index })
            )
            else -> UpdateResult.Err("unsupported op: ${op.op}")
        }
}
