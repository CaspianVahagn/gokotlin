// P-496: `runCatching` whose block never completes, and the operations on its `Result<Nothing>`
class Conf(val port: Int)
fun parse(s: String?): Conf = Conf(requireNotNull(s?.toIntOrNull()) { "no port in $s" })
fun kind(e: Throwable?): String = when (e) { is IllegalStateException -> "state ${e.message}"; is IllegalArgumentException -> "arg ${e.message}"; null -> "none"; else -> "other ${e.message}" }
fun main() {
    val r = runCatching { error("x") }
    println(r.isFailure); println(r.isSuccess); println(r.getOrNull()); println(kind(r.exceptionOrNull()))
    println(r.recover { 7 }.getOrNull()); println(r.recover { it.message }.getOrNull())
    println(r.map { 1 }.getOrNull()); println(kind(r.map { 1 }.exceptionOrNull()))
    println(r.mapCatching { 1 }.isFailure)
    println(r.getOrElse { "else ${it.message}" }); println(r.getOrDefault("d"))
    println(r.fold({ "ok" }, { "failed ${it.message}" }))
    r.onSuccess { println("never") }.onFailure { println("failed ${it.message}") }
    println(kind(runCatching { r.getOrThrow() }.exceptionOrNull()))
    println(kind(runCatching { requireNotNull(null as String?) }.exceptionOrNull()))
    println(kind(runCatching { requireNotNull(null as Int?) }.exceptionOrNull()))
    println(kind(runCatching { checkNotNull(null as Int?) }.exceptionOrNull()))
    println(kind(runCatching { requireNotNull(null as Int?) { "msg" } }.exceptionOrNull()))
    println(runCatching { requireNotNull(5 as Int?) }.getOrNull())
    println(runCatching { throw IllegalStateException("z") }.fold({ 1 }, { it.message }))
    println(runCatching<Int> { error("n") }.getOrDefault(3))
    println(runCatching { if (r.isFailure) error("a") else 5 }.getOrDefault(4))
    println(runCatching { runCatching { error("in") }.getOrThrow() }.exceptionOrNull()?.message)
    println("q".runCatching { error(this) }.exceptionOrNull()?.message)
    println(runCatching { null }.isSuccess)
    println(kind(runCatching { parse("p") }.exceptionOrNull())); println(parse("80").port)
    val f: () -> Nothing = { error("f") }
    println(kind(runCatching { f() }.exceptionOrNull())); println(kind(runCatching(f).exceptionOrNull()))
    println(run { runCatching { TODO("later") } }.exceptionOrNull() is NotImplementedError)
    println(kind(runCatching { listOf("1", "x").map { s -> runCatching { s.toInt() }.recover { error("bad $s") }.isSuccess } }.exceptionOrNull()))
}
