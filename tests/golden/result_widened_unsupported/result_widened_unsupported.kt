// P-744: a `Result` whose value has another Go type that the value cannot be converted to is a diagnostic, not Go that does not type-check.
fun pair(r: Result<Pair<Any, Any>>) = println(r)

fun list(r: Result<List<Any>>) = println(r)

fun nested(r: Result<Result<Any>>) = println(r)

fun function(r: Result<() -> Any>) = println(r.isSuccess)

fun map(r: Result<Map<String, Any>>) = println(r)

fun pairs(rs: List<Result<Pair<Any, Any>>>) = println(rs)

fun main() {
    val a = Result.success(1 to 2)
    pair(a)
    val b = Result.success(listOf(1))
    list(b)
    val c = Result.success(Result.success(1))
    nested(c)
    val d = Result.success({ 1 })
    function(d)
    val e = Result.success(mapOf("a" to 1))
    map(e)
    pairs(listOf(a))
}

fun assigned() {
    var v: Result<Pair<Any, Any>> = Result.success("a" to "b")
    v = Result.success(1 to 2)
    println(v.getOrThrow().first + 1)
}
