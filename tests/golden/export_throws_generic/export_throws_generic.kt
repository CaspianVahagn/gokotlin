// @Throws on a generic function and on a member of a generic final class (P-139, ADR-0030 #5): the wrapper has the type parameter list of the body and passes the type parameters on
import kotlinx.coroutines.*

class MissingException(message: String) : Exception(message)

@Throws(MissingException::class)
fun <T> first(xs: List<T>): T {
    if (xs.isEmpty()) throw MissingException("empty")
    return xs[0]
}

@Throws(MissingException::class)
fun <T : Any> require(x: T?, what: String): T = x ?: throw MissingException("missing $what")

@Throws(MissingException::class)
fun <A, B> pairedFirst(keys: List<A>, values: List<B>): B {
    if (keys.isEmpty()) throw MissingException("no key")
    return values[0]
}

@Throws
fun <T> dropFirst(xs: List<T>) {
    if (xs.isEmpty()) throw MissingException("nothing to drop")
}

@Throws(MissingException::class)
suspend fun <T> fetchFirst(xs: List<T>): T {
    delay(1)
    if (xs.isEmpty()) throw MissingException("empty")
    return xs[0]
}

class Box<T>(val item: T?) {
    @Throws(MissingException::class)
    fun get(): T = item ?: throw MissingException("empty box")

    @Throws(MissingException::class)
    suspend fun getLater(): T {
        delay(1)
        return get()
    }
}

fun main() {
    println(first(listOf(1, 2)))
    println(require("x", "name"))
    println(pairedFirst(listOf("a", "b"), listOf(1, 2)))
    println(Box("boxed").get())
    try {
        first(emptyList<String>())
    } catch (e: MissingException) {
        println("caught ${e.message}")
    }
    runBlocking {
        println(fetchFirst(listOf("later")))
        println(Box(7).getLater())
    }
}
