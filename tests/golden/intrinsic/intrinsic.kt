fun next(): String {
    println("next")
    return "hello"
}

// a package-level name equal to the package: the import gets an alias
private fun strings(): String = "mixed"

fun main() {
    println("a".uppercase())
    val s = "MiXed"
    println(s.lowercase() + "/" + s.uppercase())
    println(next().uppercase())
    println(strings().uppercase())
}
