class Plain(val v: Int)

class Counter {
    var n = 0
}

open class Animal
class Dog : Animal()

interface Shape
class Sq(val side: Int) : Shape

fun main() {
    val p = Plain(1)
    val q = Plain(1)
    println(p.toString().startsWith("Plain@"))
    println(p.hashCode() == p.hashCode())
    println(p == q)
    println(p == p)
    println(p.toString() == p.toString())
    val c = Counter()
    println(c.toString().startsWith("Counter@"))
    println("$c".startsWith("Counter@"))
    val a: Any = c
    println(a.toString().startsWith("Counter@"))
    println(a.hashCode() == c.hashCode())
    val s: Shape = Sq(2)
    println(s.toString().startsWith("Sq@"))
    println(s.hashCode() == s.hashCode())
    val d: Animal = Dog()
    println(d.toString().startsWith("Dog@"))
    println(d.hashCode() == d.hashCode())
}
