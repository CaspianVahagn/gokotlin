// P-505: functions on SequenceScope and functions that take a block, in a library package and in the program that uses it (also compiled against the header of the library).
package lib

class Node<T>(val value: T, val left: Node<T>? = null, val right: Node<T>? = null)
suspend fun <T> SequenceScope<T>.walk(n: Node<T>?) { if (n == null) return; walk(n.left); yield(n.value); walk(n.right) }
suspend fun SequenceScope<String>.header(title: String): Int { yield(title); yield("=".repeat(title.length)); return title.length }
suspend inline fun <T> SequenceScope<T>.around(a: T, b: T, body: () -> Unit) { yield(a); body(); yield(b) }
suspend fun SequenceScope<Int>.safe(n: Int = 2) { try { for (i in 0..n) { yield(i); if (i == 2) throw IllegalStateException("safe") } } catch (e: IllegalStateException) { yield(-1) } }
interface Part { suspend fun SequenceScope<String>.lines(depth: Int) }
open class Section(val title: String, vararg val parts: Part) : Part {
    override suspend fun SequenceScope<String>.lines(depth: Int) { yield(" ".repeat(depth) + title); for (p in parts) with(p) { lines(depth + 1) } }
}
fun <T> build(n: Int, block: suspend SequenceScope<T>.(Int) -> Unit): Sequence<T> = sequence { for (i in 0 until n) block(i) }
class Recipe<T>(val block: suspend SequenceScope<T>.() -> Unit) { fun make(): Sequence<T> = sequence(block) }
fun Part.text(): Sequence<String> = sequence { lines(0) }
