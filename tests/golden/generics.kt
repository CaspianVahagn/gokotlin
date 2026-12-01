class Box<T>(val v: T) {
    fun get(): T = v
    fun <R> map(f: (T) -> R): Box<R> = Box(f(v))
    fun describe(): String = "Box(" + v + ")"
}

class Stack<T> {
    private val items = mutableListOf<T>()
    fun push(x: T) {
        items.add(x)
    }
    fun pop(): T {
        val last = items[items.size - 1]
        items.removeAt(items.size - 1)
        return last
    }
    fun isEmpty(): Boolean = items.isEmpty()
    val size: Int
        get() = items.size
}

class Holder<T>(var item: T?) {
    fun get(): T? = item
    fun isEmpty(): Boolean = item == null
    fun orElse(other: T): T = item ?: other
}

class Pair2<A, B>(val first: A, val second: B) {
    fun swap(): Pair2<B, A> = Pair2(second, first)
}

interface Shape {
    fun area(): Double
}

class Circle(val r: Double) : Shape {
    override fun area() = 3.0 * r * r
}

class Square(val s: Double) : Shape {
    override fun area() = s * s
}

interface Source<T> {
    fun next(): T
    fun label(): String = "source"
}

class Counter(var n: Int) : Source<Int> {
    override fun next(): Int {
        n += 1
        return n
    }
}

class Repeat<T>(val value: T) : Source<T> {
    override fun next(): T = value
    override fun label(): String = "repeat"
}

class Version(val major: Int, val minor: Int) : Comparable<Version> {
    override fun compareTo(other: Version): Int = if (major != other.major) major - other.major else minor - other.minor
    override fun toString() = "v" + major + "." + minor
}

fun <T> identity(x: T): T = x

fun <T> twice(x: T, f: (T) -> T): T = f(f(x))

fun <T> listOfTwo(a: T, b: T): List<T> = listOf(a, b)

fun <T> emptyBox(): Box<T?> = Box(null)

fun <T : Comparable<T>> max(a: T, b: T): T = if (a > b) a else b

fun <T : Shape> biggest(xs: List<T>): T {
    var best = xs[0]
    for (x in xs) {
        if (x.area() > best.area()) best = x
    }
    return best
}

fun <T> drain(s: Source<T>, k: Int): List<T> {
    val out = mutableListOf<T>()
    repeat(k) { out.add(s.next()) }
    return out
}

fun <T> same(a: T, b: T): Boolean = a == b

fun <T> show(x: T): String = "<" + x + ">"

fun total(shapes: List<out Shape>): Double {
    var sum = 0.0
    for (s in shapes) sum += s.area()
    return sum
}

fun unwrap(b: Box<*>): Int {
    val typed = b as Box<Int>
    return typed.get()
}

fun erase(b: Box<Int>): Box<*> = b

fun main() {
    val b = Box(41)
    println(b.get() + 1)
    println(b.describe())
    val s = b.map { "n=" + it }
    println(s.get())
    println(s.map { it.length }.get())
    val nested: Box<Box<String>> = Box(Box("deep"))
    println(nested.get().get())

    val st = Stack<String>()
    st.push("a")
    st.push("b")
    println(st.size)
    println(st.pop())
    println(st.pop())
    println(st.isEmpty())

    val h = Holder<Int?>(null)
    println(h.isEmpty())
    println(h.get())
    h.item = 7
    println(h.get())
    println(h.orElse(0))
    val h2 = Holder<Shape>(null)
    println(h2.orElse(Circle(1.0)).area())
    val eb = emptyBox<Int?>()
    println(eb.get())

    val p = Pair2("x", 2)
    val q = p.swap()
    println(q.first)
    println(q.second)

    println(identity(5))
    println(identity("s"))
    println(twice(3) { it * 2 })
    println(listOfTwo(1, 2).joinToString(","))
    println(listOfTwo<Any>(1, "z").size)

    println(max(3, 9))
    println(max("pear", "apple"))
    println(max(2.5, 1.5))
    println(max(Version(1, 2), Version(1, 10)))
    println(max('a', 'b'))

    println(biggest(listOf(Circle(1.0), Circle(2.0))).r)
    println(biggest<Shape>(listOf(Circle(1.0), Square(3.0))).area())

    val c = Counter(0)
    println(drain(c, 3).joinToString(","))
    println(c.label())
    val r = Repeat("z")
    println(drain(r, 2).joinToString(","))
    println(r.label())
    val src: Source<Int> = Counter(10)
    println(src.next())

    println(same(1, 1))
    println(same("a", "b"))
    println(same(Circle(1.0), Circle(1.0)))
    println(show(1.5))
    println(show(3L))
    println(show(Version(2, 0)))
    println(show<Int?>(null))

    println(total(listOf(Circle(1.0), Square(2.0))))
    println(unwrap(Box(5)))
    println(unwrap(erase(Box(9))))
    val u = Box<Unit>(Unit)
    println(u.describe())
}
