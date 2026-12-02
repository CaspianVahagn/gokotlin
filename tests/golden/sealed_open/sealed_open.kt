sealed interface Node
open class Leaf(val n: Int) : Node
class Pair2(val a: Int) : Leaf(a)
class Tree(val l: Node, val r: Node) : Node
sealed class Box(val label: String) : Node
class Tagged(val t: String) : Box(t)

fun count(n: Node): Int = when (n) {
    is Leaf -> n.n
    is Tree -> count(n.l) + count(n.r)
    is Box -> 1
}

fun main() {
    val t = Tree(Pair2(3), Tagged("x"))
    println(count(t))
    println(count(Leaf(5)))
    println(count(Tagged("y")))
    println(t.l is Leaf)
}
