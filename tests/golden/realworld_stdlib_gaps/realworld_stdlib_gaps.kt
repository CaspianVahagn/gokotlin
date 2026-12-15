import go.strconv.*
import go.time.Millisecond
import go.time.times

// P-318: papercuts of the gokt-realword port

fun main() {
    // RW-05: a StringBuilder in a template, toString of an exception
    val sb = StringBuilder()
    sb.append("ab")
    sb.append(3)
    println("sb=$sb")
    val e = IllegalStateException("boom")
    println(e.toString())
    println("e=$e")

    // RW-06: addAll / removeAll / retainAll of a set
    val s = HashSet<Long>()
    s.addAll(listOf(1L, 2L, 3L, 4L))
    s.removeAll(listOf(1L))
    s.retainAll(listOf(2L, 3L, 9L))
    println(s.size)
    println(s.contains(2L))
    println(s.contains(4L))

    // RW-08: a member import of the constant is enough
    val d = 50 * Millisecond
    println(d.toLong())

    // RW-12: the message of a GoError is a String
    try {
        atoi("x")
    } catch (err: GoError) {
        println(err.message)
    }
}
