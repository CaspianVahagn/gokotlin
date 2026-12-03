package gokotlin.intellij

import com.google.gson.JsonObject
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

class DelveGoroutine(val id: Long, val file: String, val line: Int, val function: String)

/** What `RPCServer.CreateBreakpoint` is given (S8-11): a `.kt` file and line, or a Go function name, with Delve's condition and hit condition. */
class BreakpointRequest(
    val file: String? = null,
    val line: Int = 0,
    val functionName: String? = null,
    /** Go expression */
    val condition: String? = null,
    /** Delve hit condition, `>= 3` */
    val hitCondition: String? = null,
) {
    fun toJson(): JsonObject = JsonObject().apply {
        if (functionName != null) addProperty("functionName", functionName)
        if (file != null) { addProperty("file", file); addProperty("line", line) }
        if (!condition.isNullOrBlank()) addProperty("cond", condition)
        if (!hitCondition.isNullOrBlank()) addProperty("hitCond", hitCondition)
    }
}

/**
 * The control loop over a [DelveClient] (ADR-0012), free of IDE types so that it can be tested against a real Delve.
 *
 * Delve answers `RPCServer.Command` (`continue`, `next`, ...) only when the target stops, and it accepts no breakpoint change while the target runs. A breakpoint added or
 * removed while the program runs is therefore an [edit]: `halt`, apply every queued edit, `continue` again (unless the stop was a real one: a breakpoint hit or an exit).
 * All state changes go through one single-threaded executor, so edits made before a [resume] are applied before it.
 *
 * S8-11 (ADR-0027): a [Reviewer] looks at every stop before the listener hears of it and may issue the next command itself (step filters, log points, breakpoint scopes).
 */
class DelveSession(val client: DelveClient, private val listener: Listener) {
    /**
     * Looks at a stop before the listener hears of it: the step filter, a log point, a check the IDE has to make. Called on the thread that issued the command, with the
     * target stopped. A returned command (`step`, `next`, `stepOut`, `continue`) is issued at once and its stop is reviewed in turn; null delivers the stop.
     * [intent] is the command the user gave, [start] where the target was when it was given, [returnedFromLibrary] that the last command was a step out of library code.
     */
    fun interface Reviewer {
        fun review(stop: DelveStop, intent: String, start: DelveFrame?, returnedFromLibrary: Boolean): String?
    }

    interface Listener {
        /** The target stopped (breakpoint, step end, halt, Delve's panic breakpoint). */
        fun stopped(stop: DelveStop)
        /** The target ended. */
        fun exited(stop: DelveStop)
        fun failed(e: Exception)
    }

    @Volatile var reviewer: Reviewer? = null
    @Volatile private var lastStop: DelveStop? = null

    private val control = Executors.newSingleThreadExecutor { r -> Thread(r, "gokotlin-delve-control").also { it.isDaemon = true } }
    private val lock = Any()
    private val pending = ArrayList<() -> Any?>()
    private var running = false
    private var haltForEdit = false
    @Volatile private var finished = false

    /** Runs [action] while the target is stopped (now, or after a halt and before the program continues). */
    fun <T> edit(action: () -> T): CompletableFuture<T> {
        val result = CompletableFuture<T>()
        control.execute {
            synchronized(lock) {
                val task = { try { result.complete(action()) } catch (e: Throwable) { result.completeExceptionally(e) } }
                if (running) {
                    pending += task
                    if (!haltForEdit) { haltForEdit = true; client.callAsync("RPCServer.Command", JsonObject().apply { addProperty("name", "halt") }) }
                } else task()
            }
        }
        return result
    }

    /** `RPCServer.CreateBreakpoint` at an absolute file and a 1-based line; returns Delve's breakpoint id. */
    fun createBreakpoint(file: String, line: Int): CompletableFuture<Int> = createBreakpoint(BreakpointRequest(file = file, line = line))

    /** `RPCServer.CreateBreakpoint` for any kind of [request] (a line or a function, with condition and hit condition); returns Delve's breakpoint id. */
    fun createBreakpoint(request: BreakpointRequest): CompletableFuture<Int> = edit {
        val params = JsonObject().apply { add("Breakpoint", request.toJson()) }
        client.call("RPCServer.CreateBreakpoint", params)["Breakpoint"].asJsonObject["id"].asInt
    }

    fun clearBreakpoint(id: Int): CompletableFuture<Unit> = edit {
        client.call("RPCServer.ClearBreakpoint", JsonObject().apply { addProperty("Id", id) }); Unit
    }

    /** The Go functions whose name matches the regular expression [filter] (`RPCServer.ListFunctions`), sorted. */
    fun listFunctions(filter: String): CompletableFuture<List<String>> = edit {
        client.call("RPCServer.ListFunctions", JsonObject().apply { addProperty("Filter", filter) })["Funcs"]?.takeIf { it.isJsonArray }?.asJsonArray?.map { it.asString }?.sorted() ?: emptyList()
    }

    /** `continue`, `next`, `step`, `stepOut`: the listener is told when the target stops. */
    fun resume(command: String) {
        control.execute { synchronized(lock) { if (!running && !finished) { drainLocked(); startLoop(command) } } }
    }

    /** Asks a running target to stop (the Pause button); the listener gets the stop. */
    fun halt() { client.callAsync("RPCServer.Command", JsonObject().apply { addProperty("name", "halt") }) }

