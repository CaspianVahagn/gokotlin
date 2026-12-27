// P-770: a property that Kotlin compares by identity leaves the data class without `equals` and `hashCode`; one report for each property
data class ByOrder(val by: Comparator<Int>, val name: String)

data class Callback(val name: String, val run: (Int) -> Int)

data class Resource(val closer: AutoCloseable?)

// the way out that the message names: both written in the class
data class Named(val by: Comparator<Int>, val name: String) {
    override fun equals(other: Any?) = other is Named && name == other.name
    override fun hashCode() = name.hashCode()
}

fun main() {
    val c = Comparator<Int> { a, b -> a - b }
    println(Named(c, "x") == Named(c, "x"))
}
