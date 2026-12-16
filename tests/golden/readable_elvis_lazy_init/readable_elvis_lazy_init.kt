// P-337 (MK-31): lazy initialisation `a ?: B().also { a = it }` is `s := a; if s == nil { s = NewB(); a = s }`; a plain elvis of a class, a collection or an
// interface the same, without the `else`. A box (`Int?`, `String?`), `?: return` and `?: throw` keep their forms.

class SegmentList {
    val items = ArrayList<String>()
}

interface Shape {
    fun area(): Int
}

class Square(val side: Int) : Shape {
    override fun area() = side * side
}

class Node {
    var src: SegmentList? = null
    var meta: HashMap<String, Int>? = null
    var count: Int? = null
    var name: String? = null
    var shape: Shape? = null
    val slots = arrayOfNulls<ArrayList<String>>(4)

    // a user `val`: it is the variable that the elvis assigns
    fun add(s: String): Int {
        val l = src ?: SegmentList().also { src = it }
        l.items.add(s)
        return l.items.size
    }

    // the value as a receiver: one temporary
    fun slot(h: Int, s: String) {
        (slots[h] ?: ArrayList<String>().also { slots[h] = it }).add(s)
    }

    // returned: the temporary is assigned, then returned
    fun metadata(): HashMap<String, Int> = meta ?: HashMap<String, Int>().also { meta = it }

    // a plain right side
    fun size(): Int {
        val l = src ?: SegmentList()
        return l.items.size
    }

    // an interface, the right side a class that implements it
    fun area(): Int {
        val s = shape ?: Square(3)
        return s.area()
    }

    // `also` that also reads `it` later and hands it to a lambda that runs after the elvis
    fun logged(): () -> Int {
        val l = src ?: SegmentList().also { src = it; it.items.add("first") }
        return { l.items.size }
    }

    // boxes keep their temporaries and `else`
    fun counted(): Int {
        val c = count ?: 7.also { count = it }
        return c
    }

    fun named(): String {
        val n = name ?: "anon".also { name = it }
        return n
    }

    // a jump on the right side
    fun first(): String {
        val l = src ?: return "none"
        return l.items[0]
    }

    // `run { }` with a local of the program: the local keeps its name
    fun built(): Int {
        val l = src ?: run {
            val made = SegmentList()
            made.items.add("made")
            src = made
            made
        }
        return l.items.size
    }
}

// the left side is a value that a chain hoists (a local of the inlined calls): the `val` still takes it, and is assigned after
fun firstBig(shapes: List<Shape>): Int {
    val s = shapes.filter { it.area() > 3 }.firstOrNull() ?: Square(1)
    return s.area()
}

// a `var` keeps the `else`
fun reassigned(n: Node): Int {
    var l = n.src ?: SegmentList()
    val before = l.items.size
    l = SegmentList()
    return before + l.items.size
}

// in a loop: one variable per iteration
fun lazyInLoop(): Int {
    var o: ArrayList<String>? = null
    for (i in 0..2) {
        val p = o ?: ArrayList<String>().also { o = it }
        p.add("y$i")
    }
    return o!!.size
}

fun main() {
    val n = Node()
    println(n.size())
    println(n.add("a"))
    println(n.add("b"))
    println(n.size())
    n.slot(1, "x")
    n.slot(1, "y")
    println(n.slots[1])
    println(n.slots[2])
    val m = n.metadata()
    m["k"] = 1
    println(n.metadata())
    println(n.area())
    n.shape = Square(2)
    println(n.area())
    println(n.first())
    val f = Node().logged()
    println(f())
    println(n.counted())
    println(n.counted())
    println(n.named())
    println(n.first())
    println(Node().built())
    println(Node().first())
    println(lazyInLoop())
    println(firstBig(listOf(Square(1), Square(3), Square(4))))
    println(firstBig(listOf()))
    println(reassigned(n))
}
