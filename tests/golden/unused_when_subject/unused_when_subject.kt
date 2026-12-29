// P-830: the variable of a `when` that no branch needs in Go: `switch r.(type)`, without a name for the value
sealed class Res<out T>
class Ok<T>(val value: T) : Res<T>()
class Err(val message: String) : Res<Nothing>()

fun make(n: Int): Res<Int> {
    println("make $n")
    return if (n > 0) Ok(n) else Err("e$n")
}

fun main() {
    when (val r: Res<Int> = make(1)) {
        is Ok -> r.value.let { x -> 5 }
        is Err -> r.message.let { y -> 6 }
    }
    val n = when (val r = make(0)) {
        is Ok -> r.value.let { x -> 5 }
        is Err -> r.message.let { y -> 6 }
    }
    println(n)
    when (val r = make(2)) {
        is Ok -> r.value
        is Err -> println(r.message)
    }
    when (val r = make(0)) {
        is Ok -> r.value
        is Err -> println(r.message)
    }
    when (val r: Any = make(3)) {
        is Ok<*> -> println("ok")
        is String -> r.length
    }
    when (val r = n + 1) {
        7 -> println("seven")
        else -> println("other")
    }
}
