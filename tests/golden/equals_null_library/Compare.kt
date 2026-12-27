package lib

// P-712: comparisons of a library that knows neither its own class nor one of the program; nothing in the header of this file
fun equal(a: Any?, b: Any?) = a == b

fun <T> has(xs: List<T>, x: T) = x in xs

fun <T> equalLists(a: List<T>, b: List<T>) = a == b

class Holder<T>(val value: T?) {
    fun holds(x: T?) = value == x
}
