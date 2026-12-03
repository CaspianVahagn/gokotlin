package gokotlin.intellij

/**
 * Exception breakpoints on top of Delve (S8-11, ADR-0027, option (a): no rt hook, release output untouched).
 *
 * - **Thrown** (caught or not): a Delve breakpoint on `runtime.(*_panic).start` with the condition `p.arg != nil`. Every `panic(...)` of generated code (`throw`, the `NullPointerException`
 *   of `!!`, `check`, ...) and every runtime error goes through it with the panic value in `p.arg` (`runtime.gopanic` itself does not show its argument in an optimised runtime).
 *   `deferreturn` calls it with a nil `arg`: the condition drops those. The class filter is checked by the plugin on the embedding chain of the value ([chain]).
 * - **Uncaught only**: a breakpoint on `rt.Uncaught` (ADR-0008: `defer rt.Uncaught()` of every `main`) with the condition `runtime.curg._panic != nil`. The panicking frames are still on the
 *   stack there (Go runs deferred calls on top of them), so the stop is moved to the `throw` line ([GoktFrames.throwSite]).
 * - A re-panic of the same exception (the `default: panic(r)` of a non-matching catch, ADR-0008) is the same object: it is reported once ([Dedupe]).
 */
object GoktExceptions {
    const val THROWN_FUNCTION = "runtime.(*_panic).start"
    const val THROWN_CONDITION = "p.arg != nil"
    /** The import path of the runtime package (ADR-0022, S8-15): the Go type and function names of `rt` carry it. */
    const val RT_PACKAGE = "github.com/CaspianVahagn/gokotlin/rt"
    const val UNCAUGHT_FUNCTION = "$RT_PACKAGE.Uncaught"
    const val UNCAUGHT_CONDITION = "runtime.curg._panic != nil"

    /** The expression that reads the panic value at each of the two stops. */
    const val THROWN_VALUE = "p.arg"
    const val UNCAUGHT_VALUE = "runtime.curg._panic.arg"

    /**
     * The Kotlin classes of the panic value [arg] (an `interface{}` variable), the most specific first: `IllegalStateException`, `RuntimeException`, `Exception`, `Throwable`.
     * Read off the embedding chain: `IllegalStateExceptionBase` embeds `RuntimeExceptionBase` embeds ... `ThrowableBase` (a final user class embeds the base of its superclass
     * directly). A runtime error (not a Throwable) is mapped as `rt.ToThrowable` does; any other value is a `RuntimeException` there.
     */
    fun chain(arg: DelveVariable): List<String> {
        val value = generateSequence(arg) { if (it.type.startsWith("*") || it.children.size == 1 && it.children[0].name == "data") it.children.firstOrNull() else null }.last()
        val type = if (arg.type == "interface {}" || arg.type == "any") dynamicType(arg) else arg.type
        if (type.startsWith("runtime.") || type.startsWith("*runtime.")) return runtimeError(type, value).let { it + listOf("RuntimeException", "Exception", "Throwable") }
        if (!GoktValues.isThrowable(value) && !value.children.any { it.name.endsWith("Base") }) return listOf(GoktValues.className(type), "RuntimeException", "Exception", "Throwable").distinct()
        val names = ArrayList<String>()
        names += GoktValues.className(value.type)
        var cur = value
        while (true) {
            val parent = cur.children.firstOrNull { it.name.endsWith("Base") && it.type.endsWith("Base") } ?: break
            names += GoktValues.className(parent.type)
            cur = parent
        }
        return names.distinct()
    }

    private fun dynamicType(arg: DelveVariable): String = arg.children.firstOrNull()?.type ?: arg.type

    private fun runtimeError(type: String, value: DelveVariable): List<String> {
        val text = value.value
        return when {
            type.contains("boundsError") -> listOf("IndexOutOfBoundsException")
            text.contains("nil pointer dereference") -> listOf("NullPointerException")
            text.contains("divide by zero") -> listOf("ArithmeticException")
            text.contains("interface conversion") -> listOf("ClassCastException")
            else -> emptyList()
        }
    }

    /** Does an exception breakpoint with class filter [filter] (blank: any; a simple or qualified Kotlin name) match the panic value of [chain]? */
    fun matches(filter: String, chain: List<String>): Boolean {
        val wanted = filter.trim().substringAfterLast('.')
        return wanted.isEmpty() || wanted in chain || wanted == "Any"
    }

    /** Reports a thrown exception once, however often it is re-panicked while it unwinds: remembers the object address (a pointer to the struct) per goroutine. */
    class Dedupe {
        private val last = HashMap<Long, Long>()

        /** True the first time [address] is seen on [goroutine] since [forget]. */
        @Synchronized fun first(goroutine: Long, address: Long): Boolean {
            if (address == 0L) return true
            val repeated = last[goroutine] == address
            last[goroutine] = address
            return !repeated
        }

        @Synchronized fun forget(goroutine: Long) { last.remove(goroutine) }
    }

    /** The address of the object a panic value points to, for [Dedupe]: the pointer of the interface's data word. */
    fun objectAddress(arg: DelveVariable): Long {
        val data = arg.children.firstOrNull() ?: return 0
        return data.value.toLongOrNull() ?: data.children.firstOrNull()?.address ?: 0
    }
}
