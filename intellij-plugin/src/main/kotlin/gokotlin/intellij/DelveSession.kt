package gokotlin.intellij

import com.google.gson.JsonObject
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

/**
 * The control loop over a [DelveClient] (ADR-0012), free of IDE types so that it can be tested against a real Delve.
 *
 * Delve answers `RPCServer.Command` (`continue`, `next`, ...) only when the target stops, and it accepts no breakpoint change while the target runs. A breakpoint added or
 * removed while the program runs is therefore an [edit]: `halt`, apply every queued edit, `continue` again (unless the stop was a real one: a breakpoint hit or an exit).
 * All state changes go through one single-threaded executor, so edits made before a [resume] are applied before it.
 */
class DelveSession(val client: DelveClient, private val listener: Listener) {
    interface Listener {
        /** The target stopped (breakpoint, step end, halt, Delve's panic breakpoint). */
        fun stopped(stop: DelveStop)
        /** The target ended. */
        fun exited(stop: DelveStop)
        fun failed(e: Exception)
    }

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
    fun createBreakpoint(file: String, line: Int): CompletableFuture<Int> = edit {
        val params = JsonObject().apply { add("Breakpoint", JsonObject().apply { addProperty("file", file); addProperty("line", line) }) }
        client.call("RPCServer.CreateBreakpoint", params)["Breakpoint"].asJsonObject["id"].asInt
    }

    fun clearBreakpoint(id: Int): CompletableFuture<Unit> = edit {
        client.call("RPCServer.ClearBreakpoint", JsonObject().apply { addProperty("Id", id) }); Unit
    }

    /** `continue`, `next`, `step`, `stepOut`: the listener is told when the target stops. */
    fun resume(command: String) {
        control.execute { synchronized(lock) { if (!running && !finished) { drainLocked(); startLoop(command) } } }
    }

    /** Asks a running target to stop (the Pause button); the listener gets the stop. */
    fun halt() { client.callAsync("RPCServer.Command", JsonObject().apply { addProperty("name", "halt") }) }

    private fun startLoop(first: String) {
        running = true
        Thread({
            var name = first
            while (true) {
                val stop = try {
                    DelveStop.of(client.call("RPCServer.Command", JsonObject().apply { addProperty("name", name) }, timeoutSeconds = 0))
                } catch (e: Exception) {
                    synchronized(lock) { running = false }
                    if (!finished) listener.failed(e)
                    return@Thread
                }
                var again = false
                synchronized(lock) {
                    val realStop = stop.breakpointId != null || stop.exited
                    if (haltForEdit && !realStop) { haltForEdit = false; drainLocked(); name = "continue"; again = true }
                    else { haltForEdit = false; running = false; drainLocked() }
                }
                if (again) continue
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

    /** The arguments and then the local variables of frame [frame] of [goroutineId]. */
    fun variables(goroutineId: Long, frame: Int): List<DelveVariable> {
        val params = JsonObject().apply {
            add("Scope", JsonObject().apply { addProperty("GoroutineID", goroutineId); addProperty("Frame", frame) })
            add("Cfg", JsonObject().apply {
                addProperty("FollowPointers", true); addProperty("MaxVariableRecurse", 1); addProperty("MaxStringLen", 128)
                addProperty("MaxArrayValues", 64); addProperty("MaxStructFields", -1)
            })
        }
        fun list(method: String, key: String) = client.call(method, params)[key]?.takeIf { it.isJsonArray }?.asJsonArray?.map { DelveVariable.of(it.asJsonObject) } ?: emptyList()
        return list("RPCServer.ListFunctionArgs", "Args") + list("RPCServer.ListLocalVars", "Variables")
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