    private fun startLoop(first: String) {
        running = true
        val intent = first
        val start = lastStop?.let { DelveFrame(0, it.file ?: "", it.line, it.function ?: "", depth = try { stack(it.goroutineId, 256).size } catch (e: Exception) { 0 }) }
        Thread({
            var name = first
            var returnedFromLibrary = false
            while (true) {
                val stop = try {
                    DelveStop.of(client.call("RPCServer.Command", JsonObject().apply { addProperty("name", name) }, timeoutSeconds = 0))
                } catch (e: Exception) {
                    synchronized(lock) { running = false }
                    if (!finished) listener.failed(e)
                    return@Thread
                }
                val edited = synchronized(lock) {
                    val realStop = stop.breakpointId != null || stop.exited
                    if (haltForEdit && !realStop) { haltForEdit = false; drainLocked(); name = "continue"; true } else false
                }
                if (edited) continue
                if (!stop.exited && !finished) {
                    val next = try { reviewer?.review(stop, intent, start, returnedFromLibrary) } catch (e: Exception) { null }
                    if (next != null) {
                        synchronized(lock) { if (haltForEdit) { haltForEdit = false; drainLocked() } }
                        returnedFromLibrary = next == "stepOut" && intent != "stepOut"
                        name = next
                        continue
                    }
                }
                synchronized(lock) { haltForEdit = false; running = false; drainLocked() }
                lastStop = stop
                if (stop.exited) { finished = true; listener.exited(stop) } else if (!finished) listener.stopped(stop)
                return@Thread
            }
        }, "gokotlin-delve-command").also { it.isDaemon = true }.start()
    }

    private fun drainLocked() { val tasks = pending.toList(); pending.clear(); tasks.forEach { it() } }

    fun stack(goroutineId: Long, depth: Int = 50): List<DelveFrame> {
        val params = JsonObject().apply { addProperty("Id", goroutineId); addProperty("Depth", depth) }
        val locations = client.call("RPCServer.Stacktrace", params)["Locations"]?.asJsonArray ?: return emptyList()
        return locations.mapIndexed { i, e ->
            val l = e.asJsonObject
            DelveFrame(i, l["file"]?.asString ?: "", l["line"]?.asInt ?: 0, l["function"]?.takeIf { it.isJsonObject }?.asJsonObject?.get("name")?.asString ?: "?")
        }
    }

    private fun scope(goroutineId: Long, frame: Int) = JsonObject().apply { addProperty("GoroutineID", goroutineId); addProperty("Frame", frame) }

    private fun loadConfig(recurse: Int) = JsonObject().apply {
        addProperty("FollowPointers", true); addProperty("MaxVariableRecurse", recurse); addProperty("MaxStringLen", 128)
        addProperty("MaxArrayValues", 64); addProperty("MaxStructFields", -1)
    }

    /** The arguments and then the local variables of frame [frame] of [goroutineId]. */
    fun variables(goroutineId: Long, frame: Int, recurse: Int = 1): List<DelveVariable> = frameVariables(goroutineId, frame, recurse).let { it.first + it.second }

    /** The arguments and the local variables of frame [frame] of [goroutineId], apart. */
    fun frameVariables(goroutineId: Long, frame: Int, recurse: Int = 1): Pair<List<DelveVariable>, List<DelveVariable>> {
        val params = JsonObject().apply { add("Scope", scope(goroutineId, frame)); add("Cfg", loadConfig(recurse)) }
        fun list(method: String, key: String) = client.call(method, params)[key]?.takeIf { it.isJsonArray }?.asJsonArray?.map { DelveVariable.of(it.asJsonObject) } ?: emptyList()
        return list("RPCServer.ListFunctionArgs", "Args") to list("RPCServer.ListLocalVars", "Variables")
    }

    /** The goroutines (`RPCServer.ListGoroutines`) with the place each one is at: the user location where it has one. */
    fun goroutines(max: Int = 100): List<DelveGoroutine> {
        val reply = client.call("RPCServer.ListGoroutines", JsonObject().apply { addProperty("Start", 0); addProperty("Count", max) })
        return reply["Goroutines"]?.takeIf { it.isJsonArray }?.asJsonArray?.map {
            val g = it.asJsonObject
            val loc = (g["userCurrentLoc"] ?: g["currentLoc"])?.takeIf { l -> l.isJsonObject }?.asJsonObject
            DelveGoroutine(
                g["id"].asLong,
                loc?.get("file")?.asString.orEmpty(),
                loc?.get("line")?.asInt ?: 0,
                loc?.get("function")?.takeIf { f -> f.isJsonObject }?.asJsonObject?.get("name")?.asString.orEmpty(),
            )
        } ?: emptyList()
    }

    /** Evaluates the Go expression [expression] in frame [frame] of [goroutineId] (`RPCServer.Eval`); a Delve error is a [DelveException]. */
    fun eval(goroutineId: Long, frame: Int, expression: String, recurse: Int = 1): DelveVariable {
        val params = JsonObject().apply { add("Scope", scope(goroutineId, frame)); addProperty("Expr", expression); add("Cfg", loadConfig(recurse)) }
        return DelveVariable.of(client.call("RPCServer.Eval", params)["Variable"].asJsonObject)
    }

    /** Kills the target (`Detach` with `Kill`) and closes the connection. */
    fun stop() {
        finished = true
        // a running target is halted first; whatever Delve answers, closing the connection and destroying the process (the caller) ends the session
        try {
            if (synchronized(lock) { running }) { halt(); Thread.sleep(100) }
            client.call("RPCServer.Detach", JsonObject().apply { addProperty("Kill", true) }, timeoutSeconds = 5)
        } catch (_: Exception) {}
        client.close()
        control.shutdown()
    }
}
