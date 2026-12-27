// P-693: a `toString` that writes, prints or throws keeps its place in a template also where the type does not show its class; so do `equals`, `hashCode` and `compareTo` in a later part
interface Shape

class Loud(val log: MutableList<String>) : Shape {
    override fun toString(): String {
        log.add("text")
        return "L${log.size}"
    }
}

open class Plain {
    override fun toString() = "Plain"
}

class Counting(val log: MutableList<String>) : Plain() {
    override fun toString(): String = super.toString() + log.apply { add("text") }.size
}

class Printing(val name: String) {
    override fun toString(): String {
        println("text of $name")
        return name
    }
}

class Failing {
    override fun toString(): String = throw IllegalStateException("no text")
}

/** Its generated `toString` runs that of [value]. */
data class Holder(val value: Any)

/** Runs a function value. */
class Lazily(val text: () -> String) {
    override fun toString() = text()
}

interface Renderer {
    fun render(): String
}

/** Runs an open function, whose body is in another class. */
class Rendered(val by: Renderer) {
    override fun toString() = by.render()
}

/** The text of an exception is made of its message. */
class Told(val log: MutableList<String>) : Exception() {
    override val message: String?
        get() {
            log.add("message")
            return "m${log.size}"
        }
}

/** Its members write what an earlier part shows. */
class Noted(val n: Int, val log: MutableList<String>) : Comparable<Noted> {
    override fun equals(other: Any?): Boolean {
        log.add("equals")
        return other is Noted && other.n == n
    }

    override fun hashCode(): Int {
        log.add("hash")
        return n
    }

    override fun compareTo(other: Noted): Int {
        log.add("compare")
        return n.compareTo(other.n)
    }
}

fun <T> generic(t: T, log: MutableList<String>) = "$t ${if (log.size > 0) "after" else "before"}"

fun <T : Shape> bounded(t: T, log: MutableList<String>) = "$t ${if (log.size > 0) "after" else "before"}"

fun line(make: (MutableList<String>) -> String) = println(make(mutableListOf()))

/** The `if` reads what the `toString` in front of it wrote. */
fun behindTypes() {
    line { log -> val a: Any = Loud(log); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a: Any? = Loud(log); "" + a + if (log.size > 0) "after" else "before" }
    line { log -> val a: Shape = Loud(log); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a: Plain = Counting(log); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> generic(Loud(log), log) }
    line { log -> bounded(Loud(log), log) }
    line { log -> val a: List<Any> = listOf(1, Loud(log)); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a = Holder(Loud(log)); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a: Any = 1 to Holder(Loud(log)); "$a ${if (log.size > 0) "after" else "before"}" }
    line { log -> val a: Exception = Told(log); "$a".length.toString() + " $a ${if (log.size > 1) "after" else "before"}" }
}

/** The body that writes is one of a lambda, an implementation or an object. */
fun behindCalls() {
    line { log -> val a = Lazily { log.add("text"); "lazily" }; "$a ${if (log.size > 0) "after" else "before"}" }
    line { log ->
        val a = Rendered(object : Renderer {
            override fun render(): String {
                log.add("text")
                return "rendered"
            }
        })
        "$a ${if (log.size > 0) "after" else "before"}"
    }
    var n = 0
    val counts: Any = object {
        override fun toString() = "n${++n}"
    }
    println("$counts ${if (n > 0) "after" else "before"}")
    // these only read the variable, which a later part writes
    val shows = object {
        override fun toString() = "n$n"
    }
    println("$shows ${if (n++ > 0) "after" else "before"} $shows")
    val reads = Lazily { "n$n" }
    println("$reads ${if (n++ > 0) "after" else "before"} $reads")
}

fun printed() {
    val p: Any = Printing("p")
    println("$p ${run { println("later"); 1 }}")
    println("$p ${1 + p.toString().length} ${if (p is Printing) p else null}")
}

/** The text of the first part fails before a later part fails, returns, prints or counts. */
fun failed(none: String?) {
    val a: Any = Failing()
    val f = Failing()
    var n = 0
    fun attempt(name: String, make: () -> String) = try {
        println("$name: ${make()}")
    } catch (e: IllegalStateException) {
        println("$name: ${e.message} $n")
    }
    attempt("throw") { "$a ${none ?: throw IllegalStateException("later")}" }
    attempt("throw, known class") { "$f ${none ?: throw IllegalStateException("later")}" }
    attempt("error") { "$a ${error("later")}" }
    attempt("error, plus") { "" + a + error("later") }
    attempt("return") { "$a ${none ?: return@attempt "returned"}" }
    attempt("print") { "$a ${run { println("later"); 1 }}" }
    attempt("count") { "$a ${n++}" }
    attempt("in a list") { "${listOf(a)} ${n++}" }
}

/** The list in front is text before a later part writes it. */
fun compared() {
    line { log -> val a = Noted(1, log); val b = Noted(2, log); "$log ${if (a == b) 1 else 2} $log" }
    line { log -> val a: Any = Noted(1, log); val b: Any = Noted(1, log); "$log ${if (a.equals(b)) 1 else 2} $log" }
    line { log -> val xs = listOf(Noted(1, log)); "$log ${if (Noted(1, log) in xs) 1 else 2} $log" }
    line { log -> val xs = listOf(Noted(2, log), Noted(1, log)); "$log ${if (xs.sorted()[0].n > 1) 1 else 2} $log" }
    line { log -> val a: Any = Noted(1, log); "$log ${if (a.hashCode() > 1) 1 else 2} $log" }
    line { log -> val a: Any = Loud(log); "$log ${if ("$a" == "L1") 1 else 2} $log" }
    line { log -> val a = Loud(log); "$log ${if (a.toString() == "L1") 1 else 2} $log" }
    line { log -> val xs = listOf(Loud(log)); "$log ${if (xs.joinToString() == "L1") 1 else 2} $log" }
}

fun main() {
    behindTypes()
    behindCalls()
    printed()
    failed(null)
    compared()
}
