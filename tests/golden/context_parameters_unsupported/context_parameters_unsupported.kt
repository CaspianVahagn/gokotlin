// P-810: what Kotlin says about the use of context parameters (the first errors of a compile; see also context_parameters_positions_unsupported).
class Log { fun add(s: String) = println(s) }
context(l: Log) fun work() { l.add("w") }
context(l: Log = Log()) fun def() { }
context(l: Log) val stored: Int = 1

fun main() {
    work()
    context(Log(), Log()) { work() }
    with(Log()) { work(1) }
}
