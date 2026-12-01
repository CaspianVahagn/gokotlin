class ConfigError(m: String) : Exception(m)

fun load(name: String): Int {
    if (name.isEmpty()) throw ConfigError("empty name")
    return name.length
}

fun main() {
    println(load("abc"))
    try {
        println(load(""))
    } finally {
        println("cleanup")
    }
    println("unreachable")
}
