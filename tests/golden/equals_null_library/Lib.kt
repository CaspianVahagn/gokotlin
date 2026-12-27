package lib

// P-712: a library whose class has an equals that is true for null, compiled alone: its header says so
interface Shape

class Yes(val n: Int) : Shape {
    override fun equals(other: Any?): Boolean {
        println("Yes$n equals $other")
        return other == null || other is Yes && other.n == n
    }

    override fun hashCode() = 0
}

/** Not in the header. */
private class Hidden : Named {
    override fun equals(other: Any?) = other == null
    override fun hashCode() = 1
}

interface Named

fun hidden(): Named = Hidden()

fun none(): Named? = null

inline fun <T> same(a: T, b: T) = a == b
