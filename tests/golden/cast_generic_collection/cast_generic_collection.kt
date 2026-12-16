// P-334 (MK-19): casts of an `Any` to a generic collection; unchecked in the type arguments, as in Kotlin
class Cell(val text: String)

class Context {
    private val values = HashMap<String, Any?>()

    fun get(key: String): Any? = values[key]

    fun set(key: String, value: Any?) {
        values[key] = value
    }
}

fun cells(pc: Context): ArrayList<Cell> {
    var list = pc.get("cells") as ArrayList<Cell>?
    if (list == null) {
        list = ArrayList()
        pc.set("cells", list)
    }
    return list
}

fun total(x: Any): Int {
    // a List takes a read-only list and a MutableList alike
    val xs = x as List<Int>
    return xs.sum()
}

// a type parameter in the target: the Go instantiation of the caller's type argument
fun <T> firstOf(x: Any): T = (x as List<T>)[0]

fun sizeOf(x: Any): Int {
    x as Collection<String>
    // `x` is a Collection here (smart cast)
    return x.size
}

fun lookup(x: Any?, k: String): Int? = (x as? Map<String, Int>)?.get(k)

fun main() {
    val pc = Context()
    // the MutableList that the context holds is the same list: appends stay
    cells(pc).add(Cell("a"))
    cells(pc).add(Cell("b"))
    println(cells(pc).map { it.text })

    println(total(listOf(1, 2, 3)))
    println(total(mutableListOf(4, 5)))
    println(firstOf<String>(listOf("first", "second")))
    println(sizeOf(arrayListOf("a", "b", "c")))

    val m: Any = mutableMapOf("q" to 2)
    (m as MutableMap<String, Int>)["r"] = 3
    // after the cast `m` is a MutableMap (smart cast)
    println(m.size)
    println(m)
    println(lookup(m, "r"))
    println(lookup("text", "r"))
    println(lookup(null, "r"))

    val s: Any? = setOf("x", "y")
    println((s as Set<String>).contains("y"))
    val s2: Any? = s
    println(s2 as? List<String>)
    val n: Any? = null
    println(n as List<Int>?)
    val n2: Any? = pc.get("none")
    println(n2 as? MutableList<Int>)
    // the smart cast after `as T?` keeps null
    val q: Any? = pc.get("cells")
    q as MutableList<Cell>?
    println(q?.size)
    val r: Any? = if (q == null) null else listOf(7)
    r as List<Int>?
    println(r?.size)

    val ints: Any = listOf(1, 2)
    // Kotlin does not check the element type; Go's assertion does: another instantiation is a ClassCastException
    try {
        println((ints as List<String>).size)
    } catch (e: ClassCastException) {
        println("ClassCastException")
    }
    try {
        println(n2 as Map<String, Int>)
    } catch (e: NullPointerException) {
        println("NullPointerException")
    }
}
