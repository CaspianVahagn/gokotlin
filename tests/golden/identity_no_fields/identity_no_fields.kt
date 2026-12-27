// P-728: two instances of a class without fields are two objects, also where Go has one address for every value of size zero.
interface Shape { fun area(): Int }
class E
class S : Shape { override fun area() = 1 }
class G<T> { fun id(t: T) = t }
class Marker
val NONE = Marker()
val lockA = object {}
fun mk(): Any = object {}
fun sh(): Shape = object : Shape { override fun area() = 2 }
object Single : Shape { override fun area() = 3 }
sealed class Node
class Leaf : Node()

fun main() {
    val a = E()
    println(a == E())
    println(a === E())
    println(a !== E())
    println(a == a)
    println(setOf(E(), E()).size)
    println(mapOf(E() to 1, E() to 2).size)
    println(a.hashCode() == E().hashCode())
    println(E().toString() == E().toString())
    val l: List<Shape> = listOf(S(), S(), sh(), sh())
    println(l.distinct().size)
    println(l.indexOf(S()))
    println(S() in l)
    println(G<Int>() == G<Int>())
    println(NONE === Marker())
    println(NONE === NONE)
    println(mk() == mk())
    println(sh() === sh())
    val x: Any = Marker()
    val y: Any = x
    println(x == y)
    val ws = (1..3).map { object {} }
    println(ws.toSet().size)
    println(lockA == mk())
    class Loc
    println(Loc() == Loc())
    val seen = mutableSetOf<E>()
    repeat(3) { seen.add(E()) }
    println(seen.size)
    val leaf: Node = Leaf()
    println(leaf == Leaf())
    println(Single === Single)
    println(sh().area() + Single.area() + S().area() + G<Int>().id(1))
}
