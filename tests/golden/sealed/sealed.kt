sealed interface Expr
sealed interface Bin : Expr
class Num(val v: Int) : Expr
class Add(val l: Expr, val r: Expr) : Bin
class Mul(val l: Expr, val r: Expr) : Bin
class Neg(val e: Expr) : Expr
object Nil : Expr

fun eval(e: Expr): Int = when (e) {
    is Num -> e.v
    is Add -> eval(e.l) + eval(e.r)
    is Mul -> eval(e.l) * eval(e.r)
    is Neg -> -eval(e.e)
    Nil -> 0
}

fun isBinary(e: Expr): Boolean = when (e) {
    is Bin -> true
    is Num, is Neg -> false
    Nil -> false
}

fun opName(b: Bin): String = when (b) {
    is Add -> "add"
    is Mul -> "mul"
}

fun show(e: Expr) {
    when (e) {
        is Num -> println("num " + e.v)
        is Neg -> println("neg")
        Nil -> println("nil")
        is Bin -> println("binary " + opName(e))
    }
}

sealed class Token(val pos: Int) {
    fun where(): String = "at " + pos
}

class Word(p: Int, val text: String) : Token(p)
class Punct(p: Int, val ch: Char) : Token(p)

fun describe(t: Token): String = when (t) {
    is Word -> "word " + t.text + " " + t.where()
    is Punct -> "punct " + t.ch + " " + t.where()
}

fun signOf(e: Expr): Int {
    when (e) {
        is Num -> return 1
        is Add -> return 2
        is Mul -> return 3
        is Neg -> return 4
        Nil -> return 0
    }
}

fun main() {
    val e = Add(Num(1), Mul(Num(2), Neg(Num(3))))
    println(eval(e))
    println(isBinary(e))
    println(isBinary(Num(4)))
    show(e)
    show(Neg(Nil))
    show(Nil)
    println(describe(Word(1, "hi")))
    println(describe(Punct(2, '+')))
    println(signOf(Mul(Num(1), Num(1))) + signOf(Nil))
}
