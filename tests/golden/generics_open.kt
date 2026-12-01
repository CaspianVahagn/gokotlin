open class Wrapper<T>(val v: T) {
    open fun describe(): String = "wrapper " + show()
    fun show(): String = "" + v
    open fun get(): T = v
    fun twice(): String = describe() + "/" + describe()
}

class IntWrapper(n: Int) : Wrapper<Int>(n) {
    override fun get(): Int = v + 1
    override fun describe(): String = "int " + super.describe()
}

class Sub<T>(x: T, val tag: String) : Wrapper<T>(x) {
    override fun describe(): String = tag + ":" + show()
}

open class Mid<A, B>(a: A, val b: B) : Wrapper<A>(a) {
    constructor(a: A) : this(a, a as B)
    override fun describe(): String = "mid " + super.describe() + "," + b
}

class Leaf(s: String) : Mid<String, Int>(s, 3) {
    override fun get(): String = v + "!"
}

class Swap<A, B>(a: A, b: B) : Mid<B, A>(b, a)

abstract class Shape<T>(val name: String) {
    abstract fun area(): T
    open fun label(): String = name + "=" + area()
}

class Sq(val side: Int) : Shape<Int>("sq") {
    override fun area(): Int = side * side
}

class Const<T>(val value: T) : Shape<T>("const") {
    override fun area(): T = value
}

sealed class Result<T>
class Ok<T>(val value: T) : Result<T>()
class Fail<T>(val reason: String) : Result<T>()

fun <T> render(r: Result<T>): String = when (r) {
    is Ok -> "ok " + r.value
    is Fail -> "fail " + r.reason
}

fun <T> unwrap(w: Wrapper<T>): T = w.get()

fun probe(x: Any) {
    println(x is IntWrapper)
    println((x as? Wrapper<Int>) == null)
}

fun main() {
    val a = IntWrapper(4)
    println(a.describe())
    println(a.twice())
    println(a.get())
    val b = Sub("x", "tag")
    println(b.twice())
    println(unwrap(b))
    val leaf = Leaf("l")
    println(leaf.describe())
    println(leaf.get())
    println(unwrap(leaf))
    println(Swap(1, "s").twice())
    val w: Wrapper<String> = Wrapper("plain")
    println(w.describe())
    println(w is Sub<String>)
    probe(a)
    probe("str")
    val shapes: List<Shape<Int>> = listOf(Sq(3), Const(7))
    for (s in shapes) println(s.label())
    println(render(Ok(5)))
    println(render(Fail<Int>("bad")))
}
