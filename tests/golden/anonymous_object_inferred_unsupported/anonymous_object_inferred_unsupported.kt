// P-580: an object that shares a `var` is made once for each copy of its lambda; a type around two copies that needs the members of the object itself has no name for it
inline fun <T> twice(f: () -> T): List<T> = listOf(f(), f())

fun main() {
    var n = 0
    println(twice { object { fun bump(): Int { n++; return n } } }.map { it.bump() })
}
