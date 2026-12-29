// P-810: the positions where Kotlin 2.5 allows no context parameters.
class Log { fun add(s: String) = println(s) }
context(l: Log) class Holder
context(l: Log) interface I
context(l: Log) object O
class K { context(l: Log) constructor(n: Int) }
context(l: Log) typealias T = Int
context(l: Log) val lazyOne: Int by lazy { 1 }
enum class E { context(l: Log) A }
class P { val x: Int context(l: Log) get() = 1 }
class Q { context(l: Log) init { } }
fun main() { context(l: Log) val z = 1; }
