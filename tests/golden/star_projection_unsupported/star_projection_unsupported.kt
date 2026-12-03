// Q113 (P-17): `is Box<*>` works (golden star_projection); `is Box<Int>` is impossible, the type argument is erased as on the JVM (ADR-0021).
class Box<T>(val v: T)

fun isIntBox(x: Any): Boolean = x is Box<Int>

fun main() {
    println(isIntBox(Box(1)))
}
