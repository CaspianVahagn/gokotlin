class Rect(val w: Int, val h: Int) {
    var name: String = "rect"

    constructor(side: Int) : this(side, side) {
        name = "square"
        println("square ctor " + side)
    }

    constructor(w: Int, h: Int, name: String) : this(w, h) {
        this.name = name
    }

    constructor(label: String) : this(1, 1, label)

    fun area() = w * h
    fun describe() = name + " " + w + "x" + h
}

class Node(val value: Int) {
    var next: Node? = null
    lateinit var tag: String

    fun hasNext(): Boolean = next != null
}

class Account private constructor(val id: Int) {
    var balance: Int = 0

    constructor() : this(100) {
        println("default account")
    }

    internal fun audit() = id + balance
}

class Defaults(val a: Int, val b: Int = a * 2, val c: String = "c") {
    fun show() = "" + a + "," + b + "," + c
}

fun make(): Account = Account()

fun main() {
    val r = Rect(3, 4)
    println(r.describe())
    println(r.area())
    val s = Rect(5)
    println(s.describe())
    val t = Rect(2, 6, "wide")
    println(t.describe())
    val u = Rect("unit")
    println(u.describe())

    val n1 = Node(1)
    val n2 = Node(2)
    n1.next = n2
    n1.tag = "first"
    println(n1.tag)
    println(n1.hasNext())
    println(n2.hasNext())
    println(n1.next === n2)
    println(n1 == n2)
    println(n1 != null)

    val a = make()
    a.balance = 5
    println(a.audit())

    val d = Defaults(1)
    println(d.show())
    println(Defaults(1, 7).show())
    println(Defaults(1, c = "x").show())
}
