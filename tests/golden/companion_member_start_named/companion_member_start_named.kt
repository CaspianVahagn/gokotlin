// P-887: named arguments in another order than the parameters: the receiver of the companion is a temporary in Kotlin's tree, and none in Go
fun log(s: String): Int { println(s); return s.length }
fun boom(s: String): Int = throw IllegalStateException(s)

class Own {
    companion object {
        init { println("Own") }
        fun g(a: Int, b: Int = 3, c: Int = log("default c")) = a * 100 + b * 10 + c
        fun self() = g(b = log("self b"), a = log("self aa"))
    }

    fun member() = g(b = log("member b"), a = log("member aa"))
}

class Skip { companion object { init { println("Skip") }; fun g(a: Int, b: Int = 3, c: Int = log("default c")) = a * 100 + b * 10 + c } }
class Plain { companion object { fun g(a: Int, b: Int) = a * 100 + b } }
enum class En { A; companion object { init { println("En") }; fun g(a: Int, b: Int) = a * 100 + b } }

interface Shape { fun area(w: Int, h: Int) = w * h }
class Sq { companion object : Shape { init { println("Sq") }; fun own(a: Int, b: Int) = a * 10 + b } }
class Sq2 { companion object : Shape { init { println("Sq2") } } }

fun main() {
    println(Own.g(b = log("b"), a = log("aa")))
    println(Own.self())
    println(Own().member())
    println(Skip.g(c = log("c"), a = log("aa")))
    println(Plain.g(b = log("b"), a = log("aa")))
    println(En.g(b = log("b"), a = log("aa")))
    println(Sq.own(b = log("b"), a = log("aa")))
    println(Sq2.area(h = log("h"), w = log("ww")))
}
