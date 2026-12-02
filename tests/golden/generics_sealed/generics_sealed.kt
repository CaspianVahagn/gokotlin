sealed interface Maybe<T>

class Some<T>(val v: T) : Maybe<T>

class Nothing2<T> : Maybe<T>

fun <T> orElse(m: Maybe<T>, d: T): T = when (m) {
    is Some -> m.v
    is Nothing2 -> d
}

fun <T> show(m: Maybe<T>): String {
    return when (m) {
        is Some<T> -> "some " + m.v
        is Nothing2<T> -> "none"
    }
}

fun main() {
    println(orElse(Some(3), 0))
    println(orElse(Nothing2<Int>(), 7))
    println(show(Some("x")))
    println(show(Nothing2<String>()))
}
