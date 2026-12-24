// P-471: the constructor of a value class that only stores its value is `return T(value)`; with `init` blocks the value is a variable

value class TopicName(val value: String) {
    companion object {
        fun of(s: String): TopicName? = if (s.isNotEmpty()) TopicName(s) else null
    }
}

value class Port(val number: Int) {
    init {
        require(number > 0) { "port $number" }
    }
}

enum class Reason(val code: Int) { OK(0), GONE(1), BUSY(2) }

// a return inside loops, `firstOrNull` of an enum's entries, with `finally`
fun reasonOf(code: Int): Reason? = Reason.entries.firstOrNull { it.code == code }

fun pairOf(sum: Int): Reason? {
    for (a in Reason.entries) {
        for (b in Reason.entries) {
            if (a.code + b.code == sum) return b
        }
    }
    return null
}

fun closing(code: Int): Reason? {
    for (r in Reason.entries) {
        try {
            if (r.code == code) return r
        } finally {
            println("checked $r")
        }
    }
    return null
}

fun main() {
    println(TopicName.of("a/b")?.value)
    println(TopicName.of("")?.value)
    println(Port(80).number)
    try {
        Port(0)
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    println("${reasonOf(1)} ${reasonOf(9)}")
    println("${pairOf(3)} ${pairOf(9)}")
    println("${closing(1)} ${closing(9)}")
}
