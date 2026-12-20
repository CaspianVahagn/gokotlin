// P-401 (ADR-0057): the func type of a `fun interface` that a lambda is SAM-converted to is one more implementation, of the interface and of its
// superinterfaces: no such interface is closed. One without a conversion and with one implementing class is.

interface Named {
    fun name(): String
}

fun interface Rule : Named {
    fun check(x: Int): Boolean
    override fun name(): String = "rule"
}

// one class implements Rule, and a lambda is converted to it: two implementations
class Positive : Rule {
    override fun check(x: Int): Boolean = x > 0
}

// a fun interface without a SAM conversion, implemented by one class: closed
fun interface Format {
    fun format(x: Int): String
}

class Hex : Format {
    override fun format(x: Int): String = x.toString(16)
}

fun apply(r: Rule, n: Named, f: Format, x: Int): String = "${n.name()} ${r.check(x)} ${f.format(x)}"

fun main() {
    val even = Rule { it % 2 == 0 }
    println(apply(even, Positive(), Hex(), 10))
    println(apply(Positive(), even, Hex(), -3))
}
