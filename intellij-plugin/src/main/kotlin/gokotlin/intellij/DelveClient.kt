package gokotlin.intellij

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.BufferedReader
import java.io.Closeable
import java.io.IOException
import java.io.InputStreamReader
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class DelveException(message: String) : IOException(message)

/**
 * A client of Delve's JSON-RPC v2 API over TCP (ADR-0012). A copy of the small client of `gokt debug` (`cli/.../Debug.kt`, which cannot be used here: `:cli` drags in the
 * compiler), extended by what a debugger needs: replies are matched by `id` on a reader thread, so that `halt` can be sent while a `RPCServer.Command` (`continue`) is
 * still waiting for its reply, and the JSON is parsed with Gson (the platform provides it).
 */
class DelveClient private constructor(private val socket: Socket) : Closeable {
    private val pending = ConcurrentHashMap<Int, CompletableFuture<JsonElement>>()
    private val writeLock = Any()
    @Volatile private var nextId = 0
    @Volatile private var closed = false

    private val reader = Thread({
        try {
            val r = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            while (true) {
                val line = r.readLine() ?: break
                val obj = JsonParser.parseString(line).asJsonObject
                val future = pending.remove(obj["id"].asInt) ?: continue
                val error = obj["error"]
                if (error != null && !error.isJsonNull) future.completeExceptionally(DelveException(if (error.isJsonPrimitive) error.asString else error.toString()))
                else future.complete(obj["result"] ?: JsonObject())
            }
        } catch (_: Exception) {
        } finally {
            closed = true
            pending.values.forEach { it.completeExceptionally(IOException("dlv closed the connection")) }
            pending.clear()
        }
    }, "gokotlin-delve-reader").also { it.isDaemon = true; it.start() }

    /** Sends [method] (`RPCServer.State`) with its one parameter object; the future completes with `result` (an error reply fails it with [DelveException]). */
    fun callAsync(method: String, params: JsonObject = JsonObject()): CompletableFuture<JsonElement> {
        val future = CompletableFuture<JsonElement>()
        if (closed) { future.completeExceptionally(IOException("dlv closed the connection")); return future }
        synchronized(writeLock) {
            val id = ++nextId
            pending[id] = future
            val request = JsonObject().apply {
                addProperty("method", method)
                add("params", JsonArray().apply { add(params) })
                addProperty("id", id)
            }
            try {
                socket.getOutputStream().write((request.toString() + "\n").toByteArray(Charsets.UTF_8))
                socket.getOutputStream().flush()
            } catch (e: IOException) { pending.remove(id); future.completeExceptionally(e) }
        }
        return future
    }

    /** [callAsync] and wait. `RPCServer.Command` `continue` blocks until the target stops: give it no timeout. */
    fun call(method: String, params: JsonObject = JsonObject(), timeoutSeconds: Long = 60): JsonObject {
        val future = callAsync(method, params)
        val result = try {
            if (timeoutSeconds <= 0) future.get() else future.get(timeoutSeconds, TimeUnit.SECONDS)
        } catch (e: java.util.concurrent.ExecutionException) { throw (e.cause as? IOException) ?: IOException(e.cause) }
        return result.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
    }

    override fun close() { closed = true; try { socket.close() } catch (_: IOException) {} }

    companion object {
        fun connect(address: String): DelveClient =
            DelveClient(Socket(address.substringBeforeLast(':').trim('[', ']').ifEmpty { "127.0.0.1" }, address.substringAfterLast(':').toInt()))
    }
}

/** Where the target is: `currentThread` of Delve's state, plus how it stopped. */
class DelveStop(
    val goroutineId: Long,
    val file: String?,
    val line: Int,
    val function: String?,
    /** the Delve id of the breakpoint that was hit; null for a step, a halt or an exit; negative ids are Delve's own (panic, fatal throw) */
    val breakpointId: Int?,
    val exited: Boolean,
    val exitStatus: Int,
) {
    companion object {
        /** From a reply that holds a `State` (`Command`) or is one. */
        fun of(result: JsonObject): DelveStop {
            val state = result["State"]?.takeIf { it.isJsonObject }?.asJsonObject ?: result
            val thread = state["currentThread"]?.takeIf { it.isJsonObject }?.asJsonObject
            val goroutine = state["currentGoroutine"]?.takeIf { it.isJsonObject }?.asJsonObject
            val bp = thread?.get("breakPoint")?.takeIf { it.isJsonObject }?.asJsonObject
            return DelveStop(
                goroutineId = goroutine?.get("id")?.asLong ?: thread?.get("goroutineID")?.asLong ?: -1,
                file = thread?.get("file")?.asString,
                line = thread?.get("line")?.asInt ?: 0,
                function = thread?.get("function")?.takeIf { it.isJsonObject }?.asJsonObject?.get("name")?.asString,
                breakpointId = bp?.get("id")?.asInt,
                exited = state["exited"]?.asBoolean ?: false,
                exitStatus = state["exitStatus"]?.asInt ?: 0,
            )
        }
    }
}

/** A frame of a stack. [depth] is only set on the start frame of a stepping command: the number of frames of the stack there (0: unknown). */
class DelveFrame(val index: Int, val file: String, val line: Int, val function: String, val depth: Int = 0)

class DelveVariable(
    val name: String,
    val type: String,
    val value: String,
    val unreadable: String,
    val children: List<DelveVariable>,
    /** the address of the value in the target (0 when Delve gives none) */
    val address: Long = 0,
    /** the length of a slice, array, map or string; -1 when it has none */
    val length: Long = -1,
) {
    /** What the debugger shows as the value: Delve's text, or a one-line summary for structures. */
    val display: String
        get() = when {
            unreadable.isNotEmpty() -> "<unreadable: $unreadable>"
            value.isNotEmpty() -> value
            children.isNotEmpty() -> "{${children.take(3).joinToString(", ") { "${it.name}=${it.value.ifEmpty { "…" }}" }}${if (children.size > 3) ", …" else ""}}"
            else -> ""
        }

    companion object {
        fun of(v: JsonObject): DelveVariable = DelveVariable(
            name = v["name"]?.asString ?: "",
            type = v["type"]?.asString ?: "",
            value = v["value"]?.asString ?: "",
            unreadable = v["unreadable"]?.asString ?: "",
            children = v["children"]?.takeIf { it.isJsonArray }?.asJsonArray?.map { of(it.asJsonObject) } ?: emptyList(),
            address = v["addr"]?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asLong }.getOrDefault(0L) } ?: 0L,
            length = v["len"]?.takeIf { it.isJsonPrimitive }?.asLong ?: -1L,
        )
    }
}
