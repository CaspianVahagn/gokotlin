// P-887: a suspend function of a companion, and an argument that suspends: the class starts first
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

fun log(s: String): Int { println(s); return s.length }
fun boom(s: String): Int = throw IllegalStateException(s)

suspend fun slow(s: String): Int { delay(1); return log(s) }

class Fun { companion object { init { println("Fun") }; suspend fun g(a: Int, b: Int = 1): Int { delay(1); return a * 10 + b } } }
class Arg { companion object { init { println("Arg") }; fun g(n: Int) = n; var v = 0 } }
class Value { companion object { init { println("Value") }; var v = 0 } }
class Reordered { companion object { init { println("Reordered") }; suspend fun g(a: Int, b: Int): Int { delay(1); return a * 10 + b } } }

fun main() = runBlocking {
    println(Fun.g(log("a")))
    println(Arg.g(slow("slow")))
    Value.v = slow("slow value")
    println(Value.v)
    println(Reordered.g(b = slow("b"), a = slow("aa")))
}
