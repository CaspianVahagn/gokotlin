package gokotlin.intellij

import java.util.concurrent.ConcurrentHashMap

/**
 * Which hits of a line breakpoint are the user's (S8-11, ADR-0027). One Kotlin line can have Go code in several functions: a `try` or `runCatching` is a closure and a deferred
 * handler, all mapped to the line of the `try`, and the statement after the closure (`return _t1`) is the line of the body's last statement again. Delve sets the breakpoint at
 * all of them; the hits that are generated glue or a second sighting of the statement just reported are let through. Free of IDE types.
 */
class GoktStopReview(private val delve: DelveSession) {
    private val last = ConcurrentHashMap<Long, DelveStop>()

    /** True when the hit of a line breakpoint of [scope] at [stop] is to be shown to the user. */
    fun acceptLineHit(stop: DelveStop, scope: BreakpointScope): Boolean {
        val function = stop.function.orEmpty()
        val closure = GoktFrames.isClosure(function)
        if (closure) {
            // the wrapper of a try: its nearest user caller is on the same line
            val users = try { delve.stack(stop.goroutineId, 12).filter { GoktFrames.isUserFile(it.file) } } catch (e: Exception) { emptyList() }
            val caller = users.getOrNull(1)
            if (caller != null && caller.file == stop.file && caller.line == stop.line) return false
        }
        when (scope) {
            BreakpointScope.LINE -> if (closure) return false
            BreakpointScope.LAMBDA -> if (!closure) return false
            else -> {}
        }
        // the statement after the closure of a try, on the line the closure just stopped at
        val previous = last[stop.goroutineId]
        if (previous != null && previous.file == stop.file && previous.line == stop.line && previous.function != stop.function &&
            GoktFrames.isClosure(previous.function.orEmpty()) && GoktFrames.kotlinFunction(previous.function.orEmpty()) == GoktFrames.kotlinFunction(function)
        ) {
            last.remove(stop.goroutineId)
            return false
        }
        last[stop.goroutineId] = stop
        return true
    }
}
