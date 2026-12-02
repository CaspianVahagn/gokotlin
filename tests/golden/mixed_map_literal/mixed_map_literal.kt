fun describe(v: Any?): String = when (v) {
    is String -> "string $v"
    is Int -> "int $v"
    else -> "other"
}

fun main() {
    val body = mapOf("error" to "not found", "code" to 404)
    println(body.size)
    println(describe(body["error"]))
    println(describe(body["code"]))
    val items = listOf("a", 1, "b")
    println(items.size)
    println(describe(items[1]))
}
