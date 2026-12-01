class Circle(val r: Double)
class Dog(val name: String)

interface Named {
    fun label(): String
}

class Cat(val name: String) : Named {
    override fun label(): String = "cat " + name
}

fun kind(a: Any): String = if (a is Circle) "circle " + a.r else if (a is String) "string " + a else "other"

fun probe(x: Any) {
    println(x is Int)
    println(x is Long)
    println(x is String)
    println(x as? Int)
    println(x is Named)
    println(kind(x))
}

fun asNamed(x: Any): String = (x as Named).label()

fun circleOf(x: Any): Double? = (x as? Circle)?.r

fun intOf(x: Any): Int = x as Int

fun narrowed(x: Any) {
    if (x is Circle) println(x.r)
    if (x is Int && intOf(x) > 2) println("big int")
    if (x is Circle) println("circle") else println("not a circle")
}

fun main() {
    probe(3)
    probe(3L)
    probe("kt")
    probe(Circle(2.0))
    probe(Cat("tom"))
    println(asNamed(Cat("tom")))
    println(circleOf(Circle(2.0)))
    println(circleOf(Dog("rex")))
    narrowed(Circle(2.0))
    narrowed(5)
    narrowed(Dog("x"))
    println(intOf(3) + 1)
    showLambda()
    finalOperands()
    onlyFoldedRead()
}

interface Node
class Pair2(val x: Int) : Node

fun madePair(): Pair2 {
    println("made")
    return Pair2(5)
}

fun finalOperands() {
    println(Pair2(1) is Node)
    println(Pair2(1) !is Node)
    val p = Pair2(4)
    println(p is Node)
    println(p is Pair2)
    println(p is Any)
    println(madePair() is Node)
    println(madePair() !is Node)
}

fun narrowedInLambda(x: Any): () -> String = { if (x is Circle) "lambda circle " + x.r else "lambda other" }

fun showLambda() {
    println(narrowedInLambda(Circle(1.5))())
    println(narrowedInLambda(7)())
}

fun onlyFoldedRead() {
    val q = Pair2(7)
    println(q is Node)
}
