// P-810: a callable reference to a declaration with context parameters needs a flag of kotlinc that gokt does not have.
class Log { fun add(s: String) = println(s) }
context(l: Log) fun work() { l.add("x") }
context(l: Log) fun outer(n: Int, s: String) { l.add("$n$s") }
context(l: Log) val size: Int get() = 1
context(l: Log) fun String.ext(n: Int) = l.add("$this$n")
class J { context(l: Log) fun run(n: Int) { l.add("run $n") } }

fun main() {
    with(Log()) {
        val a = ::work
        val b = ::outer
        val c = ::size
        val d = String::ext
        val e = J()::run
        val f = J::run
        a()
    }
}
