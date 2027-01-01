// P-884: Kotlin starts the class after the arguments when one of them is a `suspend` call
import kotlinx.coroutines.*
fun log(s: String): Int { println(s); return s.length }
class A(val n: Int) { companion object { init { println("A") } } }
class B(val n: Int) { companion object { init { println("B") } } }
class C(val n: Int) { companion object { init { println("C") } } }
suspend fun s(x: String): Int { delay(1); return log(x) }
suspend fun t(x: String): Int = log(x)
fun main() = runBlocking { println(A(s("sa")).n); println(B(t("sb")).n); println(C(log("plain")).n) }
