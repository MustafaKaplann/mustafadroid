package com.mustafadroid.app.core

import kotlinx.serialization.json.*

/**
 * Yapay zekâ asistanlarının araç çağırma protokolü (MCP), yalnız araçlar ve yalnız JSON yanıt.
 * Güncel sürüm (2026-07-28) her istekte sürümünü taşır; eskiler "initialize" ile başlar. İkisi de aynı adresten karşılanır.
 */
object Mcp {
    const val NOW = "2026-07-28"
    val old = listOf("2025-11-25", "2025-06-18", "2025-03-26")
    private const val META = "io.modelcontextprotocol/"

    class Tool(val name: String, val description: String, val inputs: List<String>)
    class Call(val tool: String, val args: Map<String, String>, /** Aracın sonucunu yanıt gövdesine çevirir. */ val finish: (text: String, failed: Boolean) -> String)
    class Out(val status: Int, val body: String, val call: Call? = null)

    fun inputs(text: String) = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun failure(id: JsonElement?, code: Int, message: String, data: JsonObject? = null) = buildJsonObject {
        put("jsonrpc", "2.0"); id?.let { put("id", it) }
        putJsonObject("error") { put("code", code); put("message", message); data?.let { put("data", it) } }
    }.toString()

    fun handle(r: HttpRequest, tools: List<Tool>, app: String): Out {
        // Tarayıcıdaki bir sayfa ev ağındaki telefona istek atamasın.
        if (r.headers["origin"] != null) return Out(403, failure(null, -32600, "Origin not allowed"))
        if (r.method != "POST") return Out(405, "")
        val m = runCatching { Json.parseToJsonElement(r.body) }.getOrNull() ?: return Out(400, failure(null, -32700, "Parse error"))
        val id = (m as? JsonObject)?.get("id")
        val method = ((m as? JsonObject)?.get("method") as? JsonPrimitive)?.contentOrNull ?: return Out(400, failure(id, -32600, "Invalid Request"))
        if (id == null) return Out(202, "")
        val params = m["params"] as? JsonObject ?: JsonObject(emptyMap())
        fun text(o: JsonObject?, k: String) = (o?.get(k) as? JsonPrimitive)?.contentOrNull

        val asked = text(params["_meta"] as? JsonObject, "${META}protocolVersion")
        val header = r.headers["mcp-protocol-version"]
        val modern = asked != null || "mcp-method" in r.headers
        fun unsupported(v: String?) = Out(400, failure(id, -32022, "Unsupported protocol version", buildJsonObject {
            putJsonArray("supported") { (listOf(NOW) + old).forEach { add(it) } }; put("requested", v)
        }))
        if (modern) {
            val name = text(params, "name")
            if (asked == null || header != asked || r.headers["mcp-method"] != method || (method == "tools/call" && r.headers["mcp-name"] != name))
                return Out(400, failure(id, -32020, "Header mismatch: headers must match the request body"))
            if (asked != NOW) return unsupported(asked)
        } else if (method != "initialize" && header != null && header !in old) return unsupported(header)

        val server = buildJsonObject { put("name", "mustafadroid"); put("version", app) }
        fun result(cached: Boolean = false, build: JsonObjectBuilder.() -> Unit) = buildJsonObject {
            put("jsonrpc", "2.0"); put("id", id)
            putJsonObject("result") {
                if (modern) { put("resultType", "complete"); if (cached) { put("ttlMs", 60_000); put("cacheScope", "private") } }
                build()
            }
        }.toString()

        return when (method) {
            "server/discover" -> if (!modern) Out(200, failure(id, -32601, "Method not found")) else Out(200, result(true) {
                putJsonArray("supportedVersions") { (listOf(NOW) + old).forEach { add(it) } }
                putJsonObject("capabilities") { putJsonObject("tools") {} }
                putJsonObject("_meta") { put("${META}serverInfo", server) }
            })
            "initialize" -> if (modern) Out(404, failure(id, -32601, "Method not found")) else Out(200, result {
                put("protocolVersion", text(params, "protocolVersion")?.takeIf { it in old } ?: old.first())
                putJsonObject("capabilities") { putJsonObject("tools") {} }
                put("serverInfo", server)
            })
            "ping" -> if (modern) Out(404, failure(id, -32601, "Method not found")) else Out(200, result {})
            "tools/list" -> Out(200, result(true) {
                putJsonArray("tools") { tools.sortedBy { it.name }.forEach { t -> addJsonObject {
                    put("name", t.name); put("description", t.description)
                    putJsonObject("inputSchema") {
                        put("type", "object")
                        if (t.inputs.isNotEmpty()) { putJsonObject("properties") { t.inputs.forEach { putJsonObject(it) { put("type", "string") } } }; putJsonArray("required") { t.inputs.forEach { add(it) } } }
                        put("additionalProperties", false)
                    }
                } } }
            })
            "tools/call" -> {
                val tool = tools.firstOrNull { it.name == text(params, "name") } ?: return Out(200, failure(id, -32602, "Unknown tool"))
                val finish = { answer: String, failed: Boolean -> result { putJsonArray("content") { addJsonObject { put("type", "text"); put("text", answer) } }; put("isError", failed) } }
                val given = params["arguments"] as? JsonObject ?: JsonObject(emptyMap())
                val missing = tool.inputs.filter { it !in given }
                // Tanımlanmamış bilgiler makroya geçmez.
                if (missing.isNotEmpty()) Out(200, finish("Missing input: ${missing.joinToString()}", true))
                else Out(200, "", Call(tool.name, tool.inputs.associateWith { k -> given.getValue(k).let { if (it is JsonPrimitive) it.contentOrNull.orEmpty() else it.toString() } }, finish))
            }
            else -> Out(if (modern) 404 else 200, failure(id, -32601, "Method not found"))
        }
    }
}
